package local.andy.printmonitor;

/** Called for each report. Consume a slot only when a usable frame is available. */
final class CaptureSchedule {
    static final int LIMIT=240;
    private static final long BASE=30000L;
    private long due, interval=BASE;
    private String job="";
    private boolean active;
    private int run;

    void ready() { due=0; }

    int next(String state,String name,boolean available,long now) {
        if ("IDLE".equals(state)||"FINISH".equals(state)||"FAILED".equals(state)||
                "PREPARE".equals(state)||state.startsWith("CANCEL")) active=false;
        if (!"RUNNING".equals(state)) return -1;
        if (!active || (!name.isEmpty()&&!job.isEmpty()&&!name.equals(job))) {
            active=true;
            job=name;
            run++;
            due=0;
            interval=BASE;
        }
        if (!name.isEmpty()) job=name;
        if (!available || now<due) return -1;
        due=now+interval;
        return run;
    }

    void thinned(int recording) {
        if (run==recording) {
            due+=interval;
            interval*=2;
        }
    }
}
