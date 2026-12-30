package local.andy.printmonitor;
import static local.andy.printmonitor.ReportWatch.Action.*;

public class ReportWatchTest {
    public static void main(String[] args) {
        ReportWatch w = new ReportWatch(100000);
        assert w.next(100000,0,false)==REQUEST;
        assert w.next(102000,0,false)==WAIT;
        assert w.next(112000,109500,true)==WAIT;
        assert w.next(122000,109500,true)==REQUEST;
        assert w.next(124000,109500,true)==WAIT;
        assert w.next(134000,122500,true)==WAIT;
        assert w.next(136000,122500,true)==REQUEST;
        assert w.next(148000,122500,true)==REQUEST;
        assert w.next(168000,122500,true)==RECONNECT;
        w = new ReportWatch(200000);
        assert w.next(200000,0,false)==REQUEST;
        assert w.next(212000,211000,false)==REQUEST;
        assert w.next(258000,211000,false)==RECONNECT;
        System.out.println("Report refresh tests passed");
    }
}
