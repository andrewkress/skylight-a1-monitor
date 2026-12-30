package local.andy.printmonitor;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;

/** One private sequence. The next print replaces it on the first usable image. */
final class Timelapse {
    final File dir;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean busy;
    private volatile String failure="";
    private final CaptureSchedule schedule=new CaptureSchedule();
    private int savedRun=-1;

    Timelapse(File root, SharedPreferences prefs) {
        dir=new File(root,"timelapse");
        this.prefs=prefs;
    }

    boolean enabled() { return prefs.getBoolean("timelapse",false); }
    synchronized void enable(boolean value) {
        prefs.edit().putBoolean("timelapse",value).apply();
        schedule.ready();
    }

    File[] frames() {
        File[] files=dir.listFiles((folder,name)->name.endsWith(".jpg"));
        if (files==null) return new File[0];
        Arrays.sort(files);
        return files;
    }

    String summary() {
        return frames().length+" frames saved. "+failure;
    }

    private void erase() throws IOException {
        for (File f:frames()) if (!f.delete()) throw new IOException();
    }

    synchronized void clear() {
        enable(false);
        worker.execute(()->{
            try { erase(); failure=""; }
            catch (IOException e) { failure="Could not clear all frames."; }
        });
    }

    synchronized void sample(String state,String name,byte[] jpeg) {
        int print=schedule.next(state,name,enabled()&&!busy&&jpeg!=null,SystemClock.elapsedRealtime());
        if (print<0) return;
        busy=true;
        worker.execute(()->{
            try { save(print,jpeg); failure=""; }
            catch (IOException|RuntimeException e) { failure="Capture failed. Check free space."; }
            finally { busy=false; }
        });
    }

    private void save(int print,byte[] bytes) throws IOException {
        if (!dir.isDirectory()&&!dir.mkdirs()) throw new IOException();
        if (dir.getUsableSpace()<100L*1024*1024) throw new IOException();
        BitmapFactory.Options opt=new BitmapFactory.Options();
        opt.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);
        opt.inJustDecodeBounds=false;
        opt.inSampleSize=1;
        while (Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>960) opt.inSampleSize*=2;
        Bitmap image=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);
        if (image==null) throw new IOException();
        File tmp=new File(dir,"next.tmp");
        try {
            try (FileOutputStream stream=new FileOutputStream(tmp)) {
                if (!image.compress(Bitmap.CompressFormat.JPEG,75,stream)) throw new IOException();
            } finally { image.recycle(); }
            if (!enabled()) return;
            if (print!=savedRun) { erase(); savedRun=print; }
            File[] files=frames();
            if (files.length>=CaptureSchedule.LIMIT) {
                for (int i=1;i<files.length;i+=2) if (!files[i].delete()) throw new IOException();
                synchronized(this) { schedule.thinned(print); }
            }
            File target=new File(dir,System.currentTimeMillis()+".jpg");
            if (!tmp.renameTo(target)) throw new IOException();
        } finally { tmp.delete(); }
    }
}
