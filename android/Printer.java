package local.andy.printmonitor;

import android.os.SystemClock;
import android.content.SharedPreferences;
import org.json.JSONArray;
import android.util.Log;
import org.json.JSONObject;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.MessageDigest;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;

/** One process-wide connection pair for reports, snapshots and lamp control. */
final class Printer {
    private static final String[] FIELDS = ("gcode_state subtask_name gcode_file mc_percent mc_remaining_time " +
        "layer_num total_layer_num spd_mag nozzle_temper nozzle_target_temper bed_temper bed_target_temper print_error").split(" ");
    private final JSONObject config;
    private JSONObject fields = new JSONObject();
    private final Lamp lamp = new Lamp();
    private MqttClient connection;
    private long reported, captured, lastReport;
    private byte[] jpeg;
    private String message = "Waiting for printer reports";

    private final SharedPreferences storage;
    private PrintHistory history;
    private Filament filament = new Filament();
    private volatile String telemetryError = "Connecting", cameraError = "Connecting";
    private volatile int generation;

    private String previewJob="";
    private int previewPlate=1, revision, imageVersion;
    private byte[] preview;
    private final java.util.concurrent.ExecutorService previews=java.util.concurrent.Executors.newSingleThreadExecutor();

    ModelPreview models() throws Exception {
        return new ModelPreview(factory("mqtt"),config.getString("host"),config.getString("code"));
    }

    synchronized byte[] preview() { return preview; }
    synchronized int jobRevision() { return previewJob.isEmpty()?-1:revision; }

    private void checkModel() {
        String state=fields.optString("gcode_state");
        if ("IDLE".equals(state)||"FAILED".equals(state)||state.startsWith("CANCEL")||"FINISH".equals(state)) {
            if (!previewJob.isEmpty()) { revision++; preview=null; previewJob=""; }
            return;
        }
        if (!("RUNNING".equals(state)||"PAUSE".equals(state)||"PREPARE".equals(state))) return;
        String job=fields.optString("subtask_name","");
        String file=fields.optString("gcode_file","");
        if (job.isEmpty()) job=file;
        if (job.isEmpty()) return;
        java.util.regex.Matcher plate=java.util.regex.Pattern.compile("plate_([0-9]{1,3})[.]gcode").matcher(file);
        int number=plate.find()?Integer.parseInt(plate.group(1)):1;
        if (previewJob.equals(job)&&previewPlate==number) return;
        previewJob=job;
        previewPlate=number;
        preview=null;
        fetchPreview(++revision,null,null);
    }

    synchronized void fetchPreview(int token,String path,java.util.function.Consumer<Boolean> callback) {
        String job=previewJob;
        int plate=previewPlate;
        previews.execute(()->{
            boolean success=false;
            if (jobRevision()==token) try (ModelPreview service=models()) {
                String source=path!=null?path:ModelPreview.match(service.list(),job);
                if (source!=null) {
                    byte[] image=service.read(source,plate);
                    android.graphics.BitmapFactory.Options opt=new android.graphics.BitmapFactory.Options();
                    opt.inJustDecodeBounds=true;
                    android.graphics.BitmapFactory.decodeByteArray(image,0,image.length,opt);
                    if ("image/png".equals(opt.outMimeType) && opt.outWidth>0 && opt.outHeight>0 &&
                            opt.outWidth<=2048 && opt.outHeight<=2048) synchronized(this) {
                        if (token==jobRevision()) { preview=image; imageVersion++; success=true; }
                    }
                }
            } catch (Exception ignored) { /* Previews are optional. Never disrupt telemetry. */ }
            if (callback!=null) callback.accept(success);
        });
    }

    final Timelapse lapse;

    Printer(JSONObject settings, SharedPreferences prefs, File root) {
        lapse = new Timelapse(root,prefs);
        storage = prefs;
        if (tracking()) history = new PrintHistory(storage.getString("jobs",""));
        config = settings;
        new Thread(this::telemetry, "telemetry").start();
        if (config.has("camera")) new Thread(this::camera, "camera").start();
    }

    boolean tracking() { return storage.getBoolean("tracking",false); }

    synchronized void track(boolean enabled) {
        storage.edit().putBoolean("tracking",enabled).apply();
        history = enabled ? new PrintHistory(storage.getString("jobs","")) : null;
    }

    synchronized void clearHistory() {
        storage.edit().remove("jobs").apply();
        history = tracking() ? new PrintHistory("") : null;
    }

    synchronized String historyText() {
        PrintHistory records=history == null ? new PrintHistory(storage.getString("jobs","")) : history;
        return records.statistics()+"\n\n"+records.display();
    }

    synchronized void retry() {
        generation++;
        notifyAll();
    }

    private synchronized void pause(int attempt, long millis) {
        if (attempt == generation) try { wait(millis); }
        catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    private static String age(long timestamp) {
        if (timestamp == 0) return "No data yet";
        long seconds = (now()-timestamp)/1000;
        return seconds < 60 ? seconds+"s ago" : seconds/60+" min ago";
    }

    synchronized String diagnostics() {
        String reports = connection != null && connection.isConnected() && reported != 0
            ? (now()-reported > 45000 ? "Stale" : "Connected") : telemetryError;
        String video = !config.has("camera") ? "Camera not paired" :
            frame()!=null ? "Connected" : jpeg!=null ? "Stale" : cameraError;
        return "Printer reports · " + reports + "\nLast report · " + age(lastReport)
            + "\n\nCamera · " + video + "\nLast frame · " + age(captured);
    }

    private static String failure(Exception e) {
        for (Throwable t=e; t!=null; t=t.getCause()) {
            if (t instanceof CertificateException)
                return "Certificate mismatch. Verify printer identity before pairing again.";
            if (t instanceof MqttException && (((MqttException)t).getReasonCode()==4 ||
                    ((MqttException)t).getReasonCode()==5)) return "Check the printer LAN access code.";
        }
        return "Unreachable. Check printer power, Wi-Fi and the reserved printer address.";
    }

    private void readAms(JSONObject ams) {
        if (ams == null) return;
        if ("0".equals(ams.optString("ams_exist_bits"))) {
            filament = new Filament();
            return;
        }
        if (ams.has("tray_now")) filament.active = ams.optInt("tray_now",-1);
        JSONArray units = ams.optJSONArray("ams");
        if (units == null) return; // Scalar tray changes keep the previous inventory.
        int selected = filament.active;
        filament = new Filament();
        filament.active = selected;
        for (int i=0; i<units.length(); i++) {
            JSONObject unit = units.optJSONObject(i);
            if (unit == null || unit.optInt("id",0)!=0) continue;
            JSONArray trays = unit.optJSONArray("tray");
            if (trays == null) continue;
            for (int j=0; j<trays.length(); j++) {
                JSONObject tray = trays.optJSONObject(j);
                if (tray != null) filament.slot(tray.optInt("id",j),tray.optString("tray_type",""),
                        tray.optString("tray_color",""));
            }
        }
    }

    private static long now() { return SystemClock.elapsedRealtime(); }

    synchronized byte[] frame() { return now()-captured < 10000 ? jpeg : null; }

    synchronized String status() throws Exception {
        JSONObject data = reported == 0 || now()-reported > 45000
            ? new JSONObject().put("gcode_state","OFFLINE").put("message",reported == 0 ? message : "No recent reports")
            : new JSONObject(fields.toString());
        boolean online = connection != null && connection.isConnected() && reported != 0 && now()-reported <= 45000;
        if (lastReport != 0) data.put("reportAge", (now()-lastReport)/1000);
        if (captured != 0) data.put("frameAge", (now()-captured)/1000);
        if (online && filament.valid()) {
            data.put("filament",new JSONObject().put("slot",filament.active+1)
                    .put("material",filament.material()).put("color",filament.color()));
        }
        if (online && preview!=null && !previewJob.isEmpty()) data.put("model",imageVersion);
        data.put("lamp", online ? lamp.status(now()) : "offline");
        return data.put("camera",frame()!=null).toString();
    }

    synchronized void setLamp(String mode) {
        MqttClient client = connection;
        if (client == null || !client.isConnected() || reported == 0 || now()-reported > 45000
                || !lamp.request(mode, now())) return;
        new Thread(() -> {
            try {
                client.publish("device/"+config.getString("serial")+"/request",
                    Lamp.command("on".equals(mode)).getBytes("UTF-8"), 0, false);
            } catch (Exception e) {
                synchronized (Printer.this) {
                    if (connection == client) lamp.failed(now());
                }
            }
        }, "printer-light").start();
    }

    private synchronized void update(byte[] payload) {
        try {
            JSONObject print = new JSONObject(new String(payload,"UTF-8")).optJSONObject("print");
            if (print == null) return;
            if (reported!=0 && now()-reported>45000) filament = new Filament();
            readAms(print.optJSONObject("ams"));
            org.json.JSONArray lights = print.optJSONArray("lights_report");
            if (lights != null) {
                String mode = null;
                for (int i=0; i<lights.length(); i++) {
                    JSONObject light = lights.optJSONObject(i);
                    if (light != null && "chamber_light".equals(light.optString("node")))
                        mode = light.optString("mode");
                }
                lamp.report(mode);
            }
            String job = print.optString("subtask_name","");
            if (now()-reported>45000 || (!job.isEmpty() && !job.equals(fields.optString("subtask_name",job))))
                fields = new JSONObject();
            // Missing HMS means unchanged on delta reports. An empty list clears it.
            org.json.JSONArray hms = print.optJSONArray("hms");
            if (hms != null) {
                org.json.JSONArray alerts = new org.json.JSONArray();
                for (int i=0; i<hms.length(); i++) {
                    JSONObject entry = hms.optJSONObject(i);
                    if (entry == null) continue;
                    long attr = entry.optLong("attr") & 0xffffffffL;
                    long code = entry.optLong("code") & 0xffffffffL;
                    if (attr != 0 && code != 0)
                        alerts.put(new JSONObject().put("attr",attr).put("code",code));
                }
                fields.put("hms",alerts);
                lastReport = reported = now();
            }
            for (String key : FIELDS) {
                Object value = print.opt(key);
                if (value instanceof String || value instanceof Number) {
                    fields.put(key,value);
                    lastReport = reported = now();
                }
            }
            checkModel();
            lapse.sample(fields.optString("gcode_state"),fields.optString("subtask_name"),frame());
            if (history != null && fields.has("gcode_state") && history.observe(
                    fields.optString("gcode_state"), fields.optString("subtask_name",fields.optString("gcode_file","")),
                    fields.optInt("mc_percent",-1), fields.optLong("print_error",0), now()))
                storage.edit().putString("jobs",history.save()).apply();
        } catch (Exception ignored) { }
    }

    // Use the two exact paired leaf certificates, including on reconnect.
    private SSLSocketFactory factory(String service) throws Exception {
        final String pin = config.getString(service);
        X509TrustManager trust = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] chain,String type) throws CertificateException {
                throw new CertificateException();
            }
            public void checkServerTrusted(X509Certificate[] chain,String type) throws CertificateException {
                try {
                    byte[] digest = MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
                    StringBuilder hex = new StringBuilder();
                    for (byte b : digest) hex.append(String.format(Locale.US,"%02x",b&255));
                    if (hex.toString().equals(pin)) return;
                } catch (Exception ignored) { }
                throw new CertificateException("Printer certificate changed");
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null,new TrustManager[]{trust},null);
        return ctx.getSocketFactory();
    }

    private void telemetry() {
        for (;;) {
            int attempt = generation;
            telemetryError = "Connecting";
            MqttClient client = null;
            try {
                client = new MqttClient("ssl://"+config.getString("host")+":8883",
                    "frame"+UUID.randomUUID().toString().substring(0,12),new MemoryPersistence());
                MqttConnectOptions options = new MqttConnectOptions();
                options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
                options.setSocketFactory(factory("mqtt"));
                options.setHttpsHostnameVerificationEnabled(false);
                options.setConnectionTimeout(10);
                options.setKeepAliveInterval(30);
                options.setUserName("bblp");
                options.setPassword(config.getString("code").toCharArray());
                client.connect(options);
                synchronized (this) { connection = client; }
                client.subscribe("device/"+config.getString("serial")+"/report",0,
                    (topic,msg) -> update(msg.getPayload()));
                Log.i("FrameLAN","Subscribed to printer");
                // A1 series reports incremental fields. Refresh the baseline during quiet periods.
                JSONObject query = new JSONObject().put("pushing",new JSONObject()
                    .put("sequence_id","0").put("command","pushall").put("version",1).put("push_target",1));
                byte[] request = query.toString().getBytes("UTF-8");
                String topic = "device/"+config.getString("serial")+"/request";
                telemetryError = "Waiting for reports";
                ReportWatch watch = new ReportWatch(now());
                while (attempt == generation && client.isConnected()) {
                    ReportWatch.Action action;
                    synchronized (this) {
                        action = watch.next(now(), reported, fields.has("gcode_state"));
                    }
                    if (action == ReportWatch.Action.RECONNECT) break;
                    if (action == ReportWatch.Action.REQUEST) client.publish(topic,request,0,false);
                    pause(attempt,2000);
                }
                telemetryError = "Disconnected";
                if (client.isConnected()) client.disconnectForcibly(0,1000);

            } catch (Exception e) {
                telemetryError = failure(e);
                Log.w("FrameLAN","Telemetry: "+e.getClass().getSimpleName()+" / "+
                    (e.getCause()==null ? "-" : e.getCause().getClass().getSimpleName()));
            } finally {
                if (client!=null) try { client.close(true); } catch(Exception ignored) {}
            }
            synchronized(this) {
                fields = new JSONObject();
                connection = null;
                lamp.report(null);
                filament = new Filament();
                if (history != null) history.gap();
                reported = 0;
                message = "Reconnecting to printer over Wi-Fi";
            }
            pause(attempt,8000);
        }
    }

    private void camera() {
        for (;;) {
            int attempt = generation;
            cameraError = "Connecting";
            try (SSLSocket s = (SSLSocket)factory("camera").createSocket()) {
                s.connect(new InetSocketAddress(config.getString("host"),6000),8000);
                s.setSoTimeout(10000);
                s.startHandshake();
                ByteBuffer login = ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN);
                login.putInt(64).putInt(0x3000).putLong(0).put("bblp".getBytes("US-ASCII"));
                login.position(48);
                login.put(config.getString("code").getBytes("US-ASCII"));
                s.getOutputStream().write(login.array());
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                byte[] header = new byte[16];
                while (generation == attempt) {
                    in.readFully(header);
                    int n = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt();
                    if (n<4 || n>5000000) throw new IOException();
                    byte[] image = new byte[n];
                    in.readFully(image);
                    if (image[0]!=-1 || image[1]!=-40 || image[n-2]!=-1 || image[n-1]!=-39) throw new IOException();
                    synchronized(this) { jpeg=image; captured=now(); }
                }
            } catch (Exception e) {
                cameraError = failure(e);
                synchronized(this) { jpeg=null; }
                Log.w("FrameLAN","Camera: "+e.getClass().getSimpleName());
                pause(attempt,10000);
            }
        }
    }
}
