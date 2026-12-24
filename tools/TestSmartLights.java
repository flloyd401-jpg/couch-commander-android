import com.tookus.irremote.GoveeProtocol;
import com.tookus.irremote.SmartLightProtocol;
import java.util.List;

/** Smart-light protocol tests: payload builders + mock-response parsers. */
public class TestSmartLights {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    public static void main(String[] args) {
        // ---- Govee LAN ----
        check("govee scan", GoveeProtocol.lanScan().contains("\"cmd\":\"scan\""));
        check("govee turn on", GoveeProtocol.lanTurn(true).equals(
                "{\"msg\":{\"cmd\":\"turn\",\"data\":{\"value\":1}}}"));
        check("govee brightness clamp", GoveeProtocol.lanBrightness(250).contains("\"value\":100"));
        check("govee color kelvin0", GoveeProtocol.lanColor(255, 0, 128).contains("\"colorTemInKelvin\":0"));
        check("govee kelvin", GoveeProtocol.lanKelvin(4000).contains("\"colorTemInKelvin\":4000"));
        GoveeProtocol.LanDevice d = GoveeProtocol.parseScan(
                "{\"msg\":{\"cmd\":\"scan\",\"data\":{\"ip\":\"192.168.1.50\",\"device\":\"AA:BB\",\"sku\":\"H6159\"}}}",
                "10.0.0.9");
        check("govee scan parse", d != null && d.ip.equals("192.168.1.50") && d.sku.equals("H6159"));
        GoveeProtocol.LightState gs = GoveeProtocol.parseStatus(
                "{\"msg\":{\"cmd\":\"devStatus\",\"data\":{\"onOff\":1,\"brightness\":80,"
                + "\"color\":{\"r\":255,\"g\":100,\"b\":0},\"colorTemInKelvin\":0}}}");
        check("govee status parse", gs.known && gs.on && gs.brightness == 80 && gs.r == 255 && gs.g == 100);
        // ---- Govee cloud ----
        check("govee cloud power", GoveeProtocol.cloudPower("H6159", "AA:BB", true, "1")
                .contains("\"instance\":\"powerSwitch\",\"value\":1"));
        check("govee cloud color packed", GoveeProtocol.cloudColor("H6159", "AA:BB", 255, 0, 0, "1")
                .contains("\"value\":16711680"));
        List<GoveeProtocol.CloudDevice> cds = GoveeProtocol.parseCloudDevices(
                "{\"data\":[{\"sku\":\"H6159\",\"device\":\"AA:BB\",\"deviceName\":\"Strip\","
                + "\"type\":\"devices.types.light\",\"capabilities\":[{\"instance\":\"powerSwitch\"},"
                + "{\"instance\":\"colorRgb\"}]}]}");
        check("govee cloud devices parse", cds.size() == 1 && cds.get(0).name.equals("Strip")
                && cds.get(0).power && cds.get(0).color);
        GoveeProtocol.LightState cs = GoveeProtocol.parseCloudState(
                "{\"payload\":{\"capabilities\":[{\"instance\":\"powerSwitch\",\"state\":{\"value\":1}},"
                + "{\"instance\":\"brightness\",\"state\":{\"value\":60}},"
                + "{\"instance\":\"colorRgb\",\"state\":{\"value\":16711680}}]}}");
        check("govee cloud state parse", cs.known && cs.on && cs.brightness == 60 && cs.r == 255);
        check("ipv4 valid", GoveeProtocol.isIpv4("192.168.1.50") && !GoveeProtocol.isIpv4("999.1.1.1")
                && !GoveeProtocol.isIpv4("abc"));

        // ---- WiZ ----
        check("wiz power", SmartLightProtocol.wizPower(true).contains("\"state\":true"));
        check("wiz dimming floor 10", SmartLightProtocol.wizBrightness(5).contains("\"dimming\":10"));
        check("wiz kelvin clamp", SmartLightProtocol.wizKelvin(9000, 50).contains("\"temp\":6500"));
        SmartLightProtocol.State ws = SmartLightProtocol.parseWizState(
                "{\"method\":\"getPilot\",\"result\":{\"mac\":\"aabb\",\"state\":true,\"dimming\":70,"
                + "\"r\":10,\"g\":20,\"b\":30,\"temp\":4000}}");
        check("wiz state parse", ws.known && ws.on && ws.brightness == 70 && ws.b == 30);

        // ---- Yeelight ----
        check("yeelight power", SmartLightProtocol.yeelightPower(false).contains("\"off\""));
        check("yeelight rgb packed", SmartLightProtocol.yeelightColor(0, 255, 0).contains("65280"));
        SmartLightProtocol.State ys = SmartLightProtocol.parseYeelightState(
                "{\"id\":1,\"result\":[\"on\",\"80\",\"4000\",\"16711680\",\"2\"]}");
        check("yeelight state parse", ys.known && ys.on && ys.brightness == 80 && ys.r == 255);
        String[] yd = SmartLightProtocol.parseYeelightDiscovery(
                "HTTP/1.1 200 OK\r\nLocation: yeelight://192.168.1.25:55443\r\n"
                + "model: color\r\nid: 0x1234\r\nname: my_bulb\r\n");
        check("yeelight discovery parse", yd != null && yd[0].equals("192.168.1.25")
                && yd[1].equals("color") && yd[3].equals("my_bulb"));

        // ---- Hue ----
        check("hue pair body", SmartLightProtocol.huePairBody().contains("devicetype"));
        check("hue username parse", SmartLightProtocol.parseHueUsername(
                "[{\"success\":{\"username\":\"abc123\"}}]").equals("abc123"));
        check("hue link needed", SmartLightProtocol.hueLinkButtonNeeded(
                "[{\"error\":{\"type\":101}}]"));
        check("hue kelvin mired", SmartLightProtocol.hueKelvin(4000, 100).contains("\"ct\":250"));
        SmartLightProtocol.State hs = SmartLightProtocol.parseHueState(
                "{\"state\":{\"on\":true,\"bri\":254,\"hue\":0,\"sat\":254,\"ct\":300},\"name\":\"Lamp\"}");
        check("hue state parse", hs.known && hs.on && hs.brightness == 100 && hs.r == 255 && hs.kelvin == 3333);

        // ---- Nanoleaf ----
        check("nanoleaf power", SmartLightProtocol.nanoleafPower(true).contains("\"value\":true"));
        check("nanoleaf token", SmartLightProtocol.parseNanoleafToken(
                "{\"auth_token\":\"tok123\"}").equals("tok123"));
        SmartLightProtocol.State ns = SmartLightProtocol.parseNanoleafState(
                "{\"on\":{\"value\":true},\"brightness\":{\"value\":65},\"hue\":{\"value\":120},"
                + "\"sat\":{\"value\":100},\"ct\":{\"value\":4000},\"colorMode\":\"hs\"}");
        check("nanoleaf state parse", ns.known && ns.on && ns.brightness == 65 && ns.g == 255);

        // ---- LIFX ----
        byte[] svc = SmartLightProtocol.lifxGetService();
        check("lifx getservice header", svc.length == 36 && SmartLightProtocol.lifxType(svc) == 2
                && (svc[0] & 0xFF) == 36);
        byte[] target = SmartLightProtocol.hexToBytes("d073d5001337");
        byte[] pow = SmartLightProtocol.lifxPower(target, true);
        check("lifx power packet", SmartLightProtocol.lifxType(pow) == 117 && pow.length == 42
                && (pow[36] & 0xFF) == 0xFF && (pow[37] & 0xFF) == 0xFF);
        byte[] col = SmartLightProtocol.lifxColor(target, 255, 0, 0, 100);
        check("lifx color packet", SmartLightProtocol.lifxType(col) == 102 && col.length == 49);
        // Mock LightState (107): red, full sat/bri, power on, label "Desk"
        byte[] state = SmartLightProtocol.lifxPacket(107, target, new byte[52], false);
        state[36 + 2] = (byte) 0xFF; state[36 + 3] = (byte) 0xFF; // saturation 65535
        state[36 + 4] = (byte) 0xFF; state[36 + 5] = (byte) 0xFF; // brightness 65535
        state[36 + 10] = (byte) 0xFF; state[36 + 11] = (byte) 0xFF; // power
        System.arraycopy("Desk".getBytes(), 0, state, 36 + 20, 4);
        SmartLightProtocol.State ls = SmartLightProtocol.parseLifxState(state);
        check("lifx state parse", ls.known && ls.on && ls.brightness == 100 && ls.r == 255);
        check("lifx label parse", SmartLightProtocol.lifxLabel(state).equals("Desk"));
        check("lifx target roundtrip", SmartLightProtocol.bytesToHex(
                SmartLightProtocol.lifxTarget(state)).equals("d073d5001337"));

        // ---- Razer ----
        check("razer register", SmartLightProtocol.razerRegisterBody().contains("chromalink"));
        check("razer uri rewrite", SmartLightProtocol.parseRazerSessionUri(
                "{\"uri\":\"http://localhost:58943/chromasdk\"}", "192.168.1.30")
                .equals("http://192.168.1.30:58943/chromasdk"));
        check("razer static BGR", SmartLightProtocol.razerStatic(255, 0, 0).contains("\"color\":255")
                && SmartLightProtocol.razerStatic(0, 0, 255).contains("\"color\":16711680"));

        // ---- color helpers ----
        int[] hsv = SmartLightProtocol.rgbToHsv(255, 0, 0);
        check("rgb->hsv red", hsv[0] == 0 && hsv[1] == 100 && hsv[2] == 100);
        int[] rgb = SmartLightProtocol.hsvToRgb(120, 100, 100);
        check("hsv->rgb green", rgb[0] == 0 && rgb[1] == 255 && rgb[2] == 0);
        int[] warm = SmartLightProtocol.kelvinToRgb(2700);
        check("kelvin warm", warm[0] == 255 && warm[2] < warm[1]);


        // ---- segmented ----
        check("govee H619A known 20", GoveeProtocol.knownLanSegments("H619A") == 20);
        check("govee razer enable b64", GoveeProtocol.lanRazerEnable()
                .contains("\"cmd\":\"razer\"") && GoveeProtocol.lanRazerEnable().contains("uwABsQEK"));
        String frame = GoveeProtocol.lanRazerFrame(new int[]{0xFF0000});
        check("govee razer frame 1led", frame.contains(GoveeProtocol.base64(new byte[]{
                (byte)0xBB,0,5,(byte)0xB0,1,1,(byte)0xFF,0,0,(byte)0xF1})));
        check("govee ptReal seg0 red known packet", GoveeProtocol.lanPtRealSegmentPacket(0, 0xFF0000)
                .equals("MwUVAf8AAAAAAAAAAQAAAAAAANw="));
        check("govee ptReal batch", GoveeProtocol.lanPtRealSegments(new int[]{0xFF0000, 0x00FF00})
                .contains("\"cmd\":\"ptReal\""));
        check("govee cloud segment", GoveeProtocol.cloudSegment("H619A", "AA:BB",
                new int[]{0, 1, 2}, 0xFF0000, "1").contains(
                "\"instance\":\"segmentedColorRgb\",\"value\":{\"segment\":[0,1,2],\"rgb\":16711680}"));
        check("govee cloud gradient", GoveeProtocol.cloudGradientToggle("H619A", "AA:BB", true, "1")
                .contains("\"instance\":\"gradientToggle\",\"value\":1"));
        java.util.List<GoveeProtocol.CloudDevice> segDevs = GoveeProtocol.parseCloudDevices(
                "{\"data\":[{\"sku\":\"H619A\",\"device\":\"AA:BB\",\"deviceName\":\"GameRoom\","
                + "\"capabilities\":[{\"type\":\"devices.capabilities.toggle\",\"instance\":\"gradientToggle\"},"
                + "{\"type\":\"devices.capabilities.segment_color_setting\",\"instance\":\"segmentedColorRgb\","
                + "\"parameters\":{\"dataType\":\"STRUCT\",\"fields\":[{\"fieldName\":\"segment\","
                + "\"size\":{\"min\":1,\"max\":10},\"dataType\":\"Array\","
                + "\"elementRange\":{\"min\":0,\"max\":14},\"required\":true},"
                + "{\"fieldName\":\"rgb\",\"dataType\":\"INTEGER\"}]}}]}]}");
        check("govee cloud seg parse 15", segDevs.size() == 1 && segDevs.get(0).segmented
                && segDevs.get(0).gradient && segDevs.get(0).segmentCount == 15);
        check("wiz zone color", SmartLightProtocol.wizZoneColor(2, 255, 0, 0, 80)
                .contains("\"devices\":2") && SmartLightProtocol.wizZoneColor(2, 255, 0, 0, 80)
                .contains("\"r\":255"));
        byte[] zones = SmartLightProtocol.lifxSetColorZones(target, 0, 3, 0xFF0000, 100, true);
        check("lifx setcolorzones 501", SmartLightProtocol.lifxType(zones) == 501
                && zones.length == 51 && zones[36] == 0 && zones[37] == 3 && zones[50] == 1);
        check("lifx getcolorzones 502", SmartLightProtocol.lifxType(
                SmartLightProtocol.lifxGetColorZones(target, 0, 7)) == 502);
        byte[] stateZone = SmartLightProtocol.lifxPacket(503, target, new byte[10], false);
        stateZone[36] = 16; stateZone[37] = 2;
        stateZone[38 + 2] = (byte) 0xFF; stateZone[38 + 3] = (byte) 0xFF;
        check("lifx statezone parse", SmartLightProtocol.lifxZoneCount(stateZone) == 16
                && SmartLightProtocol.lifxZoneIndex(stateZone) == 2
                && SmartLightProtocol.lifxZoneColors(stateZone)[0] == 0xFF0000);
        java.util.List<Integer> panels = SmartLightProtocol.nanoleafPanelIds(
                "{\"layout\":{\"positionData\":[{\"panelId\":0},{\"panelId\":101},{\"panelId\":102}]}}");
        check("nanoleaf panel ids", panels.size() == 2 && panels.get(0) == 101);
        check("nanoleaf static animData", SmartLightProtocol.nanoleafStaticPanels(
                panels, new int[]{0xFF0000, 0x00FF00})
                .contains("\"animData\":\"2 101 1 255 0 0 0 20 102 1 0 255 0 0 20\""));
        String hueGrad = SmartLightProtocol.hueGradientBody(new int[]{0xFF0000, 0x0000FF}, 80);
        check("hue gradient body", hueGrad.contains("\"gradient\"")
                && hueGrad.contains("segmented_palette") && hueGrad.contains("\"x\":0.7006"));
        check("razer custom BGR array", SmartLightProtocol.razerCustom(
                new int[]{0xFF0000, 0x00FF00, 0x0000FF, 0, 0xFFFFFF})
                .equals("{\"effect\":\"CHROMA_CUSTOM\",\"param\":[255,65280,16711680,0,16777215]}"));
        int[] rainbow = SmartLightProtocol.segmentGradient("Rainbow", 20);
        check("segment rainbow 20", rainbow.length == 20 && rainbow[0] == 0xFF0000);
        int[] sunset = SmartLightProtocol.segmentGradient("Sunset", 4);
        check("segment sunset ends", sunset[0] == 0xFF5E3A && sunset[3] == 0x1E145A);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
