package com.tookus.irremote;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Every smart-bulb app/brand we can honestly reach (v7.33).
 *
 * Justin: "I don't want it to be just EcoSmart, I want it to be any
 * of the smart bulb apps that there is... literally every single
 * one of them if you can, or somehow be able to look at the lights
 * integrated within Google Home."
 *
 * Reality check, brand by brand -- there are only a few engines:
 *  1. Real local protocols we speak directly: Govee, Philips Hue
 *     (Bridge), WiZ, LIFX, Yeelight, Nanoleaf, Razer (via PC),
 *     TP-Link Kasa, Shelly, WLED, MagicHome, Elgato, Tasmota.
 *  2. White-label engines: dozens of bulb apps are Tuya/Smart Life
 *     underneath (Merkury, Geeni, Feit, Globe Suite, Treatlife,
 *     Gosund, Teckin, Jinvoo, AvatarControls, Nexxt, Brilliant,
 *     Atomi, Lumary, Moes, Energizer Smart, Tzumi, Sylvania WiFi)
 *     -- found by Tuya beacons, local control with the local key.
 *     Hubspace/Afero underneath: EcoSmart, Hampton Bay, Commercial
 *     Electric, Defiant -- cloud sign-in (v7.32), no local path.
 *  3. Zigbee bulbs with no Wi-Fi radio at all (IKEA Tradfri, Innr,
 *     Sengled Zigbee, Osram/Sylvania Smart+, Gledopto, tint,
 *     Paulmann, Ledvance): reachable through a Hue Bridge they are
 *     paired to -- the Hue engine then controls them like Hue bulbs.
 *  4. Cloud-only / hub-only apps with no local protocol and no
 *     public third-party API (Sengled WiFi, Wyze, Cync/GE, Tapo
 *     KLAP, SwitchBot, Meross, Sonoff/eWeLink stock, IKEA Dirigera,
 *     Aqara, Lutron, Hive, SmartThings, Eve/Nanoleaf Thread):
 *     visible via Google Home/Matter/HomeKit discovery where they
 *     announce, controlled in Google Home -- never faked here.
 *     Several become local if reflashed (Tasmota/WLED) or paired
 *     to a Hue Bridge / Matter fabric, and the picker says so.
 *
 * This class is the catalog + the new local payload builders
 * (Kasa/Shelly/WLED/MagicHome/Elgato/Tasmota), pure and unit
 * tested in tools/TestBulbs.java. Vita parity: see
 * docs/vita-bulb-parity.md in the repo -- the local engines port
 * (UDP/TCP/HTTP on the Vita net stack); cloud sign-ins and
 * Google Home account access do not.
 */
public final class BulbProtocol {
    private BulbProtocol() {}

    // {brand shown in picker, engine that drives it, route note}
    public static final String[][] CATALOG = {
        // --- direct local engines ---
        {"Govee", "Govee", "Wi-Fi LAN (LAN Control) or cloud API key"},
        {"Philips Hue", "Philips Hue", "Hue Bridge, link-button pairing"},
        {"WiZ", "WiZ", "Local Wi-Fi, no account"},
        {"LIFX", "LIFX", "Local Wi-Fi, no account"},
        {"Yeelight / Xiaomi", "Yeelight", "Local Wi-Fi (LAN Control on)"},
        {"Nanoleaf", "Nanoleaf", "Wi-Fi panels/bulbs, hold-power pairing"},
        {"TP-Link Kasa", "Kasa", "Local Wi-Fi, no account (KL/LB bulbs)"},
        {"Shelly", "Shelly", "Local Wi-Fi HTTP, no account"},
        {"WLED", "WLED", "Local Wi-Fi HTTP (ESP strips/bulbs)"},
        {"MagicHome / MagicLight", "MagicHome", "Local Wi-Fi (LEDnet/Zengge)"},
        {"Elgato", "Elgato", "Local Wi-Fi HTTP (Key Light / strip)"},
        {"Tasmota", "Tasmota", "Local HTTP (reflashed bulbs/plugs)"},
        {"Razer Chroma", "Razer Chroma", "Via PC running Razer Synapse"},
        // --- Tuya / Smart Life white-label apps ---
        {"Tuya / Smart Life", "Tuya", "Found locally, local key once"},
        {"Merkury Innovations", "Tuya", "Smart Life underneath — Tuya route"},
        {"Geeni", "Tuya", "Smart Life underneath — Tuya route"},
        {"Feit Electric", "Tuya", "Smart Life underneath — Tuya route"},
        {"Globe Suite", "Tuya", "Smart Life underneath — Tuya route"},
        {"Treatlife", "Tuya", "Smart Life underneath — Tuya route"},
        {"Gosund", "Tuya", "Smart Life underneath — Tuya route"},
        {"Teckin", "Tuya", "Smart Life underneath — Tuya route"},
        {"Jinvoo", "Tuya", "Smart Life underneath — Tuya route"},
        {"AvatarControls", "Tuya", "Smart Life underneath — Tuya route"},
        {"Nexxt Solutions", "Tuya", "Smart Life underneath — Tuya route"},
        {"Brilliant Smart", "Tuya", "Smart Life underneath — Tuya route"},
        {"Atomi Smart", "Tuya", "Smart Life underneath — Tuya route"},
        {"Lumary", "Tuya", "Smart Life underneath — Tuya route"},
        {"Moes / Benexmart", "Tuya", "Smart Life underneath — Tuya route"},
        {"Energizer Smart", "Tuya", "Smart Life underneath — Tuya route"},
        {"Tzumi", "Tuya", "Smart Life underneath — Tuya route"},
        {"Sylvania Smart WiFi", "Tuya", "Smart Life underneath — Tuya route"},
        {"Cree Lighting Connected", "Tuya", "Wi-Fi models: Tuya route; Zigbee: Hue Bridge"},
        // --- Hubspace / Afero white-label apps ---
        {"EcoSmart / Hubspace", "Hubspace", "Hubspace cloud sign-in (no local path)"},
        {"Hampton Bay (Hubspace)", "Hubspace", "Hubspace cloud sign-in"},
        {"Commercial Electric (Hubspace)", "Hubspace", "Hubspace cloud sign-in"},
        {"Defiant (Hubspace)", "Hubspace", "Hubspace cloud sign-in"},
        // --- Zigbee bulbs via a Hue Bridge ---
        {"IKEA Tradfri (Zigbee)", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        {"Innr", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        {"Sengled (Zigbee)", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        {"Osram / Sylvania Smart+", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        {"Ledvance Smart+", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        {"Gledopto", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        {"Muller Licht tint", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        {"Paulmann", "Philips Hue", "Pair bulb to Hue Bridge, control here"},
        // --- cloud / hub only: Google Home route, honest ---
        {"Sengled WiFi", "GoogleHome", "Cloud-only app — Google Home controls it"},
        {"Wyze Bulb", "GoogleHome", "Cloud-only app — Google Home controls it"},
        {"Cync / GE C by GE", "GoogleHome", "Cloud/Bluetooth — Google Home controls it"},
        {"TP-Link Tapo", "GoogleHome", "KLAP cloud-paired — Google Home controls it"},
        {"SwitchBot", "GoogleHome", "Cloud API token — Google Home controls it"},
        {"Meross", "GoogleHome", "Cloud-paired — Google Home controls it"},
        {"Sonoff / eWeLink", "GoogleHome", "Stock: cloud. DIY/Tasmota flash: local here"},
        {"IKEA Dirigera", "GoogleHome", "Matter hub — seen in Google Home tab"},
        {"Aqara", "GoogleHome", "Hub/Zigbee — Google Home controls it"},
        {"Lutron Caseta", "GoogleHome", "Bridge-only — Google Home controls it"},
        {"Hive", "GoogleHome", "Cloud/hub — Google Home controls it"},
        {"SmartThings", "GoogleHome", "Hub/cloud — Google Home controls it"},
        {"Eve / Thread bulbs", "GoogleHome", "Thread/Matter — seen in Google Home tab"},
        {"Nanoleaf Essentials (Thread)", "GoogleHome", "Thread/Matter — seen in Google Home tab"},
        {"Philips Hue Bluetooth", "GoogleHome", "Bluetooth-only — pair to a Bridge for here"},
        {"Broadlink", "GoogleHome", "Cloud-paired — Google Home controls it"},
    };

    public static String engineOf(String brand) {
        if (brand == null) return "";
        for (String[] row : CATALOG)
            if (row[0].equals(brand)) return row[1];
        return brand; // saved lights already store the engine name
    }
    public static boolean isLocalEngine(String engine) {
        return !(engine == null || engine.isEmpty()
                || engine.equals("GoogleHome"));
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
    /** RGB -> {hue 0-360, saturation 0-100, value 0-100}. */
    public static int[] rgbToHsv(int r, int g, int b) {
        r = clamp(r, 0, 255); g = clamp(g, 0, 255); b = clamp(b, 0, 255);
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        int d = max - min;
        int hue = 0;
        if (d != 0) {
            double h;
            if (max == r) h = 60.0 * (((g - b) / (double) d) % 6);
            else if (max == g) h = 60.0 * ((b - r) / (double) d + 2);
            else h = 60.0 * ((r - g) / (double) d + 4);
            if (h < 0) h += 360;
            hue = (int) Math.round(h) % 360;
        }
        int sat = max == 0 ? 0 : (int) Math.round(d * 100.0 / max);
        int val = (int) Math.round(max * 100.0 / 255);
        return new int[]{hue, sat, val};
    }

    // ---------- TP-Link Kasa (UDP 9999, XOR autokey) ----------
    public static final int KASA_PORT = 9999;
    public static byte[] kasaEncrypt(String json) {
        byte[] in = json.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[in.length];
        int key = 0xAB;
        for (int i = 0; i < in.length; i++) {
            out[i] = (byte) (in[i] ^ key);
            key = out[i] & 0xFF;
        }
        return out;
    }
    public static String kasaDecrypt(byte[] data, int len) {
        if (data == null) return "";
        byte[] out = new byte[Math.min(len, data.length)];
        int key = 0xAB;
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) ((data[i] & 0xFF) ^ key);
            key = data[i] & 0xFF;
        }
        return new String(out, StandardCharsets.UTF_8);
    }
    public static String kasaSysinfo() {
        return "{\"system\":{\"get_sysinfo\":null}}";
    }
    public static String kasaCommand(String action, int v1, int v2,
                                     int v3, int bri) {
        String inner;
        if (action.equals("power"))
            inner = "\"on_off\":" + (v1 == 1 ? 1 : 0);
        else if (action.equals("brightness"))
            inner = "\"on_off\":1,\"brightness\":"
                    + clamp(v1, 1, 100);
        else if (action.equals("color")) {
            int[] hsv = rgbToHsv(v1, v2, v3);
            inner = "\"on_off\":1,\"brightness\":"
                    + clamp(Math.max(bri, hsv[2]), 1, 100)
                    + ",\"hue\":" + hsv[0]
                    + ",\"saturation\":" + hsv[1]
                    + ",\"color_temp\":0";
        } else // kelvin
            inner = "\"on_off\":1,\"brightness\":"
                    + clamp(bri, 1, 100) + ",\"color_temp\":"
                    + clamp(v1, 2500, 9000);
        return "{\"smartlife.iot.smartbulb.lightingservice\":"
                + "{\"transition_light_state\":{" + inner
                + ",\"transition_period\":0}}}";
    }
    /** {alias, model, deviceId} from a sysinfo reply, or null. */
    public static String[] parseKasaSysinfo(String json) {
        if (json == null || !json.contains("get_sysinfo")) return null;
        String alias = SmartLightProtocol.str(json, "alias");
        String model = SmartLightProtocol.str(json, "model");
        String id = SmartLightProtocol.str(json, "deviceId");
        if (alias.isEmpty() && model.isEmpty()) return null;
        return new String[]{alias.isEmpty() ? "Kasa light" : alias,
                model, id};
    }
    public static SmartLightProtocol.State parseKasaState(String json) {
        SmartLightProtocol.State s = new SmartLightProtocol.State();
        if (json == null || !json.contains("light_state")) return s;
        s.known = true;
        s.on = json.contains("\"on_off\":1")
                || json.contains("\"on_off\": 1");
        Integer briBox = SmartLightProtocol.num(json, "brightness"); int bri = briBox==null?-1:briBox;
        if (bri >= 0) s.brightness = bri;
        Integer ctBox = SmartLightProtocol.num(json, "color_temp"); int ct = ctBox==null?0:ctBox;
        if (ct > 0) s.kelvin = ct;
        return s;
    }

    // ---------- Shelly (Gen1 REST + Gen2 RPC, HTTP) ----------
    public static String shellyGen1Path(String action, int v1,
                                        int v2, int v3, int bri) {
        StringBuilder p = new StringBuilder("/light/0?");
        if (action.equals("power"))
            p.append("turn=").append(v1 == 1 ? "on" : "off");
        else if (action.equals("brightness"))
            p.append("turn=on&brightness=").append(clamp(v1, 1, 100));
        else if (action.equals("color"))
            p.append("turn=on&mode=color&red=").append(clamp(v1, 0, 255))
             .append("&green=").append(clamp(v2, 0, 255))
             .append("&blue=").append(clamp(v3, 0, 255))
             .append("&gain=").append(clamp(bri, 1, 100));
        else
            p.append("turn=on&mode=white&brightness=")
             .append(clamp(bri, 1, 100)).append("&temp=")
             .append(clamp(v1, 3000, 6500));
        return p.toString();
    }
    public static String shellyGen2Path(String action, int v1,
                                        int v2, int v3, int bri) {
        StringBuilder p = new StringBuilder("/rpc/Light.Set?id=0");
        if (action.equals("power"))
            p.append("&on=").append(v1 == 1);
        else if (action.equals("brightness"))
            p.append("&on=true&brightness=").append(clamp(v1, 1, 100));
        else if (action.equals("color"))
            p.append("&on=true&brightness=").append(clamp(bri, 1, 100))
             .append("&rgb=[").append(clamp(v1, 0, 255)).append(',')
             .append(clamp(v2, 0, 255)).append(',')
             .append(clamp(v3, 0, 255)).append(']');
        else
            p.append("&on=true&brightness=").append(clamp(bri, 1, 100))
             .append("&ct=").append(clamp(v1, 2700, 6500));
        return p.toString();
    }
    public static SmartLightProtocol.State parseShellyState(String json) {
        SmartLightProtocol.State s = new SmartLightProtocol.State();
        if (json == null || json.isEmpty()) return s;
        // Gen1: {"ison":true,"brightness":50,...}
        // Gen2: {"id":0,"on":true,"brightness":50,...}
        if (json.contains("\"ison\"") || json.contains("\"on\"")) {
            s.known = true;
            s.on = json.contains("\"ison\":true")
                    || json.contains("\"ison\": true")
                    || json.contains("\"on\":true")
                    || json.contains("\"on\": true");
            Integer briBox = SmartLightProtocol.num(json, "brightness"); int bri = briBox==null?-1:briBox;
            if (bri >= 0) s.brightness = bri;
        }
        return s;
    }

    // ---------- WLED (HTTP JSON) ----------
    public static String wledBody(String action, int v1, int v2,
                                  int v3, int bri) {
        if (action.equals("power"))
            return "{\"on\":" + (v1 == 1) + "}";
        if (action.equals("brightness"))
            return "{\"on\":true,\"bri\":"
                    + clamp(v1 * 255 / 100, 1, 255) + "}";
        int r = v1, g = v2, b = v3;
        if (action.equals("kelvin")) {
            int[] rgb = SmartLightProtocol.kelvinToRgb(v1);
            r = rgb[0]; g = rgb[1]; b = rgb[2];
        }
        return "{\"on\":true,\"bri\":"
                + clamp(bri * 255 / 100, 1, 255)
                + ",\"seg\":[{\"col\":[[" + clamp(r, 0, 255) + ","
                + clamp(g, 0, 255) + "," + clamp(b, 0, 255)
                + "]]}]}";
    }
    public static SmartLightProtocol.State parseWledState(String json) {
        SmartLightProtocol.State s = new SmartLightProtocol.State();
        if (json == null || !json.contains("\"on\"")) return s;
        s.known = true;
        s.on = json.contains("\"on\":true")
                || json.contains("\"on\": true");
        Integer briBox = SmartLightProtocol.num(json, "bri"); int bri = briBox==null?-1:briBox;
        if (bri >= 0) s.brightness = clamp(bri * 100 / 255, 0, 100);
        return s;
    }

    // ---------- MagicHome / MagicLight (TCP 5577, UDP 48899) ----------
    public static final int MAGIC_TCP_PORT = 5577;
    public static final int MAGIC_UDP_PORT = 48899;
    public static final String MAGIC_DISCOVERY = "HF-A11ASSISTHREAD";
    static byte[] magicFrame(int... bytes) {
        byte[] out = new byte[bytes.length + 1];
        int sum = 0;
        for (int i = 0; i < bytes.length; i++) {
            out[i] = (byte) bytes[i];
            sum += bytes[i] & 0xFF;
        }
        out[bytes.length] = (byte) (sum & 0xFF);
        return out;
    }
    public static byte[] magicPower(boolean on) {
        return magicFrame(0x71, on ? 0x23 : 0x24, 0x0F);
    }
    /** RGBW frame; brightness scales RGB, kelvin mixes warm/cold. */
    public static byte[] magicColor(String action, int v1, int v2,
                                    int v3, int bri) {
        int r = 0, g = 0, b = 0, warm = 0, cold = 0;
        if (action.equals("color")) {
            float f = clamp(bri, 1, 100) / 100f;
            r = Math.round(clamp(v1, 0, 255) * f);
            g = Math.round(clamp(v2, 0, 255) * f);
            b = Math.round(clamp(v3, 0, 255) * f);
        } else if (action.equals("kelvin")) {
            int k = clamp(v1, 2700, 6500);
            float coldFrac = (k - 2700) / 3800f;
            int level = clamp(bri, 1, 100) * 255 / 100;
            cold = Math.round(level * coldFrac);
            warm = level - cold;
        } else { // brightness: warm white at level
            warm = clamp(v1, 1, 100) * 255 / 100;
        }
        return magicFrame(0x31, r, g, b, warm, cold, 0x00, 0x0F);
    }
    /** Discovery reply "ip,mac,model" -> {ip, mac, model} or null. */
    public static String[] parseMagicDiscovery(String text) {
        if (text == null) return null;
        String[] parts = text.trim().split(",");
        if (parts.length < 2 || !parts[0].contains(".")) return null;
        return new String[]{parts[0].trim(), parts[1].trim(),
                parts.length > 2 ? parts[2].trim() : ""};
    }

    // ---------- Elgato (HTTP 9123) ----------
    public static final int ELGATO_PORT = 9123;
    public static String elgatoBody(String action, int v1, int v2,
                                    int v3, int bri) {
        StringBuilder light = new StringBuilder("\"on\":1");
        if (action.equals("power"))
            light = new StringBuilder("\"on\":").append(v1 == 1 ? 1 : 0);
        else if (action.equals("brightness"))
            light.append(",\"brightness\":").append(clamp(v1, 3, 100));
        else if (action.equals("color")) {
            int[] hsv = rgbToHsv(v1, v2, v3);
            light.append(",\"brightness\":").append(clamp(bri, 3, 100))
                 .append(",\"hue\":").append(hsv[0])
                 .append(",\"saturation\":").append(hsv[1]);
        } else {
            int mired = clamp(1000000 / Math.max(1000, v1), 143, 344);
            light.append(",\"brightness\":").append(clamp(bri, 3, 100))
                 .append(",\"temperature\":").append(mired);
        }
        return "{\"numberOfLights\":1,\"lights\":[{" + light + "}]}";
    }
    public static SmartLightProtocol.State parseElgatoState(String json) {
        SmartLightProtocol.State s = new SmartLightProtocol.State();
        if (json == null || !json.contains("\"on\"")) return s;
        s.known = true;
        Integer onBox = SmartLightProtocol.num(json, "on"); s.on = onBox!=null && onBox==1;
        Integer briBox = SmartLightProtocol.num(json, "brightness"); int bri = briBox==null?-1:briBox;
        if (bri >= 0) s.brightness = bri;
        Integer tempBox = SmartLightProtocol.num(json, "temperature"); int temp = tempBox==null?0:tempBox;
        if (temp > 0) s.kelvin = 1000000 / temp;
        return s;
    }

    // ---------- Tasmota (HTTP /cm) ----------
    public static String tasmotaPath(String action, int v1, int v2,
                                     int v3, int bri) {
        String cmd;
        if (action.equals("power")) cmd = "Power " + (v1 == 1 ? "On" : "Off");
        else if (action.equals("brightness"))
            cmd = "Dimmer " + clamp(v1, 1, 100);
        else if (action.equals("color"))
            cmd = String.format(Locale.US, "Color %02X%02X%02X",
                    clamp(v1, 0, 255), clamp(v2, 0, 255),
                    clamp(v3, 0, 255));
        else
            cmd = "CT " + clamp(1000000 / Math.max(1000, v1), 153, 500);
        return "/cm?cmnd=" + cmd.replace(" ", "%20");
    }
    public static SmartLightProtocol.State parseTasmotaState(String json) {
        SmartLightProtocol.State s = new SmartLightProtocol.State();
        if (json == null || json.isEmpty()) return s;
        String up = json.toUpperCase(Locale.US);
        if (up.contains("\"POWER\"")) {
            s.known = true;
            s.on = up.contains("\"POWER\":\"ON\"")
                    || up.contains("\"POWER\": \"ON\"");
            Integer dimBox = SmartLightProtocol.num(json, "Dimmer"); int dim = dimBox==null?-1:dimBox;
            if (dim >= 0) s.brightness = dim;
        }
        return s;
    }
}
