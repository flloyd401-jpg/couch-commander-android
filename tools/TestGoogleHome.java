import com.tookus.irremote.GoogleHomeProtocol;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** v7.29 Google Home tab: CastV2 framing, status lines, mDNS parse. */
public class TestGoogleHome {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    static void name(ByteArrayOutputStream o, String fqdn) {
        for (String label : fqdn.split("\\.")) {
            byte[] b = label.getBytes(StandardCharsets.UTF_8);
            o.write(b.length); o.write(b, 0, b.length);
        }
        o.write(0);
    }
    static void u16(ByteArrayOutputStream o, int v) {
        o.write((v >>> 8) & 0xFF); o.write(v & 0xFF);
    }
    /** Build an mDNS response: PTR + TXT for one service instance. */
    static byte[] mdns(String service, String instance, String... txt) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        u16(o, 0); u16(o, 0x8400); u16(o, 0); u16(o, 2); u16(o, 0); u16(o, 0);
        // PTR service -> instance.service
        name(o, service); u16(o, 12); u16(o, 1); u16(o, 0); u16(o, 120);
        ByteArrayOutputStream rd = new ByteArrayOutputStream();
        name(rd, instance + "." + service);
        u16(o, rd.size()); o.write(rd.toByteArray(), 0, rd.size());
        // TXT instance.service
        name(o, instance + "." + service); u16(o, 16); u16(o, 1);
        u16(o, 0); u16(o, 120);
        ByteArrayOutputStream td = new ByteArrayOutputStream();
        for (String kv : txt) {
            byte[] b = kv.getBytes(StandardCharsets.UTF_8);
            td.write(b.length); td.write(b, 0, b.length);
        }
        u16(o, td.size()); o.write(td.toByteArray(), 0, td.size());
        return o.toByteArray();
    }
    public static void main(String[] args) {
        // CastV2 frame round-trip
        byte[] frame = GoogleHomeProtocol.castFrame("sender-0",
                "receiver-0", GoogleHomeProtocol.NS_RECEIVER,
                GoogleHomeProtocol.getReceiverStatusPayload(7));
        int len = ((frame[0] & 0xFF) << 24) | ((frame[1] & 0xFF) << 16)
                | ((frame[2] & 0xFF) << 8) | (frame[3] & 0xFF);
        check("frame length prefix", len == frame.length - 4);
        String[] msg = GoogleHomeProtocol.parseCastMessage(
                java.util.Arrays.copyOfRange(frame, 4, frame.length), len);
        check("namespace round-trip", msg != null
                && GoogleHomeProtocol.NS_RECEIVER.equals(msg[0]));
        check("payload round-trip", msg != null
                && msg[1].contains("GET_STATUS")
                && msg[1].contains("\"requestId\":7"));
        check("connect payload",
                GoogleHomeProtocol.connectPayload().contains("CONNECT"));
        String vol = GoogleHomeProtocol.setVolumePayload(0.35, null, 3);
        check("set volume level", vol.contains("\"level\":0.350")
                && !vol.contains("muted"));
        String mute = GoogleHomeProtocol.setVolumePayload(-1, true, 4);
        check("set volume mute only", mute.contains("\"muted\":true")
                && !mute.contains("level"));
        check("volume clamped",
                GoogleHomeProtocol.setVolumePayload(2, null, 1)
                        .contains("1.000"));
        check("stop payload", GoogleHomeProtocol.stopPayload("abc", 2)
                .contains("\"sessionId\":\"abc\""));
        check("media pause payload",
                GoogleHomeProtocol.mediaCommandPayload("PAUSE", 42, 5)
                        .contains("\"mediaSessionId\":42"));

        // Receiver status line
        String playing = "{\"type\":\"RECEIVER_STATUS\",\"status\":{"
                + "\"applications\":[{\"displayName\":\"YouTube\","
                + "\"statusText\":\"Lo-fi beats\",\"sessionId\":\"s1\","
                + "\"transportId\":\"t1\"}],"
                + "\"volume\":{\"level\":0.4,\"muted\":false}}}";
        String line = GoogleHomeProtocol.receiverStatusLine(playing);
        check("status playing line", line.contains("YouTube")
                && line.contains("40%"));
        check("status sessionId",
                "s1".equals(GoogleHomeProtocol.jsonString(playing,
                        "sessionId")));
        String idle = "{\"status\":{\"applications\":[{"
                + "\"displayName\":\"Backdrop\"}],"
                + "\"volume\":{\"level\":0.2,\"muted\":true}}}";
        String idleLine = GoogleHomeProtocol.receiverStatusLine(idle);
        check("status idle+muted", idleLine.contains("Idle")
                && idleLine.contains("muted"));

        // Cast kind heuristics
        check("kind speaker", "Speaker".equals(GoogleHomeProtocol
                .castKind("Kitchen", "Nest Mini", "")));
        check("kind display", "Smart display".equals(GoogleHomeProtocol
                .castKind("Bedroom", "Nest Hub", "")));
        check("kind tv", "Cast TV / streamer".equals(GoogleHomeProtocol
                .castKind("Living Room TV", "Chromecast", "")));
        check("kind ca video", "Cast TV / streamer".equals(
                GoogleHomeProtocol.castKind("X", "", "5")));
        check("kind unknown", "Cast device".equals(
                GoogleHomeProtocol.castKind("X", "", "")));
        // v7.30: janda is a TV (model "2K TV"), not a speaker
        check("kind 2K TV", "Cast TV / streamer".equals(
                GoogleHomeProtocol.castKind("janda", "2K TV", "")));
        check("category janda tv", "tv".equals(
                GoogleHomeProtocol.castCategory("cast", "janda",
                        "2K TV", "Cast TV / streamer")));
        check("category old row tv by model", "tv".equals(
                GoogleHomeProtocol.castCategory("cast", "janda",
                        "2K TV", "Cast device")));
        check("category speaker", "speaker".equals(
                GoogleHomeProtocol.castCategory("cast",
                        "Master Bedroom speaker", "Google Home",
                        "Speaker")));
        check("category group", "group".equals(
                GoogleHomeProtocol.castCategory("cast", "Home group",
                        "Google Cast Group", "Speaker group")));
        check("category matter", "matter".equals(
                GoogleHomeProtocol.castCategory("matterc", "Plug",
                        "", "Ready to pair")));

        // mDNS: Cast with fn/md TXT
        byte[] cast = mdns("_googlecast._tcp.local", "Kitchen-abc123",
                "fn=Kitchen speaker", "md=Nest Mini", "ca=4");
        String[] hit = GoogleHomeProtocol.parseMdns(cast, cast.length);
        check("mdns cast kind", hit != null && "cast".equals(hit[0]));
        check("mdns cast name", hit != null
                && "Kitchen speaker".equals(hit[1]));
        check("mdns cast model+detail", hit != null
                && "Nest Mini".equals(hit[2])
                && "Speaker".equals(hit[3]));

        // mDNS: Matter commissionable
        byte[] matterc = mdns("_matterc._udp.local", "A5F15790B0D15F32",
                "D=1234", "VP=65521+32768", "CM=1", "DN=Hall plug");
        String[] mh = GoogleHomeProtocol.parseMdns(matterc, matterc.length);
        check("mdns matterc kind", mh != null && "matterc".equals(mh[0]));
        check("mdns matterc name/detail", mh != null
                && "Hall plug".equals(mh[1])
                && mh[3].contains("Ready to pair"));

        // mDNS: Matter operational (fabric-node instance)
        byte[] matter = mdns("_matter._tcp.local",
                "2906C908D115D362-8FC7772401CD0696");
        String[] oh = GoogleHomeProtocol.parseMdns(matter, matter.length);
        check("mdns matter operational", oh != null
                && "matter".equals(oh[0])
                && oh[3].contains("fabric"));

        check("mdns garbage null",
                GoogleHomeProtocol.parseMdns(new byte[4], 4) == null);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
