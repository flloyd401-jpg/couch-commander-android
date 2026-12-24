import com.tookus.irremote.UpdateProtocol;
public class TestUpdate {
    static int fails=0;
    static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok) fails++; }
    public static void main(String[] a){
        check("slug constant", UpdateProtocol.REPO_SLUG.equals("flloyd401-jpg/couch-commander-android"));
        check("latest url", UpdateProtocol.LATEST_RELEASE_URL.equals(
            "https://api.github.com/repos/flloyd401-jpg/couch-commander-android/releases/latest"));
        check("auto delay 40s", UpdateProtocol.AUTO_CHECK_DELAY_MS==40000L);
        check("normalize v", UpdateProtocol.normalizeVersion("v7.1").equals("7.1"));
        check("normalize V+spaces", UpdateProtocol.normalizeVersion(" V7.1.2 ").equals("7.1.2"));
        check("normalize plain", UpdateProtocol.normalizeVersion("7.1").equals("7.1"));
        check("normalize null", UpdateProtocol.normalizeVersion(null).equals(""));
        check("newer minor", UpdateProtocol.isNewer("v7.2","7.1"));
        check("newer patch", UpdateProtocol.isNewer("v7.1.1","7.1"));
        check("same not newer", !UpdateProtocol.isNewer("v7.1","7.1"));
        check("same padded not newer", !UpdateProtocol.isNewer("v7.1.0","7.1"));
        check("older not newer", !UpdateProtocol.isNewer("v7.0","7.1"));
        check("numeric not lexical 7.10>7.9", UpdateProtocol.isNewer("v7.10","7.9"));
        check("major jump", UpdateProtocol.isNewer("v8.0","7.9.9"));
        check("prerelease older than release", !UpdateProtocol.isNewer("v7.2-beta","7.2"));
        check("release newer than prerelease", UpdateProtocol.isNewer("v7.2","7.2-beta"));
        check("build metadata ignored", !UpdateProtocol.isNewer("v7.1+build5","7.1"));
        check("garbage tag never newer", !UpdateProtocol.isNewer("nightly","7.1"));
        check("empty tag never newer", !UpdateProtocol.isNewer("","7.1"));
        check("null tag never newer", !UpdateProtocol.isNewer(null,"7.1"));
        check("compare equal", UpdateProtocol.compareVersions("7.1","7.1.0")==0);
        check("apk asset", UpdateProtocol.isApkAsset("CouchCommander.apk"));
        check("apk asset case", UpdateProtocol.isApkAsset("app.APK"));
        check("non-apk asset", !UpdateProtocol.isApkAsset("notes.txt"));
        check("pick none", UpdateProtocol.pickApkIndex(new String[]{"a.zip","b.txt"})==-1);
        check("pick first apk", UpdateProtocol.pickApkIndex(new String[]{"a.zip","app.apk"})==1);
        check("pick app over debug", UpdateProtocol.pickApkIndex(
            new String[]{"app-debug.apk","couch-commander.apk"})==1);
        check("pick non-debug fallback", UpdateProtocol.pickApkIndex(
            new String[]{"x-debug.apk","y.apk"})==1);
        check("pick null", UpdateProtocol.pickApkIndex(null)==-1);
        check("truncate short untouched",
            UpdateProtocol.truncateNotes("hello",700).equals("hello"));
        check("truncate null", UpdateProtocol.truncateNotes(null,700).equals(""));
        String longBody="word ".repeat(300);
        String cut=UpdateProtocol.truncateNotes(longBody,100);
        check("truncate length+ellipsis", cut.length()<=101 && cut.endsWith("\u2026"));
        check("truncate collapses blank lines",
            UpdateProtocol.truncateNotes("a\n\n\n\nb",700).equals("a\n\nb"));
        check("apk file name", UpdateProtocol.apkFileName("v7.2")
            .equals("couch-commander-7.2.apk"));
        check("apk file name sanitized",
            !UpdateProtocol.apkFileName("../../etc").contains("/"));
        System.out.println(fails==0?"ALL PASS":fails+" FAILURES");
        if(fails>0) System.exit(1);
    }
}
