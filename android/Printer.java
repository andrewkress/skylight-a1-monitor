package local.andy.printmonitor;

import android.os.SystemClock;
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

    Printer(JSONObject settings) {
        config = settings;
        new Thread(this::telemetry, "telemetry").start();
        if (config.has("camera")) new Thread(this::camera, "camera").start();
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
                // A1 series reports incremental fields. Ask once for a baseline.
                JSONObject query = new JSONObject().put("pushing",new JSONObject()
                    .put("sequence_id","0").put("command","pushall").put("version",1).put("push_target",1));
                client.publish("device/"+config.getString("serial")+"/request",
                    query.toString().getBytes("UTF-8"),0,false);
                while (client.isConnected()) SystemClock.sleep(2000);
            } catch (Exception e) {
                Log.w("FrameLAN","Telemetry: "+e.getClass().getSimpleName()+" / "+
                    (e.getCause()==null ? "-" : e.getCause().getClass().getSimpleName()));
            } finally {
                if (client!=null) try { client.close(true); } catch(Exception ignored) {}
            }
            synchronized(this) {
                fields = new JSONObject();
                connection = null;
                lamp.report(null);
                reported = 0;
                message = "Reconnecting to printer over Wi-Fi";
            }
            SystemClock.sleep(8000);
        }
    }

    private void camera() {
        for (;;) {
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
                while (true) {
                    in.readFully(header);
                    int n = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt();
                    if (n<4 || n>5000000) throw new IOException();
                    byte[] image = new byte[n];
                    in.readFully(image);
                    if (image[0]!=-1 || image[1]!=-40 || image[n-2]!=-1 || image[n-1]!=-39) throw new IOException();
                    synchronized(this) { jpeg=image; captured=now(); }
                }
            } catch (Exception e) {
                synchronized(this) { jpeg=null; }
                Log.w("FrameLAN","Camera: "+e.getClass().getSimpleName());
                SystemClock.sleep(10000);
            }
        }
    }
}
