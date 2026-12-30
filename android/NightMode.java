package local.andy.printmonitor;

final class NightMode {
    static boolean quiet(int minute, int start, int end) {
        return start < end ? minute >= start && minute < end : minute >= start || minute < end;
    }

    static boolean sound(boolean enabled, int minute, int start, int end) {
        return enabled && !quiet(minute,start,end);
    }

    static boolean dim(int minute, long idleMs, boolean enabled, int start, int end, int delay) {
        return enabled && quiet(minute,start,end) && idleMs >= delay * 60000L;
    }
}
