package local.andy.printmonitor;

// One per MQTT subscription. Only actual usable reports reset the stale deadline.
final class ReportWatch {
    enum Action { WAIT, REQUEST, RECONNECT }
    private final long started;
    private long requested;
    ReportWatch(long start) { started = start; requested = start - 12000; }

    Action next(long now, long reported, boolean hasState) {
        long quiet = now - Math.max(started, reported);
        if (quiet > 45000) return Action.RECONNECT;
        if (now - requested < 12000 || (hasState && quiet < 12000)) return Action.WAIT;
        requested = now;
        return Action.REQUEST;
    }
}
