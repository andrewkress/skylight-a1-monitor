package local.andy.printmonitor;

public class MonitorTest {
    public static void main(String[] args) {
        Filament f = new Filament();
        f.slot(2,"PLA","F47B21FF");
        assert !f.valid();
        f.active=2;
        assert f.valid() && f.material().equals("PLA") && f.color().equals("F47B21");
        for(int i : new int[]{-1,0,4,254,255}) { f.active=i; assert !f.valid(); }
        f.active=2;
        f.slot(2,"","not a color");
        assert !f.valid();
        PrintHistory h = new PrintHistory("");
        assert !h.observe("FINISH","old",100,0,1);
        assert h.observe("RUNNING","vase",0,0,10);
        assert !h.observe("PAUSE","vase",35,0,100);
        assert new PrintHistory(h.save()).display().contains("Incomplete");
        h.gap();
        assert h.observe("FINISH","vase",100,0,500);
        assert h.display().contains("Finished (partial)");
        for (int i=0;i<23;i++) {
            h.observe("RUNNING","job\n"+i,0,0,500+i);
            h.observe("FINISH","job\n"+i,100,0,500+i);
        }
        assert h.save().split("\n").length==20 && !h.save().contains("vase");
        assert h.save().split("\n")[0].contains("job 22");
        h.observe("RUNNING","last",0,0,700);
        h.observe("FAILED","last",20,0x0300400c,900);
        assert h.save().split("\n")[0].contains("Canceled");
        PrintHistory late = new PrintHistory("");
        late.observe("RUNNING","",0,0,1);
        late.observe("RUNNING","Late name",4,0,2);
        late.observe("FINISH","Late name",100,0,60000);
        assert late.save().split("\n").length==1 && late.save().contains("Late name")
                && late.save().contains("Finished (partial)");
        System.out.println("AMS and history tests passed");
    }
}
