package local.andy.printmonitor;

import java.util.ArrayList;
import java.util.Date;
import java.text.DateFormat;

/** Store only display strings, newest first. A process exit leaves an incomplete row. */
final class PrintHistory {
    private final ArrayList<String> rows = new ArrayList<>();
    private String name, started;
    private boolean partial, unnamed;
    private long lastSeen, elapsed, checkpoint;
    private boolean running;

    // Older 1.3 rows contain outcomes only. Never infer a duration from wall time.
    String statistics() {
        int finished=0, decided=0, timed=0;
        long seconds=0;
        for (int i=0;i<rows.size();i++) {
            String row=rows.get(i);
            int sep=row.lastIndexOf("  ·  ");
            if (sep<0) continue;
            String result=row.substring(sep+5);
            int duration=result.indexOf(" | ");
            if (duration>=0) {
                try {
                    seconds += i==0 && name!=null ? elapsed/1000 :
                        Long.parseLong(result.substring(duration+3,result.length()-1));
                    timed++;
                } catch (NumberFormatException ignored) {}
                result=result.substring(0,duration);
            }
            if (result.startsWith("Finished")) finished++;
            if (result.startsWith("Finished") || result.startsWith("Failed") ||
                    result.startsWith("Canceled")) decided++;
        }
        String rate=decided==0?"—":Math.round(100.0*finished/decided)+"%";
        return rows.size()+" jobs   ·   "+(timed==0?"—":duration(seconds))+" running   ·   "+rate+" success"
            +"\n"+finished+" finished of "+decided+" known outcomes. Time observed for "+timed+" jobs.";
    }

    private static String duration(long seconds) {
        return (seconds/3600)+"h "+(seconds/60%60)+"m "+(seconds%60)+"s";
    }

    PrintHistory(String saved) {
        for (String row : saved.split("\n"))
            if (!row.isEmpty() && rows.size() < 20) rows.add(row);
    }

    String save() { return String.join("\n", rows); }

    String display() {
        if (rows.isEmpty()) return "No jobs observed yet.";
        ArrayList<String> copy = new ArrayList<>(rows);
        if (name != null) copy.set(0, entry("In progress"));
        for (int i=0;i<copy.size();i++) {
            String row=copy.get(i);
            int marker=row.lastIndexOf(" | ");
            if (marker>row.lastIndexOf("  ·  ") && row.endsWith("s")) {
                try {
                    long seconds=Long.parseLong(row.substring(marker+3,row.length()-1));
                    copy.set(i,row.substring(0,marker)+"  ·  "+duration(seconds));
                } catch (NumberFormatException ignored) {}
            }
        }
        return String.join("\n\n", copy);
    }

    void gap() { if (name != null) partial = true; running=false; }

    private String entry(String outcome) {
        return started + "  ·  " + name + "  ·  " + outcome + (partial ? " (partial)" : "")+" | "+elapsed/1000+"s";
    }

    boolean observe(String state, String job, int percent, long error, long now) {
        job = job.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", " ").trim();
        if (job.length() > 100) job = job.substring(0,100);
        boolean active = state.equals("RUNNING") || state.equals("PAUSE");
        if (name != null && now - lastSeen > 45000) gap();
        if (name!=null && running && now>=lastSeen && (job.isEmpty() || unnamed || name.equals(job)))
            elapsed += now-lastSeen;
        running = state.equals("RUNNING");
        lastSeen = now;
        if (name != null && unnamed && !job.isEmpty()) {
            name = job;
            unnamed = false;
            rows.set(0,entry("Incomplete"));
            if (active) return true;
        }
        if (active) {
            if (name != null && (job.isEmpty() || name.equals(job))) {
                if (elapsed-checkpoint<60000) return false;
                checkpoint=elapsed;
                rows.set(0,entry("Incomplete"));
                return true;
            }
            checkpoint=elapsed=0;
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
