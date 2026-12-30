package local.andy.printmonitor;

public class NightTest {
    public static void main(String[] args) {
        for (int minute=0; minute<1440; minute++) {
            assert !NightMode.sound(false,minute,1320,420);
            assert NightMode.sound(true,minute,1320,420) == (minute>=420 && minute<1320);
            assert !NightMode.sound(true,minute,0,0);
            assert NightMode.dim(minute,120000,true,1320,420,2) == (minute<420 || minute>=1320);
            assert !NightMode.dim(minute,119999,true,1320,420,2);
            assert !NightMode.dim(minute,120000,false,1320,420,2);
            assert NightMode.dim(minute,300000,true,481,600,5) == (minute>=481 && minute<600);
            assert NightMode.dim(minute,60000,true,0,0,1);
        }
        System.out.println("Night schedules passed");
    }
}
