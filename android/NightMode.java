package local.andy.printmonitor;

/** The app window inherits system brightness apart from quiet hours. */
final class NightMode {
    static final long AWAKE_MS = 120000L;
    static boolean dim(int hour, long idleMs, boolean enabled, boolean preview) {
        return preview || (enabled && (hour >= 22 || hour < 7) && idleMs >= AWAKE_MS);
    }
}
