import com.tookus.irremote.ReportProtocol;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
public class TestReport {
    static int fails=0;
    static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok) fails++; }
    static String param(String url, String key) throws Exception {
        for (String p : url.substring(url.indexOf('?')+1).split("&")) {
            int eq = p.indexOf('=');
            if (p.substring(0,eq).equals(key))
                return URLDecoder.decode(p.substring(eq+1), StandardCharsets.UTF_8.name());
        }
        return null;
    }
    public static void main(String[] a) throws Exception {
        check("slug", ReportProtocol.REPO_SLUG.equals("flloyd401-jpg/couch-commander-android"));
        check("new issue url", ReportProtocol.NEW_ISSUE_URL.equals(
            "https://github.com/flloyd401-jpg/couch-commander-android/issues/new"));
        check("encode space %20", ReportProtocol.urlEncode("a b").equals("a%20b"));
        check("encode reserved", ReportProtocol.urlEncode("a&b=c?d#e+f").equals("a%26b%3Dc%3Fd%23e%2Bf"));
        check("encode newline", ReportProtocol.urlEncode("a\nb").equals("a%0Ab"));
        check("encode unreserved kept", ReportProtocol.urlEncode("Az09-_.~").equals("Az09-_.~"));
        check("encode utf8", ReportProtocol.urlEncode("\u2192").equals("%E2%86%92"));
        check("encode null", ReportProtocol.urlEncode(null).equals(""));

        check("title fallback", ReportProtocol.titleFor("", "7.39")
            .equals("[Android 7.39] Issue report"));
        check("title fallback null", ReportProtocol.titleFor(null, "7.39")
            .equals("[Android 7.39] Issue report"));
        check("title fallback blank lines", ReportProtocol.titleFor("\n  \n", "7.39")
            .equals("[Android 7.39] Issue report"));
        check("title first line", ReportProtocol.titleFor(
            "Hauser TV won't respond\ntried all 98 sets", "7.39")
            .equals("[Android 7.39] Hauser TV won't respond"));
        String longTitle = ReportProtocol.titleFor("x".repeat(300), "7.39");
        check("title capped", longTitle.length() <= 110 && longTitle.endsWith("\u2026"));

        check("redact api_key=", ReportProtocol.redact("api_key=abc123 rest")
            .equals("api_key=[redacted] rest"));
        check("redact token:", ReportProtocol.redact("token: xyz789")
            .equals("token: [redacted]"));
        check("redact password", ReportProtocol.redact("password=hunter2")
            .equals("password=[redacted]"));
        check("redact json", ReportProtocol.redact("{\"apiKey\": \"sekret\", \"ip\": \"192.168.1.5\"}")
            .equals("{\"apiKey\": \"[redacted]\", \"ip\": \"192.168.1.5\"}"));
        check("redact bearer", ReportProtocol.redact("Authorization Bearer abc.def")
            .contains("Bearer [redacted]") && !ReportProtocol.redact("Bearer abc.def").contains("abc"));
        check("redact github token shape", !ReportProtocol.redact(
            "leaked ghp_" + "A".repeat(36)).contains("ghp_"));
        check("redact keeps normal diag", ReportProtocol.redact(
            "Device: Living Room TV [Smart TV] Roku @192.168.1.20 transport=ecp")
            .contains("192.168.1.20"));
        check("redact null", ReportProtocol.redact(null).equals(""));

        String url = ReportProtocol.issueUrl("TV won't wake", "Phone: HONOR\nIR blaster: detected", "7.39");
        check("url base+labels", url.startsWith(ReportProtocol.NEW_ISSUE_URL + "?title=")
            && url.endsWith("&labels=bug"));
        check("url title param", "[Android 7.39] TV won't wake".equals(param(url, "title")));
        String body = param(url, "body");
        check("body has description", body.startsWith("TV won't wake"));
        check("body has diagnostics fenced", body.contains("```\nPhone: HONOR")
            && body.contains("IR blaster: detected\n```"));
        check("body warns review/LAN", body.contains("review before submitting")
            && body.contains("LAN IPs"));
        check("short url not truncated", !body.contains("truncated"));

        String bigDiag = "log line with some text 192.168.1.99\n".repeat(2000);
        String bigUrl = ReportProtocol.issueUrl("crash", bigDiag, "7.39");
        check("big url within cap", bigUrl.length() <= ReportProtocol.MAX_URL_LENGTH);
        check("big url uses the budget", bigUrl.length() > ReportProtocol.MAX_URL_LENGTH - 500);
        String bigBody = param(bigUrl, "body");
        check("big body marked truncated", bigBody.contains("diagnostics truncated")
            && bigBody.contains("Copy report"));
        check("big body still fenced+described", bigBody.startsWith("crash")
            && bigBody.trim().endsWith("```"));

        String hugeDesc = "word ".repeat(3000);
        String hugeUrl = ReportProtocol.issueUrl(hugeDesc, bigDiag, "7.39");
        check("huge description still fits", hugeUrl.length() <= ReportProtocol.MAX_URL_LENGTH);

        String fenceUrl = ReportProtocol.issueUrl("x", "before ``` after", "7.39");
        check("code fence in diag neutralized",
            !param(fenceUrl, "body").contains("before ``` after"));

        String secretUrl = ReportProtocol.issueUrl("x", "api_key=TOPSECRETVALUE", "7.39");
        check("secret never in url", !secretUrl.contains("TOPSECRETVALUE")
            && param(secretUrl, "body").contains("[redacted]"));

        String report = ReportProtocol.reportText("TV won't wake", bigDiag, "7.39");
        check("copy report untruncated", report.contains(bigDiag.trim())
            && report.startsWith("[Android 7.39] TV won't wake"));

        check("nulls safe", ReportProtocol.issueUrl(null, null, null)
            .startsWith(ReportProtocol.NEW_ISSUE_URL));
        System.out.println(fails==0?"ALL PASS":fails+" FAILURES");
        if(fails>0) System.exit(1);
    }
}
