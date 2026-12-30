package local.andy.printmonitor;
import java.io.*;
import java.util.*;
import java.util.zip.*;

public class PreviewTest {
    public static void main(String[] args) throws Exception {
        String path="/cache/Vase.gcode.3mf";
        List<String> models=Arrays.asList(path,"/model/other.3mf");
        assert path.equals(ModelPreview.match(models,"vase.gcode"));
        assert ModelPreview.match(models,"ase")==null;
        assert ModelPreview.match(Arrays.asList(path,"/model/vase.3mf"),"vase")==null;
        assert !ModelPreview.safe("../x.3mf") && !ModelPreview.safe("test\r\n.3mf");
        ByteArrayOutputStream dest=new ByteArrayOutputStream();
        try (ZipOutputStream zip=new ZipOutputStream(dest)) {
            for (int i=1;i<=2;i++) {
                zip.putNextEntry(new ZipEntry("Metadata/plate_"+i+".png"));
                zip.write(i);
                zip.closeEntry();
            }
        }
        assert ModelPreview.extract(new ByteArrayInputStream(dest.toByteArray()),2)[0]==2;
        try {
            ModelPreview.extract(new ByteArrayInputStream(dest.toByteArray()),3);
            throw new AssertionError();
        } catch (IOException expected) {}
        System.out.println("Preview matching and extraction passed");
    }
}
