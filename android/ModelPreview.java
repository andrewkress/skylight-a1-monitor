package local.andy.printmonitor;

import java.io.*;
import java.net.*;
import java.util.*;

import java.util.zip.*;
import javax.net.ssl.*;

/** Read only the paired printer's model directories, never a server-supplied host. */
final class ModelPreview implements Closeable {
    private final SSLSocketFactory tls;
    private final String host;
    private final SSLSocket control;
    private final BufferedReader in;
    private final Writer out;

    ModelPreview(SSLSocketFactory tls, String host, String password) throws IOException {
        this.tls=tls;
        this.host=host;
        control=connect(990);
        try {
            control.startHandshake();
            in=new BufferedReader(new InputStreamReader(control.getInputStream(),"UTF-8"));
            out=new OutputStreamWriter(control.getOutputStream(),"UTF-8");
            expect(220);
            command("USER bblp",331);
            command("PASS "+password,230);
            command("PBSZ 0",200);
            command("PROT P",200);
            command("TYPE I",200);
        } catch (IOException e) { close(); throw e; }
    }

    private SSLSocket connect(int port) throws IOException {
        SSLSocket socket=(SSLSocket)tls.createSocket();
        try {
            socket.connect(new InetSocketAddress(host,port),6000);
            socket.setSoTimeout(8000);
            return socket;
        } catch (IOException e) { socket.close(); throw e; }
    }

    private String expect(int... accepted) throws IOException {
        String line=in.readLine();
        for (int code:accepted) if (line!=null && line.startsWith(code+" ")) return line;
        throw new IOException("Printer file service unavailable");
    }

    private String command(String cmd,int code) throws IOException {
        if (cmd.contains("\r") || cmd.contains("\n")) throw new IOException();
        out.write(cmd+"\r\n");
        out.flush();
        return expect(code);
    }

    private SSLSocket transfer(String cmd) throws IOException {
        String reply=command("PASV",227);
        int start=reply.indexOf('('),end=reply.indexOf(')');
        if (start<0 || end<start) throw new IOException();
        String[] fields=reply.substring(start+1,end).split(",");
        if (fields.length!=6) throw new IOException();
        int port=Integer.parseInt(fields[4])*256+Integer.parseInt(fields[5]);
        if (port<1024 || port>65535) throw new IOException();
        SSLSocket data=connect(port);
        try {
            command(cmd,150);
            data.startHandshake();
            return data;
        } catch (IOException e) { data.close(); throw e; }
    }

    List<String> list() throws IOException {
        List<String> result=new ArrayList<>();
        for (String dir:new String[]{"/cache/","/model/"}) {
            try (SSLSocket data=transfer("LIST "+dir.substring(0,dir.length()-1))) {
                ByteArrayOutputStream buf=new ByteArrayOutputStream();
                UpdatePolicy.copy(data.getInputStream(),buf,1024*1024);
                for (String line:buf.toString("UTF-8").split("\\r?\\n")) {
                    String[] items=line.split("\\s+",9);
                    if (items.length==9 && line.startsWith("-") && safe(items[8])) result.add(dir+items[8]);
                }
            } catch (IOException e) {
                if (!result.isEmpty()) break;
                continue;
            }
            expect(226);
        }
        return result;
    }

    static boolean safe(String file) {
        return file.length()<256 && file.toLowerCase(Locale.ROOT).endsWith(".3mf")
            && !file.contains("/") && !file.contains("\\") && !file.matches("(?s).*\\p{Cntrl}.*");
    }

    static String match(List<String> paths,String job) {
        String stem=job.replaceFirst("(?i)(?:[.]gcode)?(?:[.]3mf)?$","");
        if (stem.trim().isEmpty() || stem.matches("(?i)plate_[0-9]+")) return null;
        String found=null;
        for (String path:paths) {
            String file=path.substring(path.lastIndexOf('/')+1);
            if (file.equalsIgnoreCase(stem+".3mf") || file.equalsIgnoreCase(stem+".gcode.3mf")) {
                if (found!=null) return null;
                found=path;
            }
        }
        return found;
    }

    byte[] read(String path,int plate) throws IOException {
        if (!path.matches("/(cache|model)/[^/]+") || !safe(path.substring(path.lastIndexOf('/')+1)))
            throw new IOException();
        try (SSLSocket data=transfer("RETR "+path)) {
            return extract(data.getInputStream(),plate);
        }
    }

    static byte[] extract(InputStream source,int plate) throws IOException {
        // Bound both transferred and inflated data. Never unpack files onto disk.
        try (ZipInputStream zip=new ZipInputStream(new BufferedInputStream(new FilterInputStream(source) {
            int left=20*1024*1024;
            public int read(byte[] b,int off,int len) throws IOException {
                if (left<=0) throw new IOException();
                int n=super.read(b,off,Math.min(left,len));
                if (n>0) left-=n;
                return n;
            }
        }))) {
            int remaining=16*1024*1024;
            byte[] block=new byte[8192];
            for (int i=0;i<256;i++) {
                ZipEntry e=zip.getNextEntry();
                if (e==null) break;
                if (e.getName().equalsIgnoreCase("Metadata/plate_"+plate+".png")) {
                    ByteArrayOutputStream image=new ByteArrayOutputStream();
                    UpdatePolicy.copy(zip,image,2*1024*1024);
                    return image.toByteArray();
                }
                for (int n;(n=zip.read(block))!=-1;) if ((remaining-=n)<0) throw new IOException();
            }
        }
        throw new IOException("No matching plate preview");
    }

    @Override public void close() throws IOException { control.close(); }
}
