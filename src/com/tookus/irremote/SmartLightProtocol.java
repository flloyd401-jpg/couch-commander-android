package com.tookus.irremote;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java protocol builders/parsers for non-Govee smart lights
 * (WiZ, Yeelight, Philips Hue, Nanoleaf, LIFX, Razer Chroma).
 * No Android deps -> unit-testable on the JVM. Govee lives in GoveeProtocol.
 */
public final class SmartLightProtocol {
    private SmartLightProtocol() {}

    public static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    static String esc(String s) { return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\""); }
    static String str(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json == null ? "" : json);
        return m.find() ? m.group(1) : "";
    }
    static Integer num(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?\\d+)").matcher(json == null ? "" : json);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    /** Shared state shape across brands. */
    public static final class State {
        public boolean known = false, on = false;
        public int brightness = -1, r = -1, g = -1, b = -1, kelvin = 0;
    }

    // ---------- color helpers ----------
    /** RGB -> {hueDeg 0-359, sat 0-100, val 0-100} */
    public static int[] rgbToHsv(int r, int g, int b) {
        float rf = r / 255f, gf = g / 255f, bf = b / 255f;
        float max = Math.max(rf, Math.max(gf, bf)), min = Math.min(rf, Math.min(gf, bf));
        float d = max - min, h = 0;
        if (d > 0) {
            if (max == rf) h = 60 * (((gf - bf) / d) % 6);
            else if (max == gf) h = 60 * ((bf - rf) / d + 2);
            else h = 60 * ((rf - gf) / d + 4);
        }
        if (h < 0) h += 360;
        int sat = max == 0 ? 0 : Math.round(d / max * 100);
        return new int[]{Math.round(h) % 360, sat, Math.round(max * 100)};
    }
    /** HSV (deg, %, %) -> {r,g,b} 0-255 */
    public static int[] hsvToRgb(int hueDeg, int satPct, int valPct) {
        float h = ((hueDeg % 360) + 360) % 360, s = clamp(satPct, 0, 100) / 100f,
              v = clamp(valPct, 0, 100) / 100f;
        float c = v * s, x = c * (1 - Math.abs((h / 60f) % 2 - 1)), m = v - c;
        float rf, gf, bf;
        if (h < 60) { rf = c; gf = x; bf = 0; }
        else if (h < 120) { rf = x; gf = c; bf = 0; }
        else if (h < 180) { rf = 0; gf = c; bf = x; }
        else if (h < 240) { rf = 0; gf = x; bf = c; }
        else if (h < 300) { rf = x; gf = 0; bf = c; }
        else { rf = c; gf = 0; bf = x; }
        return new int[]{Math.round((rf + m) * 255), Math.round((gf + m) * 255), Math.round((bf + m) * 255)};
    }
    /** Approximate Kelvin -> RGB (for brands without native temp, e.g. Razer). */
    public static int[] kelvinToRgb(int kelvin) {
        double t = clamp(kelvin, 1000, 12000) / 100.0;
        double r = t <= 66 ? 255 : 329.698727446 * Math.pow(t - 60, -0.1332047592);
        double g = t <= 66 ? 99.4708025861 * Math.log(t) - 161.1195681661
                           : 288.1221695283 * Math.pow(t - 60, -0.0755148492);
        double b = t >= 66 ? 255 : (t <= 19 ? 0 : 138.5177312231 * Math.log(t - 10) - 305.0447927307);
        return new int[]{clamp((int) Math.round(r), 0, 255),
                clamp((int) Math.round(g), 0, 255), clamp((int) Math.round(b), 0, 255)};
    }

    // ---------- WiZ (UDP 38899 JSON, no auth) ----------
    public static final int WIZ_PORT = 38899;
    public static String wizGetPilot() { return "{\"id\":1,\"method\":\"getPilot\",\"params\":{}}"; }
    public static String wizPower(boolean on) {
        return "{\"id\":1,\"method\":\"setState\",\"params\":{\"state\":" + on + "}}";
    }
    public static String wizBrightness(int pct) {
        // WiZ rejects dimming below 10.
        return "{\"id\":1,\"method\":\"setPilot\",\"params\":{\"state\":true,\"dimming\":"
                + clamp(pct, 10, 100) + "}}";
    }
    public static String wizColor(int r, int g, int b, int pct) {
        return "{\"id\":1,\"method\":\"setPilot\",\"params\":{\"state\":true,\"r\":" + clamp(r, 0, 255)
                + ",\"g\":" + clamp(g, 0, 255) + ",\"b\":" + clamp(b, 0, 255)
                + ",\"c\":0,\"w\":0,\"dimming\":" + clamp(pct, 10, 100) + "}}";
    }
    public static String wizKelvin(int kelvin, int pct) {
        return "{\"id\":1,\"method\":\"setPilot\",\"params\":{\"state\":true,\"temp\":"
                + clamp(kelvin, 2200, 6500) + ",\"dimming\":" + clamp(pct, 10, 100) + "}}";
    }
    public static State parseWizState(String json) {
        State s = new State();
        if (json == null || !json.contains("getPilot")) return s;
        s.known = true;
        s.on = json.contains("\"state\":true") || json.contains("\"state\": true");
        Integer d = num(json, "dimming"); if (d != null) s.brightness = clamp(d, 0, 100);
        Integer r = num(json, "r"), g = num(json, "g"), b = num(json, "b");
        if (r != null && g != null && b != null) { s.r = r; s.g = g; s.b = b; }
        Integer t = num(json, "temp"); if (t != null) s.kelvin = t;
        return s;
    }
    public static String wizMac(String json) { return str(json, "mac"); }

    // ---------- Yeelight (TCP 55443 JSON-RPC, LAN Control must be enabled) ----------
    public static final int YEELIGHT_PORT = 55443;
    public static String yeelightDiscovery() {
        return "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1982\r\n"
                + "MAN: \"ssdp:discover\"\r\nST: wifi_bulb\r\n\r\n";
    }
    public static String yeelightPower(boolean on) {
        return "{\"id\":1,\"method\":\"set_power\",\"params\":[\"" + (on ? "on" : "off")
                + "\",\"smooth\",300]}\r\n";
    }
    public static String yeelightBrightness(int pct) {
        return "{\"id\":1,\"method\":\"set_bright\",\"params\":[" + clamp(pct, 1, 100)
                + ",\"smooth\",300]}\r\n";
    }
    public static String yeelightColor(int r, int g, int b) {
        int packed = (clamp(r, 0, 255) << 16) | (clamp(g, 0, 255) << 8) | clamp(b, 0, 255);
        return "{\"id\":1,\"method\":\"set_rgb\",\"params\":[" + packed + ",\"smooth\",300]}\r\n";
    }
    public static String yeelightKelvin(int kelvin) {
        return "{\"id\":1,\"method\":\"set_ct_abx\",\"params\":[" + clamp(kelvin, 1700, 6500)
                + ",\"smooth\",300]}\r\n";
    }
    public static String yeelightGetProp() {
        return "{\"id\":1,\"method\":\"get_prop\",\"params\":[\"power\",\"bright\",\"ct\",\"rgb\",\"color_mode\"]}\r\n";
    }
    /** get_prop result: {"id":1,"result":["on","80","4000","16711680","2"]} */
    public static State parseYeelightState(String json) {
        State s = new State();
        if (json == null) return s;
        Matcher m = Pattern.compile("\"result\"\\s*:\\s*\\[([^]]*)]").matcher(json);
        if (!m.find()) return s;
        List<String> vals = new ArrayList<>();
        Matcher vm = Pattern.compile("\"([^\"]*)\"").matcher(m.group(1));
        while (vm.find()) vals.add(vm.group(1));
        if (vals.isEmpty()) return s;
        s.known = true;
        s.on = vals.get(0).equals("on");
        try {
            if (vals.size() > 1) s.brightness = clamp(Integer.parseInt(vals.get(1)), 0, 100);
            if (vals.size() > 2) s.kelvin = Integer.parseInt(vals.get(2));
            if (vals.size() > 3) {
                int rgb = Integer.parseInt(vals.get(3));
                s.r = (rgb >> 16) & 0xFF; s.g = (rgb >> 8) & 0xFF; s.b = rgb & 0xFF;
            }
        } catch (NumberFormatException ignored) {}
        return s;
    }
    /** Parse SSDP discovery response headers -> {ip, model, id, name} or null. */
    public static String[] parseYeelightDiscovery(String resp) {
        if (resp == null || !resp.contains("yeelight://")) return null;
        Matcher m = Pattern.compile("yeelight://([0-9.]+):(\\d+)").matcher(resp);
        if (!m.find()) return null;
        return new String[]{m.group(1), header(resp, "model"), header(resp, "id"), header(resp, "name")};
    }
    static String header(String resp, String name) {
        Matcher m = Pattern.compile("(?im)^" + name + ":\\s*(.+)$").matcher(resp);
        return m.find() ? m.group(1).trim() : "";
    }

    // ---------- Philips Hue (Bridge local REST v1, link-button pairing) ----------
    public static String huePairBody() { return "{\"devicetype\":\"couchcommander#android\"}"; }
    /** Pairing response [{"success":{"username":"..."}}] or error type 101. */
    public static String parseHueUsername(String json) { return str(json, "username"); }
    public static boolean hueLinkButtonNeeded(String json) {
        return json != null && json.contains("\"type\":101");
    }
    public static String huePower(boolean on) { return "{\"on\":" + on + "}"; }
    public static String hueBrightness(int pct) {
        return "{\"on\":true,\"bri\":" + clamp(Math.round(pct * 254 / 100f), 1, 254) + "}";
    }
    public static String hueColor(int r, int g, int b, int pct) {
        int[] hsv = rgbToHsv(r, g, b);
        return "{\"on\":true,\"bri\":" + clamp(Math.round(pct * 254 / 100f), 1, 254)
                + ",\"hue\":" + Math.round(hsv[0] * 65535 / 360f)
                + ",\"sat\":" + Math.round(hsv[1] * 254 / 100f) + "}";
    }
    public static String hueKelvin(int kelvin, int pct) {
        int mired = clamp(Math.round(1000000f / clamp(kelvin, 2000, 6500)), 153, 500);
        return "{\"on\":true,\"bri\":" + clamp(Math.round(pct * 254 / 100f), 1, 254)
                + ",\"ct\":" + mired + "}";
    }
    /** One light object from GET /lights: {"state":{"on":true,"bri":..,"hue":..,"sat":..,"ct":..},"name":..} */
    public static State parseHueState(String json) {
        State s = new State();
        if (json == null || !json.contains("\"state\"")) return s;
        s.known = true;
        s.on = json.contains("\"on\":true");
        Integer bri = num(json, "bri");
        if (bri != null) s.brightness = clamp(Math.round(bri * 100 / 254f), 0, 100);
        Integer hue = num(json, "hue"), sat = num(json, "sat");
        if (hue != null && sat != null) {
            int[] rgb = hsvToRgb(Math.round(hue * 360 / 65535f), Math.round(sat * 100 / 254f), 100);
            s.r = rgb[0]; s.g = rgb[1]; s.b = rgb[2];
        }
        Integer ct = num(json, "ct");
        if (ct != null && ct > 0) s.kelvin = Math.round(1000000f / ct);
        return s;
    }

    // ---------- Nanoleaf (HTTP 16021, token from hold-power pairing) ----------
    public static final int NANOLEAF_PORT = 16021;
    public static String nanoleafPower(boolean on) { return "{\"on\":{\"value\":" + on + "}}"; }
    public static String nanoleafBrightness(int pct) {
        return "{\"brightness\":{\"value\":" + clamp(pct, 0, 100) + "}}";
    }
    public static String nanoleafColor(int r, int g, int b) {
        int[] hsv = rgbToHsv(r, g, b);
        return "{\"hue\":{\"value\":" + hsv[0] + "},\"sat\":{\"value\":" + hsv[1] + "}}";
    }
    public static String nanoleafKelvin(int kelvin) {
        return "{\"ct\":{\"value\":" + clamp(kelvin, 1200, 6500) + "}}";
    }
    public static String parseNanoleafToken(String json) { return str(json, "auth_token"); }
    /** GET /state: {"on":{"value":true},"brightness":{"value":80},...,"colorMode":"hs"} */
    public static State parseNanoleafState(String json) {
        State s = new State();
        if (json == null || !json.contains("\"on\"")) return s;
        s.known = true;
        s.on = Pattern.compile("\"on\"\\s*:\\s*\\{\\s*\"value\"\\s*:\\s*true").matcher(json).find();
        Integer br = nestedValue(json, "brightness");
        if (br != null) s.brightness = clamp(br, 0, 100);
        Integer hue = nestedValue(json, "hue"), sat = nestedValue(json, "sat");
        if (hue != null && sat != null) {
            int[] rgb = hsvToRgb(hue, sat, 100);
            s.r = rgb[0]; s.g = rgb[1]; s.b = rgb[2];
        }
        Integer ct = nestedValue(json, "ct");
        if (ct != null) s.kelvin = ct;
        return s;
    }
    static Integer nestedValue(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\\{[^}]*\"value\"\\s*:\\s*(-?\\d+)")
                .matcher(json == null ? "" : json);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    // ---------- LIFX (binary UDP 56700, 36-byte header) ----------
    public static final int LIFX_PORT = 56700;
    static final int LIFX_SOURCE = 0x434F5543; // "COUC"
    /** Build a LIFX packet. target = 6-byte serial or null for broadcast (tagged). */
    public static byte[] lifxPacket(int type, byte[] target, byte[] payload, boolean resRequired) {
        int size = 36 + (payload == null ? 0 : payload.length);
        byte[] p = new byte[size];
        put16(p, 0, size);
        int frame = 1024 | (1 << 12) | (target == null ? (1 << 13) : 0); // protocol|addressable|tagged
        put16(p, 2, frame);
        put32(p, 4, LIFX_SOURCE);
        if (target != null) System.arraycopy(target, 0, p, 8, Math.min(6, target.length));
        p[22] = (byte) (resRequired ? 1 : 0); // res_required (bit0 of flags byte)
        p[23] = 1; // sequence
        put16(p, 32, type);
        if (payload != null) System.arraycopy(payload, 0, p, 36, payload.length);
        return p;
    }
    public static byte[] lifxGetService() { return lifxPacket(2, null, null, false); }
    public static byte[] lifxGetColor(byte[] target) { return lifxPacket(101, target, null, true); }
    /** SetLightPower (117): level u16 + duration u32 ms. */
    public static byte[] lifxPower(byte[] target, boolean on) {
        byte[] payload = new byte[6];
        put16(payload, 0, on ? 65535 : 0);
        put32(payload, 2, 300);
        return lifxPacket(117, target, payload, false);
    }
    /** SetColor (102): reserved u8 + HSBK (4x u16) + duration u32. Kelvin 3500 in color mode. */
    public static byte[] lifxColor(byte[] target, int r, int g, int b, int pct) {
        int[] hsv = rgbToHsv(r, g, b);
        return lifxHsbk(target, hsv[0], hsv[1], pct, 3500);
    }
    public static byte[] lifxKelvin(byte[] target, int kelvin, int pct) {
        return lifxHsbk(target, 0, 0, pct, clamp(kelvin, 1500, 9000));
    }
    public static byte[] lifxBrightness(byte[] target, int pct, int r, int g, int b) {
        int[] hsv = rgbToHsv(Math.max(r, 0), Math.max(g, 0), Math.max(b, 0));
        return lifxHsbk(target, hsv[0], hsv[1], pct, 3500);
    }
    static byte[] lifxHsbk(byte[] target, int hueDeg, int satPct, int briPct, int kelvin) {
        byte[] payload = new byte[13];
        put16(payload, 1, Math.round(hueDeg * 65535 / 360f));
        put16(payload, 3, Math.round(clamp(satPct, 0, 100) * 65535 / 100f));
        put16(payload, 5, Math.round(clamp(briPct, 0, 100) * 65535 / 100f));
        put16(payload, 7, kelvin);
        put32(payload, 9, 300);
        return lifxPacket(102, target, payload, false);
    }
    public static int lifxType(byte[] p) { return p == null || p.length < 36 ? -1 : get16(p, 32); }
    /** Target serial bytes from a reply header (offset 8, 6 bytes). */
    public static byte[] lifxTarget(byte[] p) {
        if (p == null || p.length < 36) return null;
        byte[] t = new byte[6];
        System.arraycopy(p, 8, t, 0, 6);
        return t;
    }
    /** LightState (107): HSBK, reserved, power u16, label 32s. */
    public static State parseLifxState(byte[] p) {
        State s = new State();
        if (lifxType(p) != 107 || p.length < 36 + 52) return s;
        int hue = get16(p, 36), sat = get16(p, 38), bri = get16(p, 40), kelvin = get16(p, 42);
        int power = get16(p, 46);
        s.known = true; s.on = power > 0;
        s.brightness = clamp(Math.round(bri * 100 / 65535f), 0, 100);
        int[] rgb = hsvToRgb(Math.round(hue * 360 / 65535f), Math.round(sat * 100 / 65535f), 100);
        s.r = rgb[0]; s.g = rgb[1]; s.b = rgb[2];
        s.kelvin = kelvin;
        return s;
    }
    public static String lifxLabel(byte[] p) {
        if (lifxType(p) != 107 || p.length < 36 + 52) return "";
        int start = 36 + 20, end = start;
        while (end < p.length && end < start + 32 && p[end] != 0) end++;
        return new String(p, start, end - start, java.nio.charset.StandardCharsets.UTF_8).trim();
    }
    public static String bytesToHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        if (b != null) for (byte v : b) sb.append(String.format("%02x", v));
        return sb.toString();
    }
    public static byte[] hexToBytes(String hex) {
        if (hex == null || hex.length() % 2 != 0) return null;
        byte[] out = new byte[hex.length() / 2];
        try {
            for (int i = 0; i < out.length; i++)
                out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        } catch (NumberFormatException e) { return null; }
        return out;
    }
    static void put16(byte[] p, int off, int v) { p[off] = (byte) v; p[off + 1] = (byte) (v >> 8); }
    static void put32(byte[] p, int off, int v) {
        p[off] = (byte) v; p[off + 1] = (byte) (v >> 8);
        p[off + 2] = (byte) (v >> 16); p[off + 3] = (byte) (v >> 24);
    }
    static int get16(byte[] p, int off) { return (p[off] & 0xFF) | ((p[off + 1] & 0xFF) << 8); }

    // ---------- Razer Chroma (PC SDK REST; no direct phone/cloud API) ----------
    public static final int RAZER_PORT = 54235;
    public static String razerRegisterBody() {
        return "{\"title\":\"Couch Commander\",\"description\":\"Smart light control\","
                + "\"author\":{\"name\":\"Couch Commander\",\"contact\":\"\"},"
                + "\"device_supported\":[\"keyboard\",\"mouse\",\"headset\",\"mousepad\",\"keypad\",\"chromalink\"],"
                + "\"category\":\"application\"}";
    }
    /** Session URI from registration; host rewritten to the PC's LAN IP. */
    public static String parseRazerSessionUri(String json, String pcIp) {
        String uri = str(json, "uri");
        if (uri.isEmpty()) return "";
        return uri.replace("localhost", pcIp).replace("127.0.0.1", pcIp);
    }
    /** CHROMA_STATIC effect; color is BGR-packed integer per Chroma SDK. */
    public static String razerStatic(int r, int g, int b) {
        int bgr = (clamp(b, 0, 255) << 16) | (clamp(g, 0, 255) << 8) | clamp(r, 0, 255);
        return "{\"effect\":\"CHROMA_STATIC\",\"param\":{\"color\":" + bgr + "}}";
    }
    public static String razerNone() { return "{\"effect\":\"CHROMA_NONE\"}"; }
    public static final String[] RAZER_DEVICES =
            {"chromalink", "keyboard", "mouse", "headset", "mousepad", "keypad"};

    // ---------- segmented / multizone ----------
    /** Gradient presets across n segments -> packed 0xRRGGBB[]. */
    public static int[] segmentGradient(String name, int n) {
        int[][] stops;
        switch (name == null ? "" : name) {
            case "Sunset": stops = new int[][]{{255,94,58},{255,45,120},{120,40,200},{30,20,90}}; break;
            case "Ocean": stops = new int[][]{{0,220,200},{0,140,255},{30,60,220},{120,40,200}}; break;
            case "Fire": stops = new int[][]{{255,220,0},{255,120,0},{255,40,0},{160,0,0}}; break;
            default: stops = null; // Rainbow: hue sweep
        }
        int[] out = new int[Math.max(1, n)];
        for (int i = 0; i < out.length; i++) {
            float t = out.length == 1 ? 0 : (float) i / (out.length - 1);
            if (stops == null) {
                int[] rgb = hsvToRgb(Math.round(t * 300), 100, 100);
                out[i] = (rgb[0] << 16) | (rgb[1] << 8) | rgb[2];
            } else {
                float pos = t * (stops.length - 1);
                int a = Math.min(stops.length - 2, (int) pos);
                float f = pos - a;
                int r = Math.round(stops[a][0] + (stops[a + 1][0] - stops[a][0]) * f);
                int g = Math.round(stops[a][1] + (stops[a + 1][1] - stops[a][1]) * f);
                int b = Math.round(stops[a][2] + (stops[a + 1][2] - stops[a][2]) * f);
                out[i] = (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    // WiZ dual-head/dual-zone: setPilot "devices" is 1-based zone selector.
    public static String wizZoneColor(int zone, int r, int g, int b, int pct) {
        return "{\"id\":1,\"method\":\"setPilot\",\"params\":{\"devices\":" + clamp(zone, 1, 2)
                + ",\"state\":true,\"r\":" + clamp(r, 0, 255) + ",\"g\":" + clamp(g, 0, 255)
                + ",\"b\":" + clamp(b, 0, 255) + ",\"c\":0,\"w\":0,\"dimming\":"
                + clamp(pct, 10, 100) + "}}";
    }
    public static String wizZonePower(int zone, boolean on) {
        return "{\"id\":1,\"method\":\"setPilot\",\"params\":{\"devices\":" + clamp(zone, 1, 2)
                + ",\"state\":" + on + "}}";
    }

    // LIFX multizone: SetColorZones 501 / GetColorZones 502 / ExtendedGet 511.
    public static byte[] lifxSetColorZones(byte[] target, int start, int end,
                                           int packedRgb, int briPct, boolean apply) {
        int[] hsv = rgbToHsv((packedRgb >> 16) & 255, (packedRgb >> 8) & 255, packedRgb & 255);
        byte[] payload = new byte[15];
        payload[0] = (byte) clamp(start, 0, 255);
        payload[1] = (byte) clamp(end, 0, 255);
        put16(payload, 2, Math.round(hsv[0] * 65535 / 360f));
        put16(payload, 4, Math.round(hsv[1] * 65535 / 100f));
        put16(payload, 6, Math.round(clamp(briPct, 0, 100) * 65535 / 100f));
        put16(payload, 8, 3500);
        put32(payload, 10, 300);
        payload[14] = (byte) (apply ? 1 : 0); // NO_APPLY=0 buffer, APPLY=1
        return lifxPacket(501, target, payload, false);
    }
    public static byte[] lifxGetColorZones(byte[] target, int start, int end) {
        byte[] payload = new byte[2];
        payload[0] = (byte) clamp(start, 0, 255); payload[1] = (byte) clamp(end, 0, 255);
        return lifxPacket(502, target, payload, true);
    }
    public static byte[] lifxExtendedGetColorZones(byte[] target) {
        return lifxPacket(511, target, null, true);
    }
    /** Zone count from StateZone 503 / StateMultiZone 506 / ExtendedStateMultiZone 512. */
    public static int lifxZoneCount(byte[] p) {
        int t = lifxType(p);
        if ((t == 503 || t == 506) && p.length > 36) return p[36] & 0xFF;
        if (t == 512 && p.length >= 38) return get16(p, 36);
        return 0;
    }
    /** Zone colors (packed RGB) from 503/506/512 replies; index offset via lifxZoneIndex. */
    public static int lifxZoneIndex(byte[] p) {
        int t = lifxType(p);
        if ((t == 503 || t == 506) && p.length > 37) return p[37] & 0xFF;
        if (t == 512 && p.length >= 40) return get16(p, 38);
        return 0;
    }
    public static int[] lifxZoneColors(byte[] p) {
        int t = lifxType(p);
        int count, off;
        if (t == 503) { count = 1; off = 38; }
        else if (t == 506) { count = 8; off = 38; }
        else if (t == 512) { count = 82; off = 40; }
        else return new int[0];
        java.util.List<Integer> out = new ArrayList<>();
        for (int i = 0; i < count && off + i * 8 + 8 <= p.length; i++) {
            int hue = get16(p, off + i * 8), sat = get16(p, off + i * 8 + 2);
            int[] rgb = hsvToRgb(Math.round(hue * 360 / 65535f),
                    Math.round(sat * 100 / 65535f), 100);
            out.add((rgb[0] << 16) | (rgb[1] << 8) | rgb[2]);
        }
        int[] arr = new int[out.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
        return arr;
    }

    // Nanoleaf per-panel: layout panelIds + static effect animData.
    public static java.util.List<Integer> nanoleafPanelIds(String layoutJson) {
        java.util.List<Integer> out = new ArrayList<>();
        if (layoutJson == null) return out;
        Matcher m = Pattern.compile("\"panelId\"\\s*:\\s*(\\d+)").matcher(layoutJson);
        while (m.find()) {
            int id = Integer.parseInt(m.group(1));
            if (id != 0 && !out.contains(id)) out.add(id);
        }
        return out;
    }
    /** PUT /effects static: animData = "N panelId 1 R G B 0 20 ..." (20 = transition x100ms). */
    public static String nanoleafStaticPanels(java.util.List<Integer> panelIds, int[] packed) {
        StringBuilder anim = new StringBuilder();
        int n = Math.min(panelIds == null ? 0 : panelIds.size(), packed == null ? 0 : packed.length);
        anim.append(n);
        for (int i = 0; i < n; i++) {
            anim.append(' ').append(panelIds.get(i)).append(" 1 ")
                .append((packed[i] >> 16) & 255).append(' ')
                .append((packed[i] >> 8) & 255).append(' ')
                .append(packed[i] & 255).append(" 0 20");
        }
        return "{\"write\":{\"command\":\"display\",\"animType\":\"static\",\"animData\":\""
                + anim + "\",\"loop\":false}}";
    }

    // Philips Hue CLIP v2 gradient: points of CIE xy, segmented_palette mode.
    public static double[] rgbToXy(int r, int g, int b) {
        double[] lin = new double[3];
        int[] rgb = {r, g, b};
        for (int i = 0; i < 3; i++) {
            double v = clamp(rgb[i], 0, 255) / 255.0;
            lin[i] = v > 0.04045 ? Math.pow((v + 0.055) / 1.055, 2.4) : v / 12.92;
        }
        double x = lin[0] * 0.664511 + lin[1] * 0.154324 + lin[2] * 0.162028;
        double y = lin[0] * 0.283881 + lin[1] * 0.668433 + lin[2] * 0.047685;
        double z = lin[0] * 0.000088 + lin[1] * 0.072310 + lin[2] * 0.986039;
        double sum = x + y + z;
        if (sum == 0) return new double[]{0.3127, 0.3290};
        return new double[]{x / sum, y / sum};
    }
    public static String hueGradientBody(int[] packed, int briPct) {
        StringBuilder sb = new StringBuilder("{\"on\":{\"on\":true},\"dimming\":{\"brightness\":");
        sb.append(clamp(briPct, 1, 100)).append("},\"gradient\":{\"points\":[");
        for (int i = 0; i < (packed == null ? 0 : packed.length); i++) {
            if (i > 0) sb.append(',');
            double[] xy = rgbToXy((packed[i] >> 16) & 255, (packed[i] >> 8) & 255, packed[i] & 255);
            sb.append(String.format(java.util.Locale.US,
                    "{\"color\":{\"xy\":{\"x\":%.4f,\"y\":%.4f}}}", xy[0], xy[1]));
        }
        return sb.append("],\"mode\":\"segmented_palette\"}}").toString();
    }

    // Razer ChromaLink CHROMA_CUSTOM: 5 zones, BGR-packed array.
    public static String razerCustom(int[] packed) {
        StringBuilder sb = new StringBuilder("{\"effect\":\"CHROMA_CUSTOM\",\"param\":[");
        for (int i = 0; i < 5; i++) {
            if (i > 0) sb.append(',');
            int c = packed != null && i < packed.length ? packed[i] : 0;
            int bgr = ((c & 255) << 16) | (c & 0xFF00) | ((c >> 16) & 255);
            sb.append(bgr);
        }
        return sb.append("]}").toString();
    }
}
