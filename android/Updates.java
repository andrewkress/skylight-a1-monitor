package local.andy.printmonitor;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Updates {
    private static final String REPO = "andrewkress/skylight-a1-monitor";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private final Monitor host;
    private boolean busy;
    private Release available;

    Updates(Monitor host) { this.host = host; }

    private static final class Release {
        final ReleaseVersion version;
        final int size;
        Release(ReleaseVersion version, int size) { this.version = version; this.size = size; }
    }

    private SharedPreferences prefs() { return host.getPreferences(0); }

    void pageReady() {
        ReleaseVersion cached = ReleaseVersion.parse(prefs().getString("releaseTag", ""));
        if (cached != null && cached.code > installed().getLongVersionCode())
            available = new Release(cached, prefs().getInt("releaseSize", 0));
        badge();
    }

    void checkIfDue() {
        if (prefs().getBoolean("daily", false)
                && System.currentTimeMillis() - prefs().getLong("checked", 0) >= 86400000L)
            check(false);
    }

    private void badge() { host.updateBadge(available != null); }

    void menu() {
        boolean daily = prefs().getBoolean("daily", false);
        String[] items = { "Android Settings", "Check for updates",
            (daily ? "Disable" : "Enable") + " daily GitHub checks",
            "Connection diagnostics", "History and statistics", "Screensaver", "Timelapse", "Select model preview",
            "Download update " + (available == null ? "" : available.version.label) };
        PackageInfo current = installed();
        new AlertDialog.Builder(host).setTitle("A1 mini Monitor · v"
                + current.getLongVersionCode() / 1000000 + " · " + current.versionName)
            .setItems(java.util.Arrays.copyOf(items, available == null ? 8 : 9), (d,i) -> {
                if (i == 0) host.startActivity(new Intent(Settings.ACTION_SETTINGS));
                if (i == 1) check(true);
                if (i == 2) {
                    prefs().edit().putBoolean("daily", !daily).apply();
                    if (!daily) check(true);
                }
                if (i == 3) host.diagnostics();
                if (i == 4) host.history();
                if (i == 5) host.screensaver();
                if (i == 6) host.timelapse();
                if (i == 7) host.selectModel();
                if (i == 8) offer();
            }).show();
    }

    private PackageInfo installed() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
        } catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
    }

    private void tell(String message) {
        Toast.makeText(host, message, Toast.LENGTH_LONG).show();
    }

    private void check(boolean manual) {
        if (busy) { if (manual) tell("Update task already running"); return; }
        busy = true;
        if (manual) tell("Checking GitHub…");
        new Thread(() -> {
            try {
                Release latest = lookup();
                host.runOnUiThread(() -> {
                    busy = false;
                    if (host.isDestroyed()) return;
                    prefs().edit().putLong("checked", System.currentTimeMillis())
                        .putLong("releaseCode", latest == null ? 0 : latest.version.code)
                        .putString("releaseTag", latest == null ? "" : latest.version.tag)
                        .putInt("releaseSize", latest == null ? 0 : latest.size).apply();
                    available = latest;
                    badge();
                    if (manual && host.hasWindowFocus()) {
                        if (latest == null) tell("No newer stable release found");
                        else offer();
                    } else if (manual) tell(latest == null ? "No newer stable release found" : "Update available");
                });
            } catch (Exception e) { failed(manual, "Could not check GitHub. Check Wi-Fi or try again later."); }
        }).start();
    }

    private void failed(boolean notify, String message) {
        host.runOnUiThread(() -> {
            busy = false;
            if (notify && !host.isDestroyed()) tell(message);
        });
    }

    private Release lookup() throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        if (fetch(API, data, 1048576) == -1) return null;
        JSONObject release = new JSONObject(data.toString("UTF-8"));
        String tag = release.getString("tag_name");
        if (release.getBoolean("draft") || release.getBoolean("prerelease")) throw new IOException();
        if ("v2".equals(tag)) return null; // Original 1.1.0 release
        ReleaseVersion version = ReleaseVersion.parse(tag);
        if (version == null) throw new IOException();
        if (version.code <= installed().getLongVersionCode()) return null;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            long size = asset.getLong("size");
            if ("monitor.apk".equals(asset.getString("name")) && size > 0 && size <= UpdatePolicy.LIMIT)
                return new Release(version, (int)size);
        }
        throw new IOException();
    }

    private static int fetch(String address, OutputStream out, int limit) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i < 5; i++) {
            String domain = url.getHost();
            if (!"https".equals(url.getProtocol()) || !(domain.equals("api.github.com")
                    || domain.equals("github.com") || domain.equals("release-assets.githubusercontent.com")
                    || domain.equals("objects.githubusercontent.com"))) throw new IOException();
            HttpsURLConnection c = (HttpsURLConnection)url.openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setConnectTimeout(10000);
                c.setReadTimeout(20000);
                c.setRequestProperty("User-Agent", "Skylight-A1-Monitor");
                int status = c.getResponseCode();
                if (status == 404 && API.equals(address)) return -1;
                if (status >= 300 && status < 400) {
                    url = new URL(url, c.getHeaderField("Location"));
                    continue;
                }
                if (status != 200) throw new IOException();
                try (InputStream in = c.getInputStream()) { return UpdatePolicy.copy(in, out, limit); }
            } finally { c.disconnect(); }
        }
        throw new IOException();
    }

    private void offer() {
        Release r = available;
        if (r == null || busy) return;
        new AlertDialog.Builder(host).setTitle("Update to " + r.version.label + "?")
            .setMessage("Download from GitHub and verify the signature. Android will ask before installation. The dashboard will restart.")
            .setNegativeButton("Later", null).setPositiveButton("Continue", (d,i) -> {
                if (!host.getPackageManager().canRequestPackageInstalls()) {
                    tell("Allow installs for A1 mini Monitor, then return and select Download again.");
                    try {
                        host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + host.getPackageName())));
                    } catch (ActivityNotFoundException | SecurityException e) { tell("Installation settings unavailable"); }
                    return;
                }
                busy = true;
                tell("Downloading and verifying update…");
                new Thread(() -> download(r)).start();
            }).show();
    }

    private static byte[] signer(PackageInfo info) {
        if (info.signingInfo == null) return null;
        Signature[] keys = info.signingInfo.getApkContentsSigners();
        return keys != null && keys.length == 1 ? keys[0].toByteArray() : null;
    }

    private void download(Release r) {
        File file = null;
        try {
            file = File.createTempFile("update-", ".apk", host.getCacheDir());
            try (FileOutputStream out = new FileOutputStream(file)) {
                String path = "https://github.com/" + REPO + "/releases/download/" + r.version.tag + "/monitor.apk";
                if (fetch(path, out, r.size) != r.size) throw new IOException();
            }
            PackageInfo apk = host.getPackageManager().getPackageArchiveInfo(file.getPath(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            PackageInfo current = installed();
            if (apk == null || !r.version.name.equals(apk.versionName)
                    || !UpdatePolicy.accepts(current.packageName, current.getLongVersionCode(),
                    signer(current), apk.packageName, apk.getLongVersionCode(), r.version.code, signer(apk),
                    (apk.applicationInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0)) {
                failed(true, "Update rejected. Check the app version and signing key.");
                return;
            }
            install(file);
            host.runOnUiThread(() -> busy = false);
        } catch (Exception e) { failed(true, "Update failed. Check connectivity and installation permissions."); }
        finally { if (file != null) file.delete(); }
    }

    private void install(File file) throws IOException {
        PackageInstaller installer = host.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(host.getPackageName());
        if (android.os.Build.VERSION.SDK_INT >= 31)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = session.openWrite("base.apk", 0, file.length())) {
                UpdatePolicy.copy(in, out, UpdatePolicy.LIMIT);
                session.fsync(out);
            }
            PendingIntent callback = PendingIntent.getBroadcast(host, id, new Intent(host, InstallResult.class),
                    android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(callback.getIntentSender());
            committed = true;
        } finally { if (!committed) installer.abandonSession(id); }
    }
}
