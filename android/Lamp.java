package local.andy.printmonitor;

final class Lamp {
    private String state, target;
    private long deadline, warningUntil;

    void report(String mode) {
        state = ("on".equals(mode) || "off".equals(mode)) ? mode : null;
        if (state == null || state.equals(target)) {
            target = null;
            warningUntil = 0;
        }
    }

    String status(long now) {
        if (target != null && now >= deadline) failed(now);
        if (state == null) return "unknown";
        if (target != null) return "pending";
        return now < warningUntil ? "unconfirmed" : state;
    }

    boolean request(String mode, long now) {
        String current = status(now);
        if (!("on".equals(mode) && "off".equals(current)
                || "off".equals(mode) && "on".equals(current))) return false;
        target = mode;
        deadline = now + 8000;
        return true;
    }

    void failed(long now) {
        if (target == null) return;
        target = null;
        warningUntil = now + 6000;
    }

    static String command(boolean on) {
        return "{\"system\":{\"sequence_id\":\"1\",\"command\":\"ledctrl\","
            + "\"led_node\":\"chamber_light\",\"led_mode\":\"" + (on ? "on" : "off")
            + "\",\"led_on_time\":500,\"led_off_time\":500,\"loop_times\":1,\"interval_time\":1000}}";
    }
}
