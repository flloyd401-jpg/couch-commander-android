import com.tookus.irremote.BulbProtocol;
import com.tookus.irremote.SmartLightProtocol;

/** v7.33 every smart bulb app: catalog routing + Kasa/Shelly/
 *  WLED/MagicHome/Elgato/Tasmota payloads and state parsing. */
public class TestBulbs {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    public static void main(String[] args) {
        // catalog: every route represented, aliases map to engines
        check("catalog size >= 55", BulbProtocol.CATALOG.length >= 55);
        check("merkury is tuya", BulbProtocol.engineOf("Merkury Innovations").equals("Tuya"));
        check("geeni is tuya", BulbProtocol.engineOf("Geeni").equals("Tuya"));
        check("feit is tuya", BulbProtocol.engineOf("Feit Electric").equals("Tuya"));
        check("ecosmart is hubspace", BulbProtocol.engineOf("EcoSmart / Hubspace").equals("Hubspace"));
        check("hampton bay hubspace", BulbProtocol.engineOf("Hampton Bay (Hubspace)").equals("Hubspace"));
        check("tradfri via hue", BulbProtocol.engineOf("IKEA Tradfri (Zigbee)").equals("Philips Hue"));
        check("wyze cloud honest", BulbProtocol.engineOf("Wyze Bulb").equals("GoogleHome"));
        check("cync cloud honest", BulbProtocol.engineOf("Cync / GE C by GE").equals("GoogleHome"));
        check("kasa local", BulbProtocol.isLocalEngine(BulbProtocol.engineOf("TP-Link Kasa")));
        check("saved engine passthrough", BulbProtocol.engineOf("Kasa").equals("Kasa"));

        // Kasa XOR round-trip + commands
        String json = BulbProtocol.kasaSysinfo();
        byte[] enc = BulbProtocol.kasaEncrypt(json);
        check("kasa xor roundtrip", BulbProtocol.kasaDecrypt(enc, enc.length).equals(json));
        check("kasa first byte key", (enc[0] & 0xFF) == ('{' ^ 0xAB));
        check("kasa power", BulbProtocol.kasaCommand("power", 1, 0, 0, 100).contains("\"on_off\":1"));
        check("kasa color hsv red", BulbProtocol.kasaCommand("color", 255, 0, 0, 100)
                .contains("\"hue\":0") && BulbProtocol.kasaCommand("color", 255, 0, 0, 100)
                .contains("\"saturation\":100"));
        check("kasa kelvin clamp", BulbProtocol.kasaCommand("kelvin", 20000, 0, 0, 80)
                .contains("\"color_temp\":9000"));
        String[] sys = BulbProtocol.parseKasaSysinfo(
                "{\"system\":{\"get_sysinfo\":{\"alias\":\"GameRoom Kasa\",\"model\":\"KL130\",\"deviceId\":\"ABC\"}}}");
        check("kasa sysinfo parse", sys != null && sys[0].equals("GameRoom Kasa")
                && sys[1].equals("KL130") && sys[2].equals("ABC"));
        check("kasa sysinfo garbage", BulbProtocol.parseKasaSysinfo("{}") == null);
        SmartLightProtocol.State ks = BulbProtocol.parseKasaState(
                "{\"light_state\":{\"on_off\":1,\"brightness\":60,\"color_temp\":4000}}");
        check("kasa state", ks.known && ks.on && ks.brightness == 60 && ks.kelvin == 4000);

        // Shelly
        check("shelly gen1 color", BulbProtocol.shellyGen1Path("color", 255, 0, 0, 90)
                .contains("mode=color&red=255"));
        check("shelly gen2 power", BulbProtocol.shellyGen2Path("power", 0, 0, 0, 100)
                .equals("/rpc/Light.Set?id=0&on=false"));
        check("shelly gen1 state", BulbProtocol.parseShellyState(
                "{\"ison\":true,\"brightness\":50}").on);
        check("shelly gen2 state", BulbProtocol.parseShellyState(
                "{\"id\":0,\"on\":false,\"brightness\":50}").known
                && !BulbProtocol.parseShellyState("{\"id\":0,\"on\":false}").on);

        // WLED
        check("wled power", BulbProtocol.wledBody("power", 1, 0, 0, 100).equals("{\"on\":true}"));
        check("wled color", BulbProtocol.wledBody("color", 255, 0, 0, 100)
                .contains("\"col\":[[255,0,0]]"));
        check("wled bri scale", BulbProtocol.wledBody("brightness", 100, 0, 0, 100)
                .contains("\"bri\":255"));
        check("wled state", BulbProtocol.parseWledState(
                "{\"on\":true,\"bri\":128}").brightness == 50);

        // MagicHome frames + checksum
        byte[] pw = BulbProtocol.magicPower(true);
        check("magic power frame", pw.length == 4 && (pw[0] & 0xFF) == 0x71
                && (pw[1] & 0xFF) == 0x23
                && (pw[3] & 0xFF) == ((0x71 + 0x23 + 0x0F) & 0xFF));
        byte[] col = BulbProtocol.magicColor("color", 255, 0, 0, 100);
        check("magic color frame", col.length == 9 && (col[1] & 0xFF) == 255);
        int sum = 0; for (int i = 0; i < col.length - 1; i++) sum += col[i] & 0xFF;
        check("magic checksum", (col[col.length - 1] & 0xFF) == (sum & 0xFF));
        String[] disc = BulbProtocol.parseMagicDiscovery("192.168.1.50,AA:BB:CC,AK001-ZJ2145");
        check("magic discovery parse", disc != null && disc[0].equals("192.168.1.50"));
        check("magic discovery garbage", BulbProtocol.parseMagicDiscovery("hello") == null);

        // Elgato
        check("elgato kelvin mired", BulbProtocol.elgatoBody("kelvin", 5000, 0, 0, 80)
                .contains("\"temperature\":200"));
        check("elgato color hue", BulbProtocol.elgatoBody("color", 0, 255, 0, 80)
                .contains("\"hue\":120"));
        check("elgato state", BulbProtocol.parseElgatoState(
                "{\"lights\":[{\"on\":1,\"brightness\":70,\"temperature\":250}]}").kelvin == 4000);

        // Tasmota
        check("tasmota power", BulbProtocol.tasmotaPath("power", 1, 0, 0, 100)
                .equals("/cm?cmnd=Power%20On"));
        check("tasmota color", BulbProtocol.tasmotaPath("color", 255, 128, 0, 100)
                .contains("Color%20FF8000"));
        check("tasmota state", BulbProtocol.parseTasmotaState(
                "{\"POWER\":\"ON\",\"Dimmer\":42}").brightness == 42);

        // HSV helper
        int[] hsv = BulbProtocol.rgbToHsv(0, 0, 255);
        check("hsv blue", hsv[0] == 240 && hsv[1] == 100 && hsv[2] == 100);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
