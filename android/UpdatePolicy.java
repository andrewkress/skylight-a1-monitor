package local.andy.printmonitor;

import java.io.*;
import java.util.Arrays;

final class UpdatePolicy {
    static final int LIMIT = 32 * 1024 * 1024;

    static boolean relaunch(boolean staging, boolean home, long offered, long installed) {
        return !staging && (home || (offered > 0 && offered == installed));
    }

    static boolean accepts(String app, long installed, byte[] signer, String candidate,
                           long code, long expected, byte[] key, boolean debug) {
        return app.equals(candidate) && code > installed && code == expected
            && !debug && signer != null && signer.length > 0 && Arrays.equals(signer, key);
    }

    static int copy(InputStream in, OutputStream out, int limit) throws IOException {
        byte[] buffer = new byte[16384];
        int total = 0;
        for (int n; (n = in.read(buffer)) != -1;) {
            if (n > limit - total) throw new IOException("Download too large");
            out.write(buffer, 0, n);
            total += n;
        }
        return total;
    }
}
