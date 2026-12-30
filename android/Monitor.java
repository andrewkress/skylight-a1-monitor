package local.andy.printmonitor;

import android.app.Activity;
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

    private void refreshBrightness() {
        timer.removeCallbacks(nightCheck);
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        long idle = android.os.SystemClock.elapsedRealtime()-lastTouch;
        dimmed = NightMode.dim(hour,idle,getPreferences(0).getBoolean("night",true),preview);
        WindowManager.LayoutParams params = getWindow().getAttributes();
        float target = dimmed ? 0.08f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (params.screenBrightness != target) {
            params.screenBrightness = target;
            getWindow().setAttributes(params);
        }
        timer.postDelayed(nightCheck, 10000);
    }

    private void nightOptions() {
        boolean enabled = getPreferences(0).getBoolean("night",true);
        new android.app.AlertDialog.Builder(this)
            .setTitle("Night mode")
            .setMessage("Dim after two minutes without a touch from 10 PM to 7 AM. Tap once to wake.")
            .setPositiveButton(enabled ? "Turn off" : "Turn on", (d,i) -> {
                getPreferences(0).edit().putBoolean("night",!enabled).apply();
                refreshBrightness();
            })
            .setNeutralButton("Preview", (d,i) -> { preview=true; refreshBrightness(); })
            .setNegativeButton("Cancel",null).show();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            lastTouch = android.os.SystemClock.elapsedRealtime();
            waking = dimmed;
            if (waking) { preview=false; refreshBrightness(); }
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
                printer = new Printer(new org.json.JSONObject(new String(json,"UTF-8")));
            } catch (Exception e) {
                android.util.Log.e("FrameLAN","Missing pairing");
            }
        }
        view = new WebView(this);
        view.setBackgroundColor(0xff0b0e10);
        setContentView(view);
        WebSettings settings = view.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        view.setWebViewClient(new WebViewClient() {
            public void onPageFinished(WebView v, String url) {
                if (!URL.equals(url)) return;
                v.evaluateJavascript(
                    "(function(){const el=document.getElementById('mode');if(!el)return;" +
                    "const btn=document.createElement('button');btn.textContent='MakerWorld ↗';" +
                    "btn.style.cssText='width:auto;white-space:nowrap;font-size:.9em;background:#95edaa;color:#102118;border-radius:2em;padding:.55em .95em;font-weight:700';" +
                    "document.querySelector('.brand').onclick=()=>location.href='monitor://settings';" +
                    "const clock=document.getElementById('clock');clock.style.padding='.6em .15em';" +
                    "clock.title='Night mode';clock.onclick=()=>location.href='monitor://night';" +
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
                        return new WebResourceResponse("application/json","UTF-8",
                            new java.io.ByteArrayInputStream(data.getBytes("UTF-8")));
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
        timer.post(checkUpdates);
        preview=false;
        lastTouch=android.os.SystemClock.elapsedRealtime();
        refreshBrightness();
        hideReturn();
    }

    @Override protected void onPause() {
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
