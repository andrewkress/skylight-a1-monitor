package local.andy.printmonitor;

import java.io.*;

public class UpdateTest {
    public static void main(String[] args) throws IOException {
        assert UpdatePolicy.relaunch(false, true, 0, 3);
        assert UpdatePolicy.relaunch(false, false, 3, 3);
        assert !UpdatePolicy.relaunch(false, false, 2, 3);
        assert !UpdatePolicy.relaunch(false, false, 0, 3);
        assert !UpdatePolicy.relaunch(true, true, 3, 3);
        ReleaseVersion bridge = ReleaseVersion.parse("v2010200");
        assert bridge.label.equals("v2 · 1.2.0");
        assert bridge.tag.equals("v" + bridge.code);
        assert bridge.code > 2;
        ReleaseVersion next = ReleaseVersion.parse("v2-1.3.0");
        assert next.label.equals("v2 · 1.3.0") && next.code == 2010300;
        assert next.tag.equals("v2-1.3.0");
        assert ReleaseVersion.parse("v2-1.2.1").code == bridge.code + 1;
        assert ReleaseVersion.parse("v2-1.10.0").code > next.code;
        assert ReleaseVersion.parse("v3-1.0.0").code > next.code;
        for (String bad : new String[]{"v3","v2-1.2.0","v2-1.03.0","v2-1.100.0",
                "v2-1.3.0-beta","v2-1.3.0/../other","v2-1.3","v2-1.3.0?x"}) {
            assert ReleaseVersion.parse(bad) == null;
        }
        byte[] key = {1};
        assert UpdatePolicy.accepts("app",1,key,"app",2,2,key,false);
        assert !UpdatePolicy.accepts("app",1,key,"other",2,2,key,false);
        assert !UpdatePolicy.accepts("app",1,key,"app",2,2,new byte[]{2},false);
        assert !UpdatePolicy.accepts("app",1,key,"app",2,2,null,false);
        assert !UpdatePolicy.accepts("app",1,key,"app",2,2,key,true);
        assert !UpdatePolicy.accepts("app",1,key,"app",2,3,key,false);
        assert !UpdatePolicy.accepts("app",2,key,"app",2,2,key,false);
        assert !UpdatePolicy.accepts("app",3,key,"app",2,2,key,false);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assert UpdatePolicy.copy(new ByteArrayInputStream(key),out,1) == 1;
        try {
            UpdatePolicy.copy(new ByteArrayInputStream(new byte[20000]),out,17000);
            throw new AssertionError("Oversize download accepted");
        } catch (IOException expected) {}
        System.out.println("Update policy passed");
    }
}
