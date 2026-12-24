package com.tookus.irremote;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Govee smart-light protocol: pure-Java (no Android deps) so it unit-tests
 * on the JVM. Two transports:
 *
 * LAN (local, no account/key): UDP JSON. Discovery scan multicast
 * 239.255.255.250:4001, devices reply to sender:4002, control unicast
 * deviceIP:4003. Requires "LAN Control" enabled per device in Govee Home.
 * Envelope: {"msg":{"cmd":"turn","data":{"value":1}}}
 *
 * Cloud (developer API): HTTPS https://openapi.api.govee.com, header
 * Govee-API-Key (applied for in Govee Home app). Capability model:
 * {"requestId":"..","payload":{"sku":"H6159","device":"AA:BB:..",
 *  "capability":{"type":"devices.capabilities.on_off",
 *                "instance":"powerSwitch","value":1}}}
 */
public final class GoveeProtocol {
    private GoveeProtocol() {}

    public static final String LAN_MULTICAST = "239.255.255.250";
    public static final int LAN_SCAN_PORT = 4001;    // client -> device (multicast)
    public static final int LAN_REPLY_PORT = 4002;   // device -> client
    public static final int LAN_CONTROL_PORT = 4003; // client -> device IP
    public static final String CLOUD_BASE = "https://openapi.api.govee.com";

    // ---------- LAN command builders ----------
    public static String lanScan() {
        return "{\"msg\":{\"cmd\":\"scan\",\"data\":{\"account_topic\":\"reserve\"}}}";
    }
    public static String lanTurn(boolean on) {
        return "{\"msg\":{\"cmd\":\"turn\",\"data\":{\"value\":" + (on ? 1 : 0) + "}}}";
    }
    public static String lanBrightness(int pct) {
        return "{\"msg\":{\"cmd\":\"brightness\",\"data\":{\"value\":" + clamp(pct, 1, 100) + "}}}";
    }
    /** Solid color; colorTemInKelvin must be 0 or the device ignores RGB. */
    public static String lanColor(int r, int g, int b) {
        return "{\"msg\":{\"cmd\":\"colorwc\",\"data\":{\"color\":{\"r\":" + clamp(r, 0, 255)
                + ",\"g\":" + clamp(g, 0, 255) + ",\"b\":" + clamp(b, 0, 255)
                + "},\"colorTemInKelvin\":0}}}";
    }
    /** Color temperature; non-zero Kelvin wins over the RGB fields. */
    public static String lanKelvin(int kelvin) {
        return "{\"msg\":{\"cmd\":\"colorwc\",\"data\":{\"color\":{\"r\":0,\"g\":0,\"b\":0}"
                + ",\"colorTemInKelvin\":" + clamp(kelvin, 2000, 9000) + "}}}";
    }
    public static String lanStatus() {
        return "{\"msg\":{\"cmd\":\"devStatus\",\"data\":{}}}";
    }

    // ---------- LAN response parsing ----------
    public static final class LanDevice {
        public String ip = "", sku = "", deviceId = "";
    }
    public static final class LightState {
        public boolean known = false, on = false;
        public int brightness = -1, r = -1, g = -1, b = -1, kelvin = 0;
    }

    /** Parse a scan reply; senderIp fills ip when the payload omits it. */
    public static LanDevice parseScan(String json, String senderIp) {
        if (json == null || !json.contains("\"scan\"")) return null;
        LanDevice d = new LanDevice();
        d.ip = str(json, "ip");
        if (d.ip.isEmpty() && senderIp != null) d.ip = senderIp;
        d.sku = str(json, "sku");
        d.deviceId = str(json, "device");
        return (d.ip.isEmpty() && d.sku.isEmpty()) ? null : d;
    }

    /** Parse a devStatus reply: data{onOff,brightness,color{r,g,b},colorTemInKelvin}. */
    public static LightState parseStatus(String json) {
        LightState s = new LightState();
        if (json == null || !json.contains("devStatus")) return s;
        Integer onOff = num(json, "onOff");
        if (onOff == null) return s;
        s.known = true;
        s.on = onOff != 0;
        Integer br = num(json, "brightness");
        if (br != null) s.brightness = clamp(br, 0, 100);
        Integer r = num(json, "r"), g = num(json, "g"), b = num(json, "b");
        if (r != null && g != null && b != null) { s.r = r; s.g = g; s.b = b; }
        Integer k = num(json, "colorTemInKelvin");
        if (k != null) s.kelvin = k;
        return s;
    }

    // ---------- Cloud payload builders ----------
    public static String cloudControl(String sku, String device, String type,
                                      String instance, long value, String requestId) {
        return "{\"requestId\":\"" + esc(requestId) + "\",\"payload\":{\"sku\":\"" + esc(sku)
                + "\",\"device\":\"" + esc(device) + "\",\"capability\":{\"type\":\"" + esc(type)
                + "\",\"instance\":\"" + esc(instance) + "\",\"value\":" + value + "}}}";
    }
    public static String cloudPower(String sku, String device, boolean on, String req) {
        return cloudControl(sku, device, "devices.capabilities.on_off", "powerSwitch", on ? 1 : 0, req);
    }
    public static String cloudBrightness(String sku, String device, int pct, String req) {
        return cloudControl(sku, device, "devices.capabilities.range", "brightness",
                clamp(pct, 1, 100), req);
    }
    /** colorRgb value is one packed integer 0xRRGGBB. */
    public static String cloudColor(String sku, String device, int r, int g, int b, String req) {
        long packed = ((long) clamp(r, 0, 255) << 16) | ((long) clamp(g, 0, 255) << 8) | clamp(b, 0, 255);
        return cloudControl(sku, device, "devices.capabilities.color_setting", "colorRgb", packed, req);
    }
    public static String cloudKelvin(String sku, String device, int kelvin, String req) {
        return cloudControl(sku, device, "devices.capabilities.color_setting",
                "colorTemperatureK", clamp(kelvin, 2000, 9000), req);
    }
    public static String cloudStateRequest(String sku, String device, String req) {
        return "{\"requestId\":\"" + esc(req) + "\",\"payload\":{\"sku\":\"" + esc(sku)
                + "\",\"device\":\"" + esc(device) + "\"}}";
    }

    // ---------- Cloud response parsing ----------
    public static final class CloudDevice {
        public String sku = "", deviceId = "", name = "", type = "";
        public boolean power = false, brightness = false, color = false, kelvin = false;
        public boolean segmented = false, gradient = false;
        public int segmentCount = 0; // from segmentedColorRgb segment range/options
    }

    /** Parse GET /router/api/v1/user/devices -> data[] entries. Deliberately
     *  tolerant: splits top-level device objects by "sku" occurrences. */
    public static List<CloudDevice> parseCloudDevices(String json) {
        List<CloudDevice> out = new ArrayList<>();
        if (json == null) return out;
        Matcher m = Pattern.compile("\"sku\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        List<Integer> starts = new ArrayList<>();
        List<String> skus = new ArrayList<>();
        while (m.find()) { starts.add(m.start()); skus.add(m.group(1)); }
        for (int i = 0; i < starts.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) : json.length();
            String chunk = json.substring(starts.get(i), end);
            CloudDevice d = new CloudDevice();
            d.sku = skus.get(i);
            d.deviceId = str(chunk, "device");
            d.name = str(chunk, "deviceName");
            d.type = str(chunk, "type");
            d.power = chunk.contains("\"powerSwitch\"");
            d.brightness = chunk.contains("\"brightness\"");
            d.color = chunk.contains("\"colorRgb\"");
            d.kelvin = chunk.contains("\"colorTemperatureK\"");
            d.gradient = chunk.contains("\"gradientToggle\"");
            d.segmented = chunk.contains("\"segmentedColorRgb\"");
            if (d.segmented) d.segmentCount = parseSegmentCount(chunk);
            if (!d.deviceId.isEmpty()) out.add(d);
        }
        return out;
    }

    /** Parse POST /router/api/v1/device/state capabilities[] state values. */
    public static LightState parseCloudState(String json) {
        LightState s = new LightState();
        if (json == null) return s;
        Integer power = instanceValue(json, "powerSwitch");
        if (power != null) { s.known = true; s.on = power != 0; }
        Integer br = instanceValue(json, "brightness");
        if (br != null) s.brightness = clamp(br, 0, 100);
        Integer rgb = instanceValue(json, "colorRgb");
        if (rgb != null && rgb > 0) {
            s.r = (rgb >> 16) & 0xFF; s.g = (rgb >> 8) & 0xFF; s.b = rgb & 0xFF;
        }
        Integer k = instanceValue(json, "colorTemperatureK");
        if (k != null) s.kelvin = k;
        return s;
    }

    /** Value of "state":{"value":N} following the given instance name. */
    static Integer instanceValue(String json, String instance) {
        int i = json.indexOf("\"" + instance + "\"");
        if (i < 0) return null;
        Matcher m = Pattern.compile("\"value\"\\s*:\\s*(-?\\d+)").matcher(json.substring(i));
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    // ---------- helpers ----------
    public static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
    static String str(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : "";
    }
    static Integer num(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?\\d+)").matcher(json);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }
    public static boolean isIpv4(String s) {
        if (s == null) return false;
        String[] p = s.trim().split("\\.");
        if (p.length != 4) return false;
        for (String part : p) {
            if (part.isEmpty() || part.length() > 3) return false;
            for (char c : part.toCharArray()) if (!Character.isDigit(c)) return false;
            if (Integer.parseInt(part) > 255) return false;
        }
        return true;
    }

    // ---------- segmented / RGBIC ----------
    /** Known LAN segment counts (razer-streaming logical sections).
     *  H619A 5m RGBIC Pro: 20 physical segments (6 LEDs each; OpenRGB/GLanSync
     *  razer frame = 20). H619D: 15 mirrored segments. 0 = unknown. */
    public static int knownLanSegments(String sku) {
        if (sku == null) return 0;
        switch (sku.trim().toUpperCase(java.util.Locale.US)) {
            case "H619A": return 20;
            case "H619D": return 15;
            case "H70B1": return 20;
            default: return 0;
        }
    }
    static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    public static String base64(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = i + 1 < data.length ? data[i + 1] & 0xFF : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 0xFF : 0;
            sb.append(B64.charAt(b0 >> 2));
            sb.append(B64.charAt(((b0 & 3) << 4) | (b1 >> 4)));
            sb.append(i + 1 < data.length ? B64.charAt(((b1 & 15) << 2) | (b2 >> 6)) : '=');
            sb.append(i + 2 < data.length ? B64.charAt(b2 & 63) : '=');
        }
        return sb.toString();
    }
    static String lanPt(String cmd, String field, String b64) {
        return "{\"msg\":{\"cmd\":\"" + cmd + "\",\"data\":{\"" + field + "\":\"" + b64 + "\"}}}";
    }
    /** Razer/DreamView LAN streaming enable (cmd razer, data.pt). Must precede frames. */
    public static String lanRazerEnable() {
        return lanPt("razer", "pt", base64(new byte[]{(byte)0xBB,0,1,(byte)0xB1,1,0x0A}));
    }
    public static String lanRazerDisable() {
        return lanPt("razer", "pt", base64(new byte[]{(byte)0xBB,0,1,(byte)0xB1,0,0x0B}));
    }
    /** One razer frame: BB len16be(=2+3N) B0 01 N RGB*N XOR. packed = 0xRRGGBB each. */
    public static String lanRazerFrame(int[] packed) {
        int n = Math.min(packed == null ? 0 : packed.length, 255);
        byte[] pkt = new byte[7 + 3 * n];
        int len = 2 + 3 * n;
        pkt[0] = (byte) 0xBB; pkt[1] = (byte) (len >> 8); pkt[2] = (byte) len;
        pkt[3] = (byte) 0xB0; pkt[4] = 1; pkt[5] = (byte) n;
        for (int i = 0; i < n; i++) {
            pkt[6 + 3 * i] = (byte) (packed[i] >> 16);
            pkt[7 + 3 * i] = (byte) (packed[i] >> 8);
            pkt[8 + 3 * i] = (byte) packed[i];
        }
        int xor = 0; for (int i = 0; i < pkt.length - 1; i++) xor ^= pkt[i] & 0xFF;
        pkt[pkt.length - 1] = (byte) xor;
        return lanPt("razer", "pt", base64(pkt));
    }
    /** ptReal BLE-over-LAN segment packet for one segment (20 bytes):
     *  33 05 15 01 R G B 00*5 bitmask(7B LE, bit=segment) XOR. */
    public static String lanPtRealSegmentPacket(int segment, int packed) {
        byte[] pkt = new byte[20];
        pkt[0] = 0x33; pkt[1] = 0x05; pkt[2] = 0x15; pkt[3] = 0x01;
        pkt[4] = (byte) (packed >> 16); pkt[5] = (byte) (packed >> 8); pkt[6] = (byte) packed;
        int seg = clamp(segment, 0, 55);
        pkt[12 + seg / 8] = (byte) (1 << (seg % 8));
        int xor = 0; for (int i = 0; i < 19; i++) xor ^= pkt[i] & 0xFF;
        pkt[19] = (byte) xor;
        return base64(pkt);
    }
    /** Batch ptReal segment colors in one UDP message. */
    public static String lanPtRealSegments(int[] packed) {
        StringBuilder sb = new StringBuilder("{\"msg\":{\"cmd\":\"ptReal\",\"data\":{\"command\":[");
        for (int i = 0; i < (packed == null ? 0 : packed.length); i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(lanPtRealSegmentPacket(i, packed[i])).append('"');
        }
        return sb.append("]}}}").toString();
    }
    /** Cloud segmented color: one rgb applied to segment[] (group same colors). */
    public static String cloudSegment(String sku, String device, int[] segments,
                                      int packedRgb, String req) {
        StringBuilder seg = new StringBuilder();
        for (int i = 0; i < (segments == null ? 0 : segments.length); i++) {
            if (i > 0) seg.append(',');
            seg.append(Math.max(0, segments[i]));
        }
        return "{\"requestId\":\"" + esc(req) + "\",\"payload\":{\"sku\":\"" + esc(sku)
                + "\",\"device\":\"" + esc(device) + "\",\"capability\":{"
                + "\"type\":\"devices.capabilities.segment_color_setting\","
                + "\"instance\":\"segmentedColorRgb\",\"value\":{\"segment\":[" + seg
                + "],\"rgb\":" + (packedRgb & 0xFFFFFF) + "}}}}";
    }
    public static String cloudGradientToggle(String sku, String device, boolean on, String req) {
        return cloudControl(sku, device, "devices.capabilities.toggle", "gradientToggle",
                on ? 1 : 0, req);
    }
    /** Segment count from a segmentedColorRgb capability chunk:
     *  elementRange {min,max} -> max-min+1, else max options value +1. */
    public static int parseSegmentCount(String chunk) {
        if (chunk == null) return 0;
        int i = chunk.indexOf("segmentedColorRgb");
        String tail = i >= 0 ? chunk.substring(i) : chunk;
        Matcher er = Pattern.compile("\"elementRange\"\\s*:\\s*\\{[^}]*\"min\"\\s*:\\s*(\\d+)[^}]*\"max\"\\s*:\\s*(\\d+)")
                .matcher(tail);
        if (er.find()) return Math.max(0, Integer.parseInt(er.group(2)) - Integer.parseInt(er.group(1)) + 1);
        // options list belonging to the segment field (before the rgb field)
        int rgbField = tail.indexOf("\"rgb\"");
        String segPart = rgbField > 0 ? tail.substring(0, rgbField) : tail;
        Matcher vm = Pattern.compile("\"value\"\\s*:\\s*(\\d+)").matcher(segPart);
        int max = -1;
        while (vm.find()) max = Math.max(max, Integer.parseInt(vm.group(1)));
        return max + 1;
    }

    // ---------- cloud scenes (dynamic lightScene + DIY diyScene) ----------
    // POST /router/api/v1/device/scenes     -> dynamic_scene/lightScene options
    // POST /router/api/v1/device/diy-scenes -> dynamic_scene/diyScene options
    // (user-created DIY in Govee Home; Share Space itself has no public API,
    //  and favorited shared scenes may not appear here at all.)
    // Apply via /device/control dynamic_scene, value {id,paramId} for
    // lightScene or a plain numeric id for diyScene.
    public static final class CloudScene {
        public String name = "", instance = ""; // lightScene | diyScene
        public String valueJson = "";           // {"id":..,"paramId":..} or 123
    }
    public static String cloudScenesRequest(String sku, String device, String req) {
        return cloudStateRequest(sku, device, req); // same {requestId,payload{sku,device}}
    }
    public static String cloudSceneControl(String sku, String device, CloudScene scene, String req) {
        return "{\"requestId\":\"" + esc(req) + "\",\"payload\":{\"sku\":\"" + esc(sku)
                + "\",\"device\":\"" + esc(device) + "\",\"capability\":{"
                + "\"type\":\"devices.capabilities.dynamic_scene\",\"instance\":\""
                + esc(scene.instance) + "\",\"value\":" + scene.valueJson + "}}}";
    }
    /** Parse scenes/diy-scenes response options. Tolerant of shapes:
     *  parameters.options[{name,value:{id,paramId}|int}], sceneName/sceneId. */
    public static List<CloudScene> parseCloudScenes(String json, boolean diy) {
        List<CloudScene> out = new ArrayList<>();
        if (json == null) return out;
        String instance = diy ? "diyScene" : "lightScene";
        // option objects: "name":"X", ... "value": {...}|123  (within ~200 chars)
        Matcher m = Pattern.compile(
                "\"(?:name|sceneName)\"\\s*:\\s*\"([^\"]*)\"[^\\[\\]]{0,220}?\"(?:value|sceneId)\"\\s*:\\s*(\\{[^}]*\\}|-?\\d+)")
                .matcher(json);
        java.util.Set<String> seen = new java.util.HashSet<>();
        while (m.find()) {
            String name = m.group(1).trim(), val = m.group(2).trim();
            if (name.isEmpty() || name.equals(instance)) continue;
            if (val.startsWith("{") && !val.contains("\"id\"")) continue;
            String key = name + "|" + val;
            if (!seen.add(key)) continue;
            CloudScene sc = new CloudScene();
            sc.name = name; sc.instance = instance; sc.valueJson = val;
            out.add(sc);
        }
        return out;
    }
}
