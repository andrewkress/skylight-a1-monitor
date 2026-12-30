package local.andy.printmonitor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReleaseVersion {
    private static final String PART = "(0|[1-9][0-9]?)";
    private static final Pattern TAG = Pattern.compile("v([1-9][0-9]?)-" + PART + "[.]"
            + PART + "[.]" + PART);

    final String tag, name, label;
    final long code;

    private ReleaseVersion(String tag, long code, String name) {
        this.tag = tag;
        this.code = code;
        this.name = name;
        this.label = "v" + code / 1000000 + " · " + name;
    }

    static ReleaseVersion parse(String tag) {
        // Build 2 requires a numeric tag and uses it to construct the APK URL.
        if ("v2010200".equals(tag)) return new ReleaseVersion(tag, 2010200, "1.2.0");
        Matcher match = TAG.matcher(tag);
        if (!match.matches()) return null;
        long code = 0;
        for (int i = 1; i <= 4; i++) code = code * 100 + Integer.parseInt(match.group(i));
        if (code <= 2010200) return null;
        return new ReleaseVersion(tag, code, tag.substring(tag.indexOf('-') + 1));
    }
}
