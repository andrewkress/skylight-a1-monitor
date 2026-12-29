package local.andy.printmonitor;
public class NightTest {
    public static void main(String[] args) {
        for (int hour=0;hour<24;hour++) {
            assert NightMode.dim(hour,120000,true,false) == (hour<7 || hour>=22);
            assert !NightMode.dim(hour,119999,true,false);
            assert !NightMode.dim(hour,120000,false,false);
            assert NightMode.dim(hour,0,false,true);
        }
    }
}
