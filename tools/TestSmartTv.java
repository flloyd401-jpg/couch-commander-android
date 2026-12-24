import com.tookus.irremote.SmartTvProtocol;

/** Unit tests: Smart TV network-remote key mappings, WoL, MAC parsing. */
public class TestSmartTv {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); }
    }
    public static void main(String[] args) {
        String[] actions = {"power","up","down","left","right","ok","back","home",
            "menu","info","guide","volup","voldown","mute","chup","chdown",
            "play","pause","rew","ff","stop","input","enter",
            "digit0","digit5","digit9"};
        for (String a : actions) {
            check("roku " + a, SmartTvProtocol.rokuKey(a) != null);
            check("samsung " + a, SmartTvProtocol.samsungKey(a) != null);
            check("adb " + a, SmartTvProtocol.adbKeyCode(a) > 0);
            check("lg " + a, SmartTvProtocol.lgSsapUri(a) != null
                    || SmartTvProtocol.lgPointerButton(a) != null
                    || a.equals("power")); // LG power = turnOff/WoL split
        }
        check("roku select", "Select".equals(SmartTvProtocol.rokuKey("ok")));
        check("roku poweron", "PowerOn".equals(SmartTvProtocol.rokuKey("poweron")));
        check("roku PowerOn=on", SmartTvProtocol.rokuPowerMode("PowerOn") == 1);
        check("roku Ready=off", SmartTvProtocol.rokuPowerMode("Ready") == 0);
        check("roku DisplayOff=off", SmartTvProtocol.rokuPowerMode("DisplayOff") == 0);
        check("roku empty=unknown", SmartTvProtocol.rokuPowerMode("") == -1);
        check("roku null=unknown", SmartTvProtocol.rokuPowerMode(null) == -1);
        check("roku PowerOn+app=on", SmartTvProtocol.rokuState("PowerOn",
                "<active-app><app id=\"tvinput.hdmi1\" type=\"tvin\">HDMI 1</app></active-app>") == 1);
        // v7.19 Justin rule / Vita parity: visible screensaver = On,
        // screen off (non-PowerOn) = Off even though ECP replies,
        // blank/power-saver panel = Off/wakeable.
        check("roku PowerOn+saver=on", SmartTvProtocol.rokuState("PowerOn",
                "<active-app><app id=\"123\">Roku</app><screensaver id=\"9\">Clock</screensaver></active-app>") == 1);
        check("roku PowerOn+saver-only=on", SmartTvProtocol.rokuState("PowerOn",
                "<active-app><screensaver>Clock</screensaver></active-app>") == 1);
        check("roku Ready+saver=off screen off", SmartTvProtocol.rokuState("Ready",
                "<active-app><screensaver>Clock</screensaver></active-app>") == 0);
        check("roku DisplayOff+saver=off", SmartTvProtocol.rokuState("DisplayOff",
                "<active-app><screensaver>Clock</screensaver></active-app>") == 0);
        check("roku PowerOn+blank=wakeable", SmartTvProtocol.rokuState("PowerOn",
                "<active-app></active-app>") == 0);
        check("roku PowerOn+power saver app=off", SmartTvProtocol.rokuState("PowerOn",
                "<active-app><app id=\"powersaver\">Power Saver</app></active-app>") == 0);
        check("roku PowerOn+blank app=off", SmartTvProtocol.rokuState("PowerOn",
                "<active-app><app id=\"blank\">Blank</app></active-app>") == 0);
        check("roku PowerOn+noquery=on", SmartTvProtocol.rokuState("PowerOn", null) == 1);
        check("roku Ready+app=off", SmartTvProtocol.rokuState("Ready",
                "<active-app><app id=\"home\">Home</app></active-app>") == 0);
        check("roku active parse", "tvinput.hdmi1|HDMI 1|0".equals(
                SmartTvProtocol.rokuActiveApp(
                "<active-app><app id=\"tvinput.hdmi1\">HDMI 1</app></active-app>")));
        check("roku saver parse", SmartTvProtocol.rokuScreensaver(
                SmartTvProtocol.rokuActiveApp(
                "<active-app><screensaver>Clock</screensaver></active-app>")));
        check("roku digit", "Lit_5".equals(SmartTvProtocol.rokuKey("digit5")));
        check("roku poweroff key", "PowerOff".equals(SmartTvProtocol.rokuKey("poweroff")));
        // v7.12 off verification: parsed active-app (null=query failed)
        check("off Ready confirmed", SmartTvProtocol.rokuOffState("Ready", "home|Home|0") == 0);
        check("off DisplayOff confirmed", SmartTvProtocol.rokuOffState("DisplayOff", "") == 0);
        check("off PowerOn+saver still on", SmartTvProtocol.rokuOffState("PowerOn", "|Screensaver|1") == 1);
        check("off PowerOn+power saver confirmed", SmartTvProtocol.rokuOffState("PowerOn", "powersaver|Power Saver|0") == 0);
        check("off PowerOn+blank confirmed", SmartTvProtocol.rokuOffState("PowerOn", "") == 0);
        check("off PowerOn+real still on", SmartTvProtocol.rokuOffState("PowerOn", "tvinput.hdmi1|HDMI 1|0") == 1);
        check("off PowerOn+noquery unknown", SmartTvProtocol.rokuOffState("PowerOn", null) == -1);
        check("off empty pm unknown", SmartTvProtocol.rokuOffState("", "") == -1);
        check("off null pm unknown", SmartTvProtocol.rokuOffState(null, null) == -1);
        check("toggle only still-on", SmartTvProtocol.rokuStillOn("PowerOn", "12|Netflix|0")
                && !SmartTvProtocol.rokuStillOn("Ready", "12|Netflix|0")
                && SmartTvProtocol.rokuStillOn("PowerOn", "|Screensaver|1")
                && !SmartTvProtocol.rokuStillOn("Ready", "|Screensaver|1")
                && !SmartTvProtocol.rokuStillOn("PowerOn", null)
                && !SmartTvProtocol.rokuStillOn("", ""));
        check("samsung enter", "KEY_ENTER".equals(SmartTvProtocol.samsungKey("ok")));
        check("samsung return", "KEY_RETURN".equals(SmartTvProtocol.samsungKey("back")));
        check("samsung source", "KEY_SOURCE".equals(SmartTvProtocol.samsungKey("input")));
        check("adb wakeup", SmartTvProtocol.adbKeyCode("poweron") == 224);
        check("adb sleep", SmartTvProtocol.adbKeyCode("poweroff") == 223);
        check("adb digit9", SmartTvProtocol.adbKeyCode("digit9") == 16);
        check("adb cmd", "input keyevent 24".equals(SmartTvProtocol.adbKeyCommand("volup")));
        check("adb text", "input text 'hello%sWorld'".equals(
                SmartTvProtocol.adbTextCommand("hello World!")));
        check("lg vol ssap", "ssap://audio/volumeUp".equals(SmartTvProtocol.lgSsapUri("volup")));
        check("lg off ssap", "ssap://system/turnOff".equals(SmartTvProtocol.lgSsapUri("poweroff")));
        check("lg pointer up", "UP".equals(SmartTvProtocol.lgPointerButton("up")));
        check("lg pointer msg", "type:button\nname:ENTER\n\n".equals(
                SmartTvProtocol.lgPointerMessage("ENTER")));
        check("lg pointer path", "ws://192.168.1.9:3000/pointer".equals(
                SmartTvProtocol.parseLgPointerPath(
                    "{\"payload\":{\"socketPath\":\"ws:\\/\\/192.168.1.9:3000\\/pointer\"}}")));
        check("text samsung no", !SmartTvProtocol.supportsTextEntry("samsung"));
        check("text roku yes", SmartTvProtocol.supportsTextEntry("roku"));
        check("labels", "LG webOS".equals(SmartTvProtocol.platformLabel("lg"))
                && "Fire TV".equals(SmartTvProtocol.platformLabel("firetv")));

        // power plans
        check("plan off", "off".equals(SmartTvProtocol.powerTogglePlan("lg", true, true)));
        check("plan wol", "wol+on".equals(SmartTvProtocol.powerTogglePlan("lg", false, true)));
        check("plan on", "on".equals(SmartTvProtocol.powerTogglePlan("roku", false, false)));

        // WoL packet
        byte[] pkt = SmartTvProtocol.wolPacket("AA:BB:CC:DD:EE:FF");
        check("wol len", pkt != null && pkt.length == 102);
        boolean head = pkt != null;
        if (head) for (int i = 0; i < 6; i++) if (pkt[i] != (byte) 0xFF) head = false;
        check("wol header", head);
        check("wol mac repeat", pkt != null && (pkt[6] & 0xFF) == 0xAA
                && (pkt[101] & 0xFF) == 0xFF && (pkt[96] & 0xFF) == 0xAA);
        check("wol bad mac", SmartTvProtocol.wolPacket("nope") == null);
        check("wol zero mac", SmartTvProtocol.wolPacket("00:00:00:00:00:00") == null);

        // MAC parsing / finding
        check("mac normalize", "aa:bb:cc:dd:ee:ff".equals(
                SmartTvProtocol.normalizeMac("AA-BB-CC-DD-EE-FF")));
        check("mac bare", "aa:bb:cc:dd:ee:ff".equals(
                SmartTvProtocol.normalizeMac("aabbccddeeff")));
        check("mac field roku", "aa:bb:cc:dd:ee:ff".equals(SmartTvProtocol.findMacField(
                "<wifi-mac>AA:BB:CC:DD:EE:FF</wifi-mac><ethernet-mac>11:22:33:44:55:66</ethernet-mac>",
                "wifi-mac", "ethernet-mac")));
        check("mac field json", "11:22:33:44:55:66".equals(SmartTvProtocol.findMacField(
                "{\"device\":{\"macAddress\":\"11:22:33:44:55:66\"}}", "macAddress")));
        check("mac ip link", "aa:bb:cc:dd:ee:ff".equals(SmartTvProtocol.findMac(
                "2: wlan0: <BROADCAST> link/ether aa:bb:cc:dd:ee:ff brd ff:ff:ff:ff:ff:ff")));
        check("mac none", "".equals(SmartTvProtocol.findMac("no mac here")));

        // IR <-> network fallback mapping (v7.14)
        check("ir->net vol", "volup".equals(
                SmartTvProtocol.irFunctionToNetworkAction("Vol+")));
        check("ir->net ok", "ok".equals(
                SmartTvProtocol.irFunctionToNetworkAction("OK")));
        check("ir->net none", SmartTvProtocol
                .irFunctionToNetworkAction("Bass+") == null);
        check("net->ir vol", "Vol-".equals(
                SmartTvProtocol.networkActionToIrFunction("voldown")));
        check("net->ir poweroff", "Power".equals(
                SmartTvProtocol.networkActionToIrFunction("poweroff")));
        check("net->ir none", SmartTvProtocol
                .networkActionToIrFunction("bright50") == null);

        // LAN-first routing (v7.16)
        check("lan roku vol", "volup".equals(
                SmartTvProtocol.lanAction("roku", "Vol+")));
        check("lan fire ok", "ok".equals(
                SmartTvProtocol.lanAction("firetv", "OK")));
        check("lan lg mute", "mute".equals(
                SmartTvProtocol.lanAction("lg", "Mute")));
        check("lan samsung input", "input".equals(
                SmartTvProtocol.lanAction("samsung", "Input")));
        check("lan next->ff", "ff".equals(
                SmartTvProtocol.lanAction("roku", "Next")));
        check("lan prev->rew", "rew".equals(
                SmartTvProtocol.lanAction("androidtv", "Prev")));
        check("lan digit pad", "digit3".equals(
                SmartTvProtocol.lanAction("firetv", "3")));
        check("lan digit name", "digit0".equals(
                SmartTvProtocol.lanAction("lg", "digit0")));
        check("lan bass none", SmartTvProtocol
                .lanAction("roku", "Bass+") == null);
        check("lan fan none", SmartTvProtocol
                .lanAction("firetv", "Fan Speed") == null);
        check("lan unknown platform key check", SmartTvProtocol
                .lanAction("", "Vol+") == null);
        check("lan null fn", SmartTvProtocol
                .lanAction("roku", null) == null);
        check("canon vol_up", "Vol+".equals(
                SmartTvProtocol.canonicalIrFunction("VOL_UP")));
        check("canon channeldown", "Ch-".equals(
                SmartTvProtocol.canonicalIrFunction("ChannelDown")));
        check("canon key3", "3".equals(
                SmartTvProtocol.canonicalIrFunction("KEY_3")));
        check("canon playpause", "Play".equals(
                SmartTvProtocol.canonicalIrFunction("Play/Pause")));
        check("canon source", "Input".equals(
                SmartTvProtocol.canonicalIrFunction("Source")));
        check("canon bass none", SmartTvProtocol
                .canonicalIrFunction("Bass_Up") == null);
        check("canon null", SmartTvProtocol
                .canonicalIrFunction(null) == null);

        // screen grab support (v7.15)
        check("grab fire image", SmartTvProtocol.screenGrabSupport("firetv") == 2);
        check("grab android image", SmartTvProtocol.screenGrabSupport("androidtv") == 2);
        check("grab lg image", SmartTvProtocol.screenGrabSupport("lg") == 2);
        check("grab roku info", SmartTvProtocol.screenGrabSupport("roku") == 1);
        check("grab samsung none", SmartTvProtocol.screenGrabSupport("samsung") == 0);
        check("grab null none", SmartTvProtocol.screenGrabSupport(null) == 0);
        check("lg imageUri", "http://192.168.1.9:3000/cap.jpg?a=1&b=2".equals(
                SmartTvProtocol.parseLgImageUri(
                    "{\"payload\":{\"returnValue\":true,\"imageUri\":"
                    + "\"http:\\/\\/192.168.1.9:3000\\/cap.jpg?a=1\\u0026b=2\"}}")));
        check("lg imageUri missing", SmartTvProtocol.parseLgImageUri(
                "{\"payload\":{\"returnValue\":false}}") == null);
        check("lg imageUri junk", SmartTvProtocol.parseLgImageUri(
                "{\"imageUri\":\"file:///tmp/x.png\"}") == null);
        byte[] pngCore = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
                1, 2, 3, 4, 0, 0, 0, 0, 'I', 'E', 'N', 'D',
                (byte) 0xAE, 0x42, 0x60, (byte) 0x82};
        byte[] noisy = new byte[pngCore.length + 5];
        noisy[0] = 'l'; noisy[1] = 'o'; noisy[2] = 'g'; noisy[3] = '\n';
        System.arraycopy(pngCore, 0, noisy, 4, pngCore.length);
        noisy[noisy.length - 1] = '\n';
        byte[] trimmed = SmartTvProtocol.extractPng(noisy);
        check("png trim", trimmed != null && trimmed.length == pngCore.length
                && (trimmed[0] & 0xFF) == 0x89);
        check("png none", SmartTvProtocol.extractPng(
                "error: closed".getBytes()) == null);
        check("png truncated", SmartTvProtocol.extractPng(
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
                        1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}) == null);
        check("roku media", "play|754000|2700000|false".equals(
                SmartTvProtocol.rokuMediaPlayer(
                    "<player error=\"false\" state=\"play\">"
                    + "<position>754000 ms</position>"
                    + "<duration>2700000 ms</duration>"
                    + "<is_live>false</is_live></player>")));
        check("roku media empty", "".equals(
                SmartTvProtocol.rokuMediaPlayer("<active-app/>")));
        check("media clock", "12:34 / 45:00".equals(
                SmartTvProtocol.mediaClock("754000", "2700000")));
        check("media clock hour", "1:02:03".equals(
                SmartTvProtocol.mediaClock("3723000", "")));

        System.out.println("TestSmartTv: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
