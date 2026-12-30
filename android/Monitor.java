package local.andy.printmonitor;

import android.app.Activity;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.os.Bundle;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;
import android.widget.Toast;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;

public class Monitor extends Activity {
    private static final String URL = "https://frame.invalid/";
    private WebView view;
    private Weather weather;
    private final Updates updates = new Updates(this);
    void updateBadge(boolean available) {
        view.evaluateJavascript("document.querySelector('.brand').style.borderBottom="
            + (available ? "'3px solid #95edaa'" : "'none'"), null);
    }
    private static Printer printer;
    private final android.os.Handler timer = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable goHome = () -> {
        if (this.back != null) startActivity(new Intent(this,Monitor.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    };
    private void touched() {
        timer.removeCallbacks(goHome);
        timer.postDelayed(goHome, 300000);
    }


    private long lastTouch = android.os.SystemClock.elapsedRealtime();
    private boolean preview, dimmed, waking;
    private final Runnable checkUpdates = new Runnable() {
        public void run() {
            updates.checkIfDue();
            timer.postDelayed(this, 3600000L);
        }
    };
    private final Runnable nightCheck = this::refreshBrightness;

    private int previewLevel;

    private boolean warning, foreground;

    private int minuteNow() {
        java.util.Calendar clock = java.util.Calendar.getInstance();
        return clock.get(java.util.Calendar.HOUR_OF_DAY)*60 + clock.get(java.util.Calendar.MINUTE);
    }

    // Only the bundled dashboard is served. This bridge has no printer or file access.
    private final class AlertBridge {
        @JavascriptInterface public void signal(boolean active, boolean fault, boolean finish) {
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (active != warning) {
                    warning = active;
                    preview = false;
                    lastTouch = android.os.SystemClock.elapsedRealtime();
                    if (foreground) refreshBrightness();
                }
                if (!foreground || (!fault && !finish)) return;
                SharedPreferences prefs = getPreferences(0);
                if (!NightMode.sound(prefs.getBoolean(fault ? "faultSound" : "finishSound",false),
                        minuteNow(),prefs.getInt("start",1320),prefs.getInt("end",420))) return;
                try {
                    android.media.ToneGenerator tone = new android.media.ToneGenerator(
                            android.media.AudioManager.STREAM_NOTIFICATION,75);
                    timer.postDelayed(tone::release,1000);
                    tone.startTone(fault ? android.media.ToneGenerator.TONE_PROP_BEEP2
                                         : android.media.ToneGenerator.TONE_PROP_ACK, 500);
                } catch (RuntimeException ignored) {
                    // Audio may be unavailable. The visual warning remains active.
                }
            });
        }
    }

    private void refreshBrightness() {
        timer.removeCallbacks(nightCheck);
        int minute = minuteNow();
        SharedPreferences prefs = getPreferences(0);
        long idle = android.os.SystemClock.elapsedRealtime()-lastTouch;
        dimmed = !warning && (preview || NightMode.dim(minute,idle,prefs.getBoolean("night",true),
            prefs.getInt("start",1320),prefs.getInt("end",420),prefs.getInt("delay",2)));
        WindowManager.LayoutParams params = getWindow().getAttributes();
        float target = dimmed ? (preview ? previewLevel : prefs.getInt("level",8))/100f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (params.screenBrightness != target) {
            params.screenBrightness = target;
            getWindow().setAttributes(params);
        }
        timer.postDelayed(nightCheck, 10000);
    }

    private void scheduleButton(LinearLayout layout, String title, int[] times, int index) {
        Button button = new Button(this);
        Runnable label = () -> button.setText(String.format(java.util.Locale.getDefault(),
                "%s  %02d:%02d", title, times[index]/60, times[index]%60));
        label.run();
        button.setOnClickListener(v -> new android.app.TimePickerDialog(this, (picker,h,m) -> {
            times[index] = h*60+m;
            label.run();
        }, times[index]/60, times[index]%60, true).show());
        layout.addView(button);
    }

    private SeekBar slider(LinearLayout layout, String title, String unit, int max, int value) {
        TextView label = new TextView(this);
        layout.addView(label);
        SeekBar bar = new SeekBar(this);
        bar.setMin(1);
        bar.setMax(max);
        bar.setContentDescription(title);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int n, boolean user) {
                label.setText(title + "  " + n + unit);
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        bar.setProgress(value);
        label.setText(title + "  " + value + unit);
        layout.addView(bar);
        return bar;
    }

    private String networkText() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        for (android.net.Network network : cm.getAllNetworks()) {
            android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI))
                return "Wi-Fi connected · Check both devices are on the same LAN.";
        }
        return "No Wi-Fi connection detected. Reconnect the frame to the printer’s network.";
    }

    void diagnostics() {
        if (printer == null) {
            Toast.makeText(this,"Pair a printer first",Toast.LENGTH_LONG).show();
            return;
        }
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
            .setTitle("Connection diagnostics")
            .setMessage(networkText()+"\n\n"+printer.diagnostics())
            .setPositiveButton("Retry",null)
            .setNeutralButton("Wi-Fi", (d,i) -> startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)))
            .setNegativeButton("Close",null).show();
        Runnable refresh = new Runnable() {
            public void run() {
                if (!dialog.isShowing()) return;
                dialog.setMessage(networkText()+"\n\n"+printer.diagnostics());
                timer.postDelayed(this,2000);
            }
        };
        dialog.setOnDismissListener(d -> timer.removeCallbacks(refresh));
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            printer.retry();
            Toast.makeText(this,"Reconnecting both feeds…",Toast.LENGTH_SHORT).show();
        });
        timer.postDelayed(refresh,2000);
    }

    void selectModel() {
        if (printer==null || printer.jobRevision()<0) {
            Toast.makeText(this,"Select a model during a print",Toast.LENGTH_SHORT).show();
            return;
        }
        int token=printer.jobRevision();
        Toast.makeText(this,"Reading printer models…",Toast.LENGTH_SHORT).show();
        new Thread(()->{
            try (ModelPreview service=printer.models()) {
                java.util.List<String> files=service.list();
                if (files.isEmpty()) throw new java.io.IOException();
                java.util.Collections.sort(files,String.CASE_INSENSITIVE_ORDER);
                runOnUiThread(()->{
                    if (!foreground||token!=printer.jobRevision()) return;
                    new android.app.AlertDialog.Builder(this).setTitle("Preview for this print")
                        .setItems(files.toArray(new String[0]),(box,i)->
                            printer.fetchPreview(token,files.get(i),ok->runOnUiThread(()->{
                                if (foreground) Toast.makeText(this,ok?"Preview ready":"Preview unavailable",Toast.LENGTH_SHORT).show();
                            }))).setNegativeButton("Cancel",null).show();
                });
            } catch (Exception e) {
                runOnUiThread(()->Toast.makeText(this,"No accessible 3MF files on the printer",Toast.LENGTH_LONG).show());
            }
        },"model-list").start();
    }

    void screensaver() {
        SharedPreferences prefs=getPreferences(0);
        String place=prefs.getString("place","");
        boolean enabled=prefs.getBoolean("saver",true);
        String[] choices={enabled?"Turn off idle clock":"Turn on idle clock",
            "Choose weather city", "Remove weather city"};
        new android.app.AlertDialog.Builder(this)
            .setTitle("Idle clock · "+(enabled?"On":"Off"))
            .setItems(java.util.Arrays.copyOf(choices,place.isEmpty()?2:3),(d,i)->{
                if (i==0) prefs.edit().putBoolean("saver",!enabled).apply();
                if (i==1) chooseCity();
                if (i==2) weather.choose(null);
            }).setNegativeButton("Close",null).show();
    }

    private void chooseCity() {
        android.widget.EditText input=new android.widget.EditText(this);
        input.setSingleLine(true);
        input.setHint("City or postal code");
        new android.app.AlertDialog.Builder(this).setTitle("Optional weather · °F")
            .setMessage("Open-Meteo receives your search and the selected city’s coordinates for weather updates. No GPS is used.")
            .setView(input).setNegativeButton("Cancel",null).setPositiveButton("Search",(d,i)->{
                String query=input.getText().toString().trim();
                if (query.isEmpty()) return;
                Toast.makeText(this,"Searching…",Toast.LENGTH_SHORT).show();
                new Thread(()->{
                    try {
                        org.json.JSONArray cities=Weather.search(query);
                        if (cities==null||cities.length()==0) throw new java.io.IOException();
                        String[] names=new String[cities.length()];
                        for (int j=0;j<names.length;j++) names[j]=Weather.place(cities.getJSONObject(j));
                        runOnUiThread(()->{
                            if (!foreground||isFinishing()) return;
                            new android.app.AlertDialog.Builder(this).setTitle("Choose a city")
                                .setItems(names,(box,index)->{
                                    weather.choose(cities.optJSONObject(index));
                                    Toast.makeText(this,"Weather set for "+names[index],Toast.LENGTH_SHORT).show();
                                }).setNegativeButton("Cancel",null).show();
                        });
                    } catch (Exception e) {
                        runOnUiThread(()->Toast.makeText(this,"No results. Check spelling or connection.",Toast.LENGTH_LONG).show());
                    }
                },"weather-search").start();
            }).show();
    }

    void timelapse() {
        if (printer==null) return;
        Timelapse lapse=printer.lapse;
        new android.app.AlertDialog.Builder(this)
            .setTitle("Timelapse · "+(lapse.enabled()?"On":"Off"))
            .setMessage(lapse.summary()+"\n\nSave a camera frame every 30 seconds while printing. Long prints use wider intervals. Only the latest recording is kept on this frame.")
            .setPositiveButton(lapse.enabled()?"Turn off":"Turn on",(d,i)->lapse.enable(!lapse.enabled()))
            .setNeutralButton("Play",(d,i)->play(lapse.frames()))
            .setNegativeButton("Clear",(d,i)->new android.app.AlertDialog.Builder(this)
                .setTitle("Stop recording and delete all frames?")
                .setPositiveButton("Clear",(c,j)->lapse.clear())
                .setNegativeButton("Cancel",null).show()).show();
    }

    private void play(java.io.File[] frames) {
        if (frames.length==0) {
            Toast.makeText(this,"No captured frames yet",Toast.LENGTH_SHORT).show();
            return;
        }
        android.widget.ImageView image=new android.widget.ImageView(this);
        image.setAdjustViewBounds(true);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
            .setView(image).setPositiveButton("Close",null).show();
        java.util.concurrent.ExecutorService decoder=java.util.concurrent.Executors.newSingleThreadExecutor();
        Runnable next=new Runnable() {
            int index;
            public void run() {
                if (!dialog.isShowing() || !foreground) { dialog.dismiss(); return; }
                java.io.File file=frames[index++%frames.length];
                decoder.execute(()->{
                    android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeFile(file.getPath());
                    runOnUiThread(()->{
                        if (!dialog.isShowing()) return;
                        if (bitmap!=null) image.setImageBitmap(bitmap);
                        timer.postDelayed(this,150);
                    });
                });
            }
        };
        dialog.setOnDismissListener(d->{timer.removeCallbacks(next); decoder.shutdownNow();});
        next.run();
    }

    void history() {
        if (printer == null) {
            Toast.makeText(this,"Pair a printer first",Toast.LENGTH_LONG).show();
            return;
        }
        boolean enabled = printer.tracking();
        new android.app.AlertDialog.Builder(this)
            .setTitle("Print history · "+(enabled?"On":"Off"))
            .setMessage("Keep up to 20 job names, observation times and outcomes on this frame. " +
                "No images. Turning off stops recording and keeps existing entries.\n\n"+printer.historyText())
            .setPositiveButton(enabled?"Turn off":"Turn on",(d,i)->{
                printer.track(!enabled);
                history();
            })
            .setNeutralButton("Clear",(d,i)-> new android.app.AlertDialog.Builder(this)
                .setTitle("Clear all local print history?")
                .setPositiveButton("Clear",(confirm,n)->{ printer.clearHistory(); history(); })
                .setNegativeButton("Cancel",(confirm,n)->history()).show())
            .setNegativeButton("Close",null).show();
    }

    private void nightOptions() {
        SharedPreferences prefs = getPreferences(0);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(20 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad,0,pad,pad);
        scroll.addView(layout);
        CheckBox enabled = new CheckBox(this);
        enabled.setText("Dim after inactivity");
        enabled.setChecked(prefs.getBoolean("night",true));
        layout.addView(enabled);
        int[] times = {prefs.getInt("start",1320),prefs.getInt("end",420)};
        scheduleButton(layout,"Start",times,0);
        scheduleButton(layout,"End",times,1);
        TextView note = new TextView(this);
        note.setText("Equal times mean all day. Tap once to wake.");
        layout.addView(note);
        SeekBar level = slider(layout,"Brightness","%",100,prefs.getInt("level",8));
        SeekBar delay = slider(layout,"Idle delay"," min",60,prefs.getInt("delay",2));
        CheckBox faultSound = new CheckBox(this);
        faultSound.setText("Sound for new printer alerts");
        faultSound.setChecked(prefs.getBoolean("faultSound",false));
        layout.addView(faultSound);
        CheckBox finishSound = new CheckBox(this);
        finishSound.setText("Sound when a print finishes");
        finishSound.setChecked(prefs.getBoolean("finishSound",false));
        layout.addView(finishSound);
        TextView quiet = new TextView(this);
        quiet.setText("Sounds follow notification volume and stay silent during these hours, even with dimming off.");
        layout.addView(quiet);
        new android.app.AlertDialog.Builder(this).setTitle("Night mode and alerts").setView(scroll)
            .setPositiveButton("Save", (d,i) -> {
                getPreferences(0).edit().putBoolean("night",enabled.isChecked())
                    .putBoolean("faultSound",faultSound.isChecked()).putBoolean("finishSound",finishSound.isChecked())
                    .putInt("start",times[0]).putInt("end",times[1])
                    .putInt("level",level.getProgress()).putInt("delay",delay.getProgress()).apply();
                lastTouch = android.os.SystemClock.elapsedRealtime();
                refreshBrightness();
            })
            .setNeutralButton("Preview", (d,i) -> {
                previewLevel = level.getProgress();
                preview = true;
                refreshBrightness();
            })
            .setNegativeButton("Cancel",null).show();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            lastTouch = android.os.SystemClock.elapsedRealtime();
            waking = dimmed;
            if (waking) { preview=false; refreshBrightness(); view.evaluateJavascript("wakeDashboard()",null); }
        }
        if (!waking) return super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) waking=false;
        return true;
    }

    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (printer == null) {
            try {
                byte[] json = java.nio.file.Files.readAllBytes(new java.io.File(getFilesDir(),"printer.json").toPath());
                printer = new Printer(new org.json.JSONObject(new String(json,"UTF-8")),getSharedPreferences("history",0),getFilesDir());
            } catch (Exception e) {
                android.util.Log.e("FrameLAN","Missing pairing");
            }
        }
        weather=new Weather(getPreferences(0));
        view = new WebView(this);
        view.setBackgroundColor(0xff0b0e10);
        setContentView(view);
        WebSettings settings = view.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        view.addJavascriptInterface(new AlertBridge(), "FrameAlerts");
        view.setWebViewClient(new WebViewClient() {
            public void onPageFinished(WebView v, String url) {
                if (!URL.equals(url)) return;
                v.evaluateJavascript(
                    "(function(){const el=document.getElementById('mode');if(!el)return;" +
                    "const btn=document.createElement('button');btn.textContent='MakerWorld ↗';" +
                    "btn.style.cssText='width:auto;white-space:nowrap;font-size:.9em;background:#95edaa;color:#102118;border-radius:2em;padding:.55em .95em;font-weight:700';" +
                    "document.querySelector('.brand').onclick=()=>location.href='monitor://settings';" +
                    "const clock=document.getElementById('clock');clock.style.padding='.6em .15em';" +
                    "clock.title='Night mode and alerts';clock.onclick=()=>location.href='monitor://night';" +
                    "btn.onclick=()=>location.href='monitor://handy';el.replaceWith(btn);})()", null);
                updates.pageReady();
            }
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                String action = request.getUrl().toString();
                if (request.isForMainFrame() && request.hasGesture() && URL.equals(v.getUrl())
                        && ("monitor://light/on".equals(action) || "monitor://light/off".equals(action))) {
                    if (printer != null) printer.setLamp(action.endsWith("/on") ? "on" : "off");
                    return true;
                }
                if (request.isForMainFrame() && request.hasGesture() && URL.equals(v.getUrl())
                        && "monitor://night".equals(request.getUrl().toString())) {
                    nightOptions();
                    return true;
                }
                if (request.isForMainFrame() && request.hasGesture() && URL.equals(v.getUrl())
                        && "monitor://settings".equals(request.getUrl().toString())) {
                    updates.menu();
                    return true;
                }
                if (request.isForMainFrame() && request.hasGesture()
                        && URL.equals(v.getUrl()) && "monitor://handy".equals(request.getUrl().toString())) {
                    openHandy();
                    return true;
                }
                return !URL.equals(request.getUrl().toString());
            }
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                try {
                    String uri=request.getUrl().toString();
                    if (URL.equals(uri)) return new WebResourceResponse("text/html","UTF-8",
                        getAssets().open("dashboard.html"));
                    if ((URL+"status").equals(uri)) {
                        String data = printer == null ? "{\"gcode_state\":\"OFFLINE\",\"message\":\"Pair printer first\"}" : printer.status();
                        if (getPreferences(0).getBoolean("saver",true)) {
                            org.json.JSONObject response=new org.json.JSONObject(data);
                            if ("IDLE".equals(response.optString("gcode_state")) ||
                                    "FINISH".equals(response.optString("gcode_state")))
                                response.put("saver",true).put("weather",weather.current());
                            data=response.toString();
                        }
                        return new WebResourceResponse("application/json","UTF-8",
                            new java.io.ByteArrayInputStream(data.getBytes("UTF-8")));
                    }
                    if (uri.startsWith(URL+"model?") && printer!=null) {
                        byte[] image=printer.preview();
                        if (image!=null) return new WebResourceResponse("image/png",null,
                                new java.io.ByteArrayInputStream(image));
                    }
                    if (uri.startsWith(URL+"camera?") && printer!=null) {
                        byte[] jpg=printer.frame();
                        if (jpg!=null) return new WebResourceResponse("image/jpeg",null,new java.io.ByteArrayInputStream(jpg));
                    }
                } catch (Exception ignored) { }
                return new WebResourceResponse("text/plain","UTF-8",null);
            }
        });
        view.loadUrl(URL);
    }

    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            WindowInsetsController bars = getWindow().getInsetsController();
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        }
    }

    private TextView back;
    private void openHandy() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow display over other apps for the return button", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName())));
            return;
        }
        try {
            showReturn();
            startActivity(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName("bbl.intl.bambulab.com", "com.bambulab.bambulab.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (RuntimeException e) {
            hideReturn();
            Toast.makeText(this, "Could not open Bambu Handy", Toast.LENGTH_LONG).show();
        }
    }

    private void showReturn() {
        if (back != null) return;
        final float d = getResources().getDisplayMetrics().density;
        final WindowManager wm = getSystemService(WindowManager.class);
        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                -2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = (int)(12*d);
        params.y = (int)(90*d);
        TextView pill = new TextView(this);
        pill.setText("‹  Dashboard");
        pill.setTextSize(17);
        pill.setTextColor(0xff95edaa);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding((int)(18*d),0,(int)(18*d),0);
        pill.setMinHeight((int)(48*d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(28*d);
        bg.setColor(0xf5101918);
        bg.setStroke(2,0xff95edaa);
        pill.setBackground(bg);
        pill.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(Monitor.this, Monitor.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }
        });
        pill.setOnTouchListener(new View.OnTouchListener() {
            float x,y;
            int left,top;
            boolean moving;
            public boolean onTouch(View v, MotionEvent e) {
                touched();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_OUTSIDE: return false;
                    case MotionEvent.ACTION_DOWN:
                        x=e.getRawX(); y=e.getRawY(); left=params.x; top=params.y; moving=false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dx=e.getRawX()-x, dy=e.getRawY()-y;
                        if (Math.hypot(dx,dy)>8*d) moving=true;
                        if (moving) {
                            android.graphics.Rect bounds=wm.getCurrentWindowMetrics().getBounds();
                            params.x=Math.max(0,Math.min(bounds.width()-v.getWidth(), left+(int)dx));
                            params.y=Math.max(0,Math.min(bounds.height()-v.getHeight(), top+(int)dy));
                            wm.updateViewLayout(v,params);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!moving) v.performClick();
                        break;
                }
                return true;
            }
        });
        wm.addView(pill,params);
        back=pill;
        touched();
    }

    private void hideReturn() {
        timer.removeCallbacks(goHome);
        if (back != null) {
            getSystemService(WindowManager.class).removeView(back);
            back=null;
        }
    }

    protected void onResume() {
        super.onResume();
        foreground = true;
        AfterUpdate.dashboardOpened();
        timer.post(checkUpdates);
        preview=false;
        lastTouch=android.os.SystemClock.elapsedRealtime();
        refreshBrightness();
        hideReturn();
    }

    @Override protected void onPause() {
        foreground = false;
        timer.removeCallbacks(nightCheck);
        timer.removeCallbacks(checkUpdates);
        super.onPause();
    }

    protected void onDestroy() {
        hideReturn();

        view.destroy();
        super.onDestroy();
    }
}
