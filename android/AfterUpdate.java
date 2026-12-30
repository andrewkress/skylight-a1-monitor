package local.andy.printmonitor;

import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;

/** The old process, including its Handy overlay, is gone after APK replacement. */
public final class AfterUpdate extends BroadcastReceiver {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Button shortcut;
    private static final Runnable expire = AfterUpdate::dashboardOpened;
    private static boolean waiting;

    @Override public void onReceive(Context context, Intent event) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(event.getAction())) return;
        Context app = context.getApplicationContext();
        boolean staging = (app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;

        RoleManager roles = app.getSystemService(RoleManager.class);
        // Monitor.getPreferences() in the previous release stored the offered version.
        long offered = app.getSharedPreferences("Monitor", Context.MODE_PRIVATE)
                .getLong("releaseCode", 0);
        try {
            long installed = app.getPackageManager().getPackageInfo(app.getPackageName(), 0)
                    .getLongVersionCode();
            if (!UpdatePolicy.relaunch(staging, roles.isRoleHeld(RoleManager.ROLE_HOME),
                    offered, installed)) return;
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }

        waiting = true;
        launch(app);
        // A background launch can be silently ignored. Keep the receiver alive
        // just long enough to check whether Monitor reached onResume.
        PendingResult result = goAsync();
        main.postDelayed(() -> {
            try {
                if (waiting && Settings.canDrawOverlays(app)) showShortcut(app);
            } finally {
                result.finish();
            }
        }, 2500);
    }

    private static void launch(Context app) {
        try {
            app.startActivity(new Intent(app, Monitor.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // The user can retry with the overlay.
        }
    }

    private static void showShortcut(Context app) {
        if (shortcut != null) return;
        Button button = new Button(app);
        button.setText("‹ Dashboard");
        button.setTextColor(0xff95edaa);
        button.setBackgroundColor(0xff101918);
        button.setOnClickListener(v -> launch(app));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                -2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.y = (int)(90 * app.getResources().getDisplayMetrics().density);
        try {
            app.getSystemService(WindowManager.class).addView(button, params);
            shortcut = button;
            main.postDelayed(expire, 120000);
        } catch (WindowManager.BadTokenException | SecurityException ignored) {
            // Overlay access may have changed since the permission check.
        }
    }

    static void dashboardOpened() {
        waiting = false;
        main.removeCallbacks(expire);
        if (shortcut != null) {
            shortcut.getContext().getSystemService(WindowManager.class).removeView(shortcut);
            shortcut = null;
        }
    }
}
