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
        check("v7.18 update test newer than v7.17", UpdateProtocol.isNewer("v7.18","7.17"));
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
        check("releases url two", UpdateProtocol.RELEASES_URL.equals(
            "https://api.github.com/repos/flloyd401-jpg/couch-commander-android/releases?per_page=2"));
        int[] both=UpdateProtocol.selectReleaseIndexes(
            new boolean[]{false,false}, new boolean[]{false,false});
        check("select latest+previous", both[0]==0 && both[1]==1);
        int[] one=UpdateProtocol.selectReleaseIndexes(
            new boolean[]{false}, new boolean[]{false});
        check("select single no previous", one[0]==0 && one[1]==-1);
        int[] skipPre=UpdateProtocol.selectReleaseIndexes(
            new boolean[]{false,false}, new boolean[]{true,false});
        check("select skips prerelease", skipPre[0]==1 && skipPre[1]==-1);
        int[] skipDraft=UpdateProtocol.selectReleaseIndexes(
            new boolean[]{true,false}, new boolean[]{false,false});
        check("select skips draft", skipDraft[0]==1 && skipDraft[1]==-1);
        int[] none=UpdateProtocol.selectReleaseIndexes(
            new boolean[]{}, new boolean[]{});
        check("select empty", none[0]==-1 && none[1]==-1);
        check("select null", UpdateProtocol.selectReleaseIndexes(null,null)[0]==-1);
        String md="# Couch Commander v7.2\n\n## What's new\n"
            + "- **Update prompt** shows [notes](https://example.com) now\n"
            + "* Previous release underneath\n\n---\n"
            + "> quoted line\nUse `Check for updates`.";
        String fmt=UpdateProtocol.formatReleaseNotes(md,6000);
        check("format strips heading markers", fmt.startsWith("Couch Commander v7.2")
            && fmt.contains("What's new") && !fmt.contains("#"));
        check("format bullets+bold+link", fmt.contains("\u2022 Update prompt shows notes now")
            && fmt.contains("\u2022 Previous release underneath")
            && !fmt.contains("**") && !fmt.contains("example.com"));
        check("format drops rule, unquotes, unticks",
            !fmt.contains("---") && fmt.contains("quoted line")
            && fmt.contains("Use Check for updates.") && !fmt.contains("`"));
        check("format null/empty", UpdateProtocol.formatReleaseNotes(null,6000).equals("")
            && UpdateProtocol.formatReleaseNotes("  \n\n ",6000).equals(""));
        String longFmt=UpdateProtocol.formatReleaseNotes("word ".repeat(300),100);
        check("format truncates long", longFmt.length()<=101 && longFmt.endsWith("\u2026"));
        String hex64="a".repeat(64);
        check("digest parse", UpdateProtocol.sha256FromDigest("sha256:"+hex64).equals(hex64));
        check("digest upper", UpdateProtocol.sha256FromDigest("SHA256:"+hex64.toUpperCase()).equals(hex64));
        check("digest absent", UpdateProtocol.sha256FromDigest(null).equals("")
            && UpdateProtocol.sha256FromDigest("").equals(""));
        check("digest malformed", UpdateProtocol.sha256FromDigest("sha256:xyz").equals("")
            && UpdateProtocol.sha256FromDigest("md5:"+hex64).equals(""));
        check("hex encode", UpdateProtocol.hex(new byte[]{0x00,0x0f,(byte)0xff}).equals("000fff"));
        System.out.println(fails==0?"ALL PASS":fails+" FAILURES");
        if(fails>0) System.exit(1);
    }
}
