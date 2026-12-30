package local.andy.printmonitor;

import java.util.ArrayList;
import java.util.Date;
import java.text.DateFormat;

/** Store only display strings, newest first. A process exit leaves an incomplete row. */
final class PrintHistory {
    private final ArrayList<String> rows = new ArrayList<>();
    private String name, started;
    private boolean partial, unnamed;
    private long lastSeen;

    PrintHistory(String saved) {
        for (String row : saved.split("\n"))
            if (!row.isEmpty() && rows.size() < 20) rows.add(row);
    }

    String save() { return String.join("\n", rows); }

    String display() {
        if (rows.isEmpty()) return "No jobs observed yet.";
        ArrayList<String> copy = new ArrayList<>(rows);
        if (name != null) copy.set(0, entry("In progress"));
        return String.join("\n\n", copy);
    }

    void gap() { if (name != null) partial = true; }

    private String entry(String outcome) {
        return started + "  ·  " + name + "  ·  " + outcome + (partial ? " (partial)" : "");
    }

    boolean observe(String state, String job, int percent, long error, long now) {
        job = job.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", " ").trim();
        if (job.length() > 100) job = job.substring(0,100);
        boolean active = state.equals("RUNNING") || state.equals("PAUSE");
        if (name != null && now - lastSeen > 45000) gap();
        lastSeen = now;
        if (name != null && unnamed && !job.isEmpty()) {
            name = job;
            unnamed = false;
            rows.set(0,entry("Incomplete"));
            if (active) return true;
        }
        if (active) {
            if (name != null && (job.isEmpty() || name.equals(job))) return false;
            unnamed = job.isEmpty();
            name = unnamed ? "Print job" : job;
            started = DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date());
            partial = percent != 0;
            rows.add(0,entry("Incomplete"));
            if (rows.size() > 20) rows.remove(20);
            return true;
        }
        if (name == null || state.isEmpty()) return false;
        String result = "Incomplete";
        if (job.isEmpty() || name.equals(job)) {
            if (state.equals("CANCELLED") || state.equals("CANCELED") ||
                    error == 0x0300400c || error == 0x0500400e) result = "Canceled";
            else if (state.equals("FAILED")) result = "Failed";
            else if (state.equals("FINISH") && percent == 100 && error == 0) result = "Finished";
        }
        rows.set(0,entry(result));
        name = null;
        return true;
    }
}
