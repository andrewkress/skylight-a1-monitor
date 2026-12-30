package local.andy.printmonitor;

public class LampTest {
    public static void main(String[] args) {
        Lamp lamp = new Lamp();
        assert !lamp.request("on", 0);
        lamp.report("off");
        assert !lamp.request("off", 0);
        assert !lamp.request("flash", 0);
        assert lamp.request("on", 0);
        lamp.report("off");
        assert lamp.status(50).equals("pending");
        assert !lamp.request("on", 500);
        lamp.report("on");
        assert lamp.status(600).equals("on");
        assert lamp.request("off", 700);
        assert lamp.status(8700).equals("unconfirmed");
        assert lamp.status(14700).equals("on");
        lamp.report(null);
        assert lamp.status(15000).equals("unknown");
        System.out.println(Lamp.command(true));
        System.out.println(Lamp.command(false));
    }
}
