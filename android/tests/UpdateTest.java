package local.andy.printmonitor;

import java.io.*;

public class UpdateTest {
    public static void main(String[] args) throws IOException {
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
