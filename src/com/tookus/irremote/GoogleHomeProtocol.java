package com.tookus.irremote;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Google Home / Cast / Matter local-network helpers (v7.29, TV/speaker layout v7.30).
 *
 * Honest scope: there is no public "sign in to my Google Home account
 * and list/control everything" API a sideloaded app can just call.
 * Google's Home APIs need a Google Home Developer Console project,
 * OAuth consent, the downloadable Home APIs SDK (not a plain Maven
 * dependency in this no-Gradle build), Play services, Android 10+ and
 * a supported hub; cloud-to-cloud is for device makers, not remote
 * apps. The PS Vita has no Play services at all, so account sign-in
 * is impossible there.
 *
 * What IS possible locally, with no account and no cloud:
 *  - Cast discovery (_googlecast._tcp mDNS + :8008 eureka_info) and
 *    CastV2 control on TLS :8009 (receiver status, volume, mute,
 *    stop casting, media play/pause) -- speakers, displays, TVs and
 *    speaker groups that live in Google Home answer here.
 *  - Matter discovery (_matter._tcp operational, _matterc._udp
 *    commissionable): devices can be SEEN, but controlling one needs
 *    it commissioned into a fabric this app owns (multi-admin) or the
 *    Home APIs -- discovery alone grants no control, and this class
 *    never pretends otherwise.
 */
public final class GoogleHomeProtocol {
    private GoogleHomeProtocol() {}

    public static final String[] MDNS_SERVICES = {
            "_googlecast._tcp.local",
            "_matter._tcp.local",
            "_matterc._udp.local",
            // v7.31 bulbs, every local way they announce themselves:
            "_hap._tcp.local",   // HomeKit bulbs/plugs
            "_hue._tcp.local",   // Philips Hue Bridge
            "_miio._udp.local",  // Xiaomi / Yeelight (miio)
            "_wled._tcp.local",  // WLED strips/bulbs (v7.33)
            "_shelly._tcp.local", // Shelly bulbs/relays (v7.33)
            "_elg._tcp.local",   // Elgato lights (v7.33)
    };
    static final String[] MDNS_KNOWN = {"_googlecast._tcp",
            "_matterc._udp", "_matter._tcp", "_hap._tcp",
            "_hue._tcp", "_miio._udp", "_wled._tcp",
            "_shelly._tcp", "_elg._tcp"};
    public static final String NS_CONNECTION =
            "urn:x-cast:com.google.cast.tp.connection";
    public static final String NS_RECEIVER =
            "urn:x-cast:com.google.cast.receiver";
    public static final String NS_MEDIA =
            "urn:x-cast:com.google.cast.media";
    public static final String GOOGLE_HOME_PACKAGE =
            "com.google.android.apps.chromecast.app";

    // ---------- mDNS parsing (Cast + Matter) ----------
    private static int u16(byte[] d, int off) {
        return off + 1 < d.length
                ? ((d[off] & 0xFF) << 8) | (d[off + 1] & 0xFF) : 0;
    }
    private static Object[] dnsName(byte[] d, int len, int off) {
        StringBuilder name = new StringBuilder();
        int next = -1, jumps = 0;
        while (off >= 0 && off < len && jumps < 20) {
            int l = d[off] & 0xFF;
            if (l == 0) { if (next < 0) next = off + 1; break; }
            if ((l & 0xC0) == 0xC0) {
                if (off + 1 >= len) break;
                if (next < 0) next = off + 2;
                off = ((l & 0x3F) << 8) | (d[off + 1] & 0xFF);
                jumps++;
                continue;
            }
            if (off + 1 + l > len) break;
            if (name.length() > 0) name.append('.');
            name.append(new String(d, off + 1, l, StandardCharsets.UTF_8));
            off += 1 + l;
        }
        return new Object[]{name.toString(), next < 0 ? len : next};
    }

    /**
     * Parse one mDNS response for Cast/Matter services.
     * Returns {kind, name, model, detail, instanceFqdn} where kind is
     * "cast", "matter" (operational) or "matterc" (commissionable),
     * or null if the packet carries none of those services.
     */
    public static String[] parseMdns(byte[] d, int len) {
        if (d == null || len < 12) return null;
        int qd = u16(d, 4), total = u16(d, 6) + u16(d, 8) + u16(d, 10);
        int off = 12;
        for (int i = 0; i < qd && off < len; i++)
            off = (Integer) dnsName(d, len, off)[1] + 4;
        String service = "", instance = "";
        Map<String, String> txt = new LinkedHashMap<>();
        for (int i = 0; i < total && off + 10 <= len; i++) {
            Object[] nm = dnsName(d, len, off);
            String recName = (String) nm[0];
            off = (Integer) nm[1];
            if (off + 10 > len) break;
            int type = u16(d, off), rdlen = u16(d, off + 8);
            int rdata = off + 10;
            if (rdata + rdlen > len) break;
            String low = recName.toLowerCase(Locale.US);
            for (String svc : MDNS_KNOWN) {
                if (low.contains(svc)) {
                    if (service.isEmpty()) service = svc;
                    int idx = low.indexOf("." + svc);
                    if (idx > 0 && instance.isEmpty())
                        instance = recName.substring(0, idx);
                }
            }
            if (type == 12) { // PTR -> instance FQDN
                String target = (String) dnsName(d, len, rdata)[0];
                String lt = target.toLowerCase(Locale.US);
                for (String svc : MDNS_KNOWN) {
                    int idx = lt.indexOf("." + svc);
                    if (idx > 0) {
                        if (service.isEmpty()) service = svc;
                        if (instance.isEmpty())
                            instance = target.substring(0, idx);
                    }
                }
            } else if (type == 16) { // TXT key=value
                int p = rdata, end = rdata + rdlen;
                while (p < end) {
                    int l = d[p] & 0xFF;
                    if (p + 1 + l > end) break;
                    String kv = new String(d, p + 1, l,
                            StandardCharsets.UTF_8);
                    int eq = kv.indexOf('=');
                    if (eq > 0) txt.put(
                            kv.substring(0, eq).toLowerCase(Locale.US),
                            kv.substring(eq + 1).trim());
                    else if (!kv.isEmpty())
                        txt.put(kv.toLowerCase(Locale.US), "");
                    p += 1 + l;
                }
            }
            off = rdata + rdlen;
        }
        if (service.isEmpty()) return null;
        String fqdn = instance.isEmpty() ? ""
                : instance + "." + service + ".local";
        if (service.contains("googlecast")) {
            String name = firstNonEmpty(txt.get("fn"),
                    StreamingProtocol.cleanInstanceName(instance));
            String model = firstNonEmpty(txt.get("md"), "");
            String detail = castKind(name, model, txt.get("ca"));
            return new String[]{"cast", name, model, detail, fqdn};
        }
        if (service.contains("_hap")) {
            // HomeKit accessory. TXT ci = category: 5 = lightbulb,
            // 7 = outlet, 8 = switch, 9 = thermostat...
            String name = firstNonEmpty(txt.get("md"),
                    StreamingProtocol.cleanInstanceName(instance));
            String ci = txt.get("ci");
            boolean bulb = "5".equals(ci);
            boolean humid = "22".equals(ci) || "23".equals(ci);
            String detail = bulb ? "HomeKit light bulb"
                    : "7".equals(ci) ? "HomeKit outlet"
                    : "8".equals(ci) ? "HomeKit switch"
                    : "22".equals(ci) ? "HomeKit humidifier"
                    : "23".equals(ci) ? "HomeKit dehumidifier"
                    : "19".equals(ci) ? "HomeKit air purifier"
                    : "HomeKit accessory";
            if (txt.get("id") != null) detail += " • " + txt.get("id");
            return new String[]{bulb ? "light" : humid ? "humidifier" : "hap", name,
                    "HomeKit", detail, fqdn};
        }
        if (service.contains("_hue")) {
            String name = firstNonEmpty(txt.get("md"),
                    StreamingProtocol.cleanInstanceName(instance));
            return new String[]{"huebridge",
                    name.isEmpty() ? "Hue Bridge" : name, "Philips Hue",
                    "Hue Bridge — pair in Smart lights > Philips Hue",
                    fqdn};
        }
        if (service.contains("_miio")) {
            String name = StreamingProtocol
                    .cleanInstanceName(instance);
            return new String[]{"light",
                    name.isEmpty() ? "Xiaomi / Yeelight device" : name,
                    "Yeelight", "Xiaomi miio device — Yeelight bulbs "
                    + "also answer the Yeelight scan (LAN Control on)",
                    fqdn};
        }
        if (service.contains("_wled") || service.contains("_shelly")
                || service.contains("_elg")) {
            String brand = service.contains("_wled") ? "WLED"
                    : service.contains("_shelly") ? "Shelly" : "Elgato";
            String name = firstNonEmpty(txt.get("md"),
                    StreamingProtocol.cleanInstanceName(instance));
            return new String[]{"light",
                    name.isEmpty() ? brand + " light" : name, brand,
                    brand + " bulb — local control right here", fqdn};
        }
        boolean commissionable = service.contains("matterc");
        String name = firstNonEmpty(txt.get("dn"),
                commissionable ? "Matter device (ready to pair)"
                        : "Matter device");
        StringBuilder detail = new StringBuilder(commissionable
                ? "Ready to pair (commissioning window open)"
                : "On a Matter fabric (operational)");
        String vp = txt.get("vp");
        if (vp != null && !vp.isEmpty())
            detail.append(" • vendor+product ").append(vp);
        String dt = txt.get("dt");
        String dtLabel = matterDeviceType(dt);
        if (!dtLabel.isEmpty()) detail.append(" • ").append(dtLabel);
        else if (dt != null && !dt.isEmpty())
            detail.append(" • device type ").append(dt);
        if (!commissionable && instance.contains("-"))
            detail.append(" • node ").append(instance.length() > 17
                    ? instance.substring(instance.length() - 8) : instance);
        // A Matter light bulb is a light first (v7.31): it lands in
        // Lights & bulbs with the other bulbs, honestly labelled
        // view-only until commissioned into a fabric we own.
        boolean matterLight = isMatterLight(dt);
        if (matterLight && (name.startsWith("Matter device")))
            name = "Matter light bulb";
        return new String[]{matterLight ? "light"
                : commissionable ? "matterc" : "matter",
                name, matterLight ? "Matter" : "",
                detail.toString(), fqdn};
    }

    private static String firstNonEmpty(String a, String b) {
        return a != null && !a.trim().isEmpty() ? a.trim()
                : (b == null ? "" : b.trim());
    }

    /** Matter device-type id (TXT dt=, decimal or hex) -> label.
     *  IDs from the Matter device library: 0x0100 on/off light,
     *  0x0101 dimmable light, 0x010C colour-temp light, 0x010D
     *  extended-colour light, 0x010A/0x010B plug/switch units... */
    public static String matterDeviceType(String dt) {
        int id = matterTypeId(dt);
        switch (id) {
            case 0x0100: return "on/off light";
            case 0x0101: return "dimmable light";
            case 0x010C: return "colour-temperature light";
            case 0x010D: return "colour light";
            case 0x010A: return "on/off plug-in unit";
            case 0x010B: return "dimmable plug-in unit";
            case 0x0103: return "on/off switch";
            case 0x0104: return "dimmer switch";
            case 0x0301: return "thermostat";
            case 0x000A: return "door lock";
            case 0x0202: return "window covering";
            case 0x002B: return "fan";
            default: return "";
        }
    }
    public static boolean isMatterLight(String dt) {
        int id = matterTypeId(dt);
        return id == 0x0100 || id == 0x0101
                || id == 0x010C || id == 0x010D;
    }
    static int matterTypeId(String dt) {
        if (dt == null || dt.trim().isEmpty()) return -1;
        String t = dt.trim().toLowerCase(Locale.US);
        try {
            // dt may list several types: "269,22" -- first wins.
            t = t.split("[,+]")[0].trim();
            return t.startsWith("0x")
                    ? Integer.parseInt(t.substring(2), 16)
                    : Integer.parseInt(t);
        } catch (Exception e) { return -1; }
    }

    /** Friendly Cast kind from name/model/capabilities. ca bit 0 =
     *  video out, bit 2 = audio out (observed Cast TXT); model text
     *  wins when it is explicit. Never over-claims: unknown = Cast. */
    public static String castKind(String name, String model, String ca) {
        String m = (model == null ? "" : model).toLowerCase(Locale.US);
        String n = (name == null ? "" : name).toLowerCase(Locale.US);
        if (m.contains("group") || n.endsWith(" group"))
            return "Speaker group";
        if (m.contains("nest hub") || m.contains("home hub")
                || m.contains("smart display") || m.contains("nest display"))
            return "Smart display";
        if (m.contains("chromecast") || m.contains("google tv")
                || m.contains("android tv") || m.contains("shield")
                || m.contains(" tv") || m.endsWith("tv")
                || m.contains("2k") || m.contains("4k")
                || m.contains("uhd") || m.contains("qled")
                || m.contains("oled") || m.contains("led tv"))
            return "Cast TV / streamer";
        if (m.contains("nest mini") || m.contains("home mini")
                || m.contains("nest audio") || m.contains("google home")
                || m.contains("nest wifi") || m.contains("speaker"))
            return "Speaker";
        try {
            int caps = Integer.parseInt(ca == null ? "" : ca.trim());
            if ((caps & 1) != 0) return "Cast TV / streamer";
            if ((caps & 4) != 0) return "Speaker";
        } catch (Exception ignored) {}
        return "Cast device";
    }

    /** Layout category for a saved Google Home row: "tv", "speaker",
     *  "group", "display", "matter" or "cast". Re-derives from
     *  model/name so rows saved by older versions (e.g. a "2K TV"
     *  named janda) still lay out as TVs, not speakers. */
    public static String castCategory(String kind, String name,
                                      String model, String detail) {
        if ("humidifier".equals(kind)) return "humidifier";
        if (MideaProtocol.looksLikeHumidifier(
                (name == null ? "" : name) + " "
                + (model == null ? "" : model) + " "
                + (detail == null ? "" : detail)))
            return "humidifier";
        if ("light".equals(kind)) return "light";
        if (kind != null && kind.startsWith("matter")) return "matter";
        String d = detail == null ? "" : detail;
        String derived = castKind(name, model, "");
        String use = "Cast device".equals(derived) && !d.isEmpty()
                ? d : derived;
        if (use.contains("TV") || use.contains("streamer")) return "tv";
        if (use.contains("group")) return "group";
        if (use.contains("display")) return "display";
        if (use.contains("Speaker")) return "speaker";
        return "cast";
    }

    // ---------- CastV2 wire format ----------
    // CastMessage protobuf: 1 protocol_version varint (0 = CASTV2_1_0),
    // 2 source_id, 3 destination_id, 4 namespace, 5 payload_type
    // varint (0 = STRING), 6 payload_utf8. Framed by a 4-byte
    // big-endian length. This is the same channel the Cast SDK uses;
    // receivers accept it from any sender on the LAN (no account).
    private static void varint(ByteArrayOutputStream out, long v) {
        while (true) {
            int b = (int) (v & 0x7F);
            v >>>= 7;
            if (v == 0) { out.write(b); return; }
            out.write(b | 0x80);
        }
    }
    private static void fieldVarint(ByteArrayOutputStream out, int num,
                                    long v) {
        varint(out, (num << 3) | 0);
        varint(out, v);
    }
    private static void fieldString(ByteArrayOutputStream out, int num,
                                    String s) {
        byte[] b = (s == null ? "" : s).getBytes(StandardCharsets.UTF_8);
        varint(out, (num << 3) | 2);
        varint(out, b.length);
        out.write(b, 0, b.length);
    }
    /** One framed CastV2 message, ready for the TLS socket. */
    public static byte[] castFrame(String source, String dest,
                                   String namespace, String payloadJson) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        fieldVarint(body, 1, 0);
        fieldString(body, 2, source);
        fieldString(body, 3, dest);
        fieldString(body, 4, namespace);
        fieldVarint(body, 5, 0);
        fieldString(body, 6, payloadJson);
        byte[] b = body.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write((b.length >>> 24) & 0xFF);
        out.write((b.length >>> 16) & 0xFF);
        out.write((b.length >>> 8) & 0xFF);
        out.write(b.length & 0xFF);
        out.write(b, 0, b.length);
        return out.toByteArray();
    }
    /** Decode one CastMessage body -> {namespace, payloadUtf8} or null. */
    public static String[] parseCastMessage(byte[] d, int len) {
        if (d == null || len < 2) return null;
        String namespace = "", payload = "";
        int off = 0;
        while (off < len) {
            long[] tag = readVarint(d, len, off);
            if (tag == null) break;
            off = (int) tag[1];
            int field = (int) (tag[0] >>> 3), wire = (int) (tag[0] & 7);
            if (wire == 0) {
                long[] v = readVarint(d, len, off);
                if (v == null) break;
                off = (int) v[1];
            } else if (wire == 2) {
                long[] l = readVarint(d, len, off);
                if (l == null) break;
                off = (int) l[1];
                int n = (int) l[0];
                if (n < 0 || off + n > len) break;
                String s = new String(d, off, n, StandardCharsets.UTF_8);
                if (field == 4) namespace = s;
                else if (field == 6) payload = s;
                off += n;
            } else break; // unknown wire type: stop, keep what we have
        }
        return namespace.isEmpty() && payload.isEmpty() ? null
                : new String[]{namespace, payload};
    }
    private static long[] readVarint(byte[] d, int len, int off) {
        long v = 0; int shift = 0;
        while (off < len && shift < 64) {
            int b = d[off++] & 0xFF;
            v |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return new long[]{v, off};
            shift += 7;
        }
        return null;
    }

    public static String connectPayload() {
        return "{\"type\":\"CONNECT\"}";
    }
    public static String getReceiverStatusPayload(int requestId) {
        return "{\"type\":\"GET_STATUS\",\"requestId\":" + requestId + "}";
    }
    public static String setVolumePayload(double level, Boolean muted,
                                          int requestId) {
        StringBuilder sb = new StringBuilder(
                "{\"type\":\"SET_VOLUME\",\"volume\":{");
        boolean first = true;
        if (level >= 0) {
            double clamped = Math.max(0, Math.min(1, level));
            sb.append("\"level\":").append(
                    String.format(Locale.US, "%.3f", clamped));
            first = false;
        }
        if (muted != null) {
            if (!first) sb.append(',');
            sb.append("\"muted\":").append(muted);
        }
        sb.append("},\"requestId\":").append(requestId).append('}');
        return sb.toString();
    }
    public static String stopPayload(String sessionId, int requestId) {
        return "{\"type\":\"STOP\",\"sessionId\":\""
                + jsonEscape(sessionId) + "\",\"requestId\":"
                + requestId + "}";
    }
    public static String mediaStatusPayload(int requestId) {
        return "{\"type\":\"GET_STATUS\",\"requestId\":" + requestId + "}";
    }
    public static String mediaCommandPayload(String type, long mediaSessionId,
                                             int requestId) {
        return "{\"type\":\"" + type + "\",\"mediaSessionId\":"
                + mediaSessionId + ",\"requestId\":" + requestId + "}";
    }
    public static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    // ---------- Receiver / media status (light JSON scraping) ----------
    // Status payloads are small and well-formed; targeted extraction
    // keeps this class dependency-free and unit-testable off-device.
    public static String jsonString(String json, String field) {
        if (json == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\"" + field + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
                .matcher(json);
        return m.find() ? m.group(1).replace("\\\"", "\"")
                .replace("\\\\", "\\") : "";
    }
    public static double jsonDouble(String json, String field, double dflt) {
        if (json == null) return dflt;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\"" + field + "\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?)")
                .matcher(json);
        try { return m.find() ? Double.parseDouble(m.group(1)) : dflt; }
        catch (Exception e) { return dflt; }
    }
    public static boolean jsonBool(String json, String field, boolean dflt) {
        if (json == null) return dflt;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\"" + field + "\"\\s*:\\s*(true|false)").matcher(json);
        return m.find() ? "true".equals(m.group(1)) : dflt;
    }
    /** Human one-liner from a RECEIVER_STATUS payload. */
    public static String receiverStatusLine(String json) {
        if (json == null || json.isEmpty()) return "No status reply";
        String app = jsonString(json, "displayName");
        String statusText = jsonString(json, "statusText");
        double level = jsonDouble(json, "level", -1);
        boolean muted = jsonBool(json, "muted", false);
        StringBuilder sb = new StringBuilder();
        if (!app.isEmpty() && !"Backdrop".equalsIgnoreCase(app)) {
            sb.append(app);
            if (!statusText.isEmpty()
                    && !statusText.equalsIgnoreCase(app))
                sb.append(" — ").append(statusText);
        } else sb.append("Idle (nothing casting)");
        if (level >= 0)
            sb.append(" • volume ").append(Math.round(level * 100))
                    .append('%');
        if (muted) sb.append(" • muted");
        return sb.toString();
    }
}
