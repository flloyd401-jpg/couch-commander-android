package com.tookus.irremote;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Network-remote key mappings for first-class Smart TVs (no IR blaster
 * needed): Roku ECP, LG webOS SSAP/pointer socket, Fire TV + Android TV
 * via ADB keyevents, Samsung Tizen remote keys. Pure Java, unit-tested
 * (tools/TestSmartTv.java).
 *
 * Canonical actions: power, up, down, left, right, ok, back, home, menu,
 * info, guide, volup, voldown, mute, chup, chdown, play, pause, rew, ff,
 * stop, input, enter, digit0..digit9.
 */
public final class SmartTvProtocol {
    private SmartTvProtocol() {}

    public static String platformLabel(String key) {
        switch (key == null ? "" : key) {
            case "roku": return "Roku";
            case "lg": return "LG webOS";
            case "firetv": return "Fire TV";
            case "androidtv": return "Android TV / Google TV";
            case "samsung": return "Samsung";
            default: return "Smart TV";
        }
    }

    // ---------- Roku ECP keypress names ----------
    public static String rokuKey(String action) {
        switch (action) {
            case "power": return "Power";
            case "poweron": return "PowerOn";
            case "poweroff": return "PowerOff";
            case "up": return "Up";
            case "down": return "Down";
            case "left": return "Left";
            case "right": return "Right";
            case "ok": case "enter": return "Select";
            case "back": return "Back";
            case "home": return "Home";
            case "menu": case "info": return "Info";
            case "guide": return "Guide";
            case "replay": return "InstantReplay";
            case "options": return "Info";
            case "volup": return "VolumeUp";
            case "voldown": return "VolumeDown";
            case "mute": return "VolumeMute";
            case "chup": return "ChannelUp";
            case "chdown": return "ChannelDown";
            case "play": case "pause": return "Play";
            case "rew": return "Rev";
            case "ff": return "Fwd";
            case "stop": return "Back";
            case "input": return "InputHDMI1";
            default:
                if (action.startsWith("digit"))
                    return "Lit_" + action.substring(5);
                return null;
        }
    }

    /** Roku device-info <power-mode> -> 1 on, 0 off/standby, -1 unknown.
     *  STRICT (v7.9): only PowerOn is on. Ready / DisplayOff / Headless /
     *  Suspend etc. are standby even though ECP still answers queries --
     *  treating reachable/Ready as on made the Bedroom card show On while
     *  the TV was off, so a tap sent PowerOff instead of waking it.
     *  Missing/empty power-mode is unknown, never assumed on. */
    public static int rokuPowerMode(String pm) {
        if (pm == null) return -1;
        String v = pm.trim();
        if (v.equalsIgnoreCase("PowerOn")) return 1;
        if (v.isEmpty()) return -1;
        return 0;
    }

    /** Roku /query/active-app parsing (v7.11). Returns
     *  "id|name|screensaverFlag", "" when no app element (blank).
     *  Justin rule (v7.19, Vita parity): a visible screensaver is
     *  On and controllable; a blank/power-saver panel is Off. */
    public static String rokuActiveApp(String xml) {
        if (xml == null) return "";
        boolean saver = Pattern.compile("<screensaver[\\s>]",
                Pattern.CASE_INSENSITIVE).matcher(xml).find();
        Matcher m = Pattern.compile(
                "<app\\b([^>]*)>([^<]*)</app>", Pattern.CASE_INSENSITIVE)
                .matcher(xml);
        String id = "", name = "";
        if (m.find()) {
            Matcher im = Pattern.compile("id\\s*=\\s*\"([^\"]*)\"",
                    Pattern.CASE_INSENSITIVE).matcher(m.group(1));
            if (im.find()) id = im.group(1).trim();
            name = m.group(2).trim()
                    .replace("&amp;", "&").replace("&lt;", "<")
                    .replace("&gt;", ">").replace("&quot;", "\"");
        }
        if (id.toLowerCase(Locale.US).contains("screensaver")
                || name.toLowerCase(Locale.US).contains("screensaver"))
            saver = true;
        if (saver && name.isEmpty()) {
            Matcher sm = Pattern.compile(
                    "<screensaver\\b[^>]*>([^<]*)</screensaver>",
                    Pattern.CASE_INSENSITIVE).matcher(xml);
            if (sm.find()) name = sm.group(1).trim();
            if (name.isEmpty()) name = "Screensaver";
        }
        if (id.isEmpty() && name.isEmpty() && !saver) return "";
        return id + "|" + name + "|" + (saver ? "1" : "0");
    }
    public static boolean rokuScreensaver(String activeApp) {
        return activeApp != null && activeApp.endsWith("|1");
    }
    /** Parsed active-app is a dark panel: blank/none, or an app
     *  literally reporting power-saver/blank. A screensaver is NOT
     *  blank -- it is visible on screen (v7.19). */
    public static boolean rokuBlankApp(String activeApp) {
        if (activeApp == null || activeApp.isEmpty()) return true;
        if (rokuScreensaver(activeApp)) return false;
        String[] parts = activeApp.split("\\|", -1);
        if (parts.length < 2) return true;
        String id = parts[0].trim().toLowerCase(Locale.US);
        String name = parts[1].trim().toLowerCase(Locale.US);
        if (id.isEmpty() && name.isEmpty()) return true;
        return id.contains("power saver") || id.contains("blank")
                || name.contains("power saver") || name.contains("blank");
    }
    /** Full Roku state (v7.19, Vita parity): 1 on = PowerOn with a
     *  real app/Home/input OR a visible screensaver; 0 off =
     *  Ready/DisplayOff/Headless/Suspend (screen off, even though
     *  ECP still replies -- never false-On) or PowerOn with a
     *  blank/power-saver active-app (dark panel); -1 unknown.
     *  activeXml null = query unavailable, fall back to power-mode
     *  alone. */
    public static int rokuState(String pm, String activeXml) {
        int base = rokuPowerMode(pm);
        if (base != 1) return base;
        if (activeXml == null) return 1;
        String app = rokuActiveApp(activeXml);
        if (rokuScreensaver(app)) return 1;
        return rokuBlankApp(app) ? 0 : 1;
    }

    /** Roku power-OFF verification (v7.12, screensaver rule v7.19).
     *  activeApp is the parsed rokuActiveApp() string: null =
     *  active-app query failed, "" = blank/none. Off is CONFIRMED
     *  when power-mode leaves PowerOn (Ready / DisplayOff /
     *  Headless / Suspend ...) OR the panel goes blank/power-saver
     *  under PowerOn. A visible screensaver is still On, so it does
     *  NOT confirm off. Still-on is PowerOn + real app or
     *  screensaver; anything else is unknown, and the Power toggle
     *  fallback must NOT fire on unknown (toggling a set that is
     *  actually in Ready would wake it). */
    public static boolean rokuOffConfirmed(String pm, String activeApp) {
        if (pm == null || pm.trim().isEmpty()) return false;
        if (!pm.trim().equalsIgnoreCase("PowerOn")) return true;
        if (activeApp == null) return false; // query failed: unproven
        if (rokuScreensaver(activeApp)) return false;
        return rokuBlankApp(activeApp);
    }
    public static boolean rokuStillOn(String pm, String activeApp) {
        return pm != null && pm.trim().equalsIgnoreCase("PowerOn")
                && activeApp != null && !rokuOffConfirmed(pm, activeApp);
    }
    /** 0 = off confirmed, 1 = still on, -1 = unknown. */
    public static int rokuOffState(String pm, String activeApp) {
        if (rokuOffConfirmed(pm, activeApp)) return 0;
        if (rokuStillOn(pm, activeApp)) return 1;
        return -1;
    }

    // ---------- IR <-> network fallback mapping (v7.14) ----------
    /** IR remote function name -> network action, or null when the
     *  network pad has no equivalent (Bass/Treble/fan functions...).
     *  Used when an IR send fails (no blaster/dongle, missing code,
     *  transmit error) on a device linked to a Smart TV. */
    public static String irFunctionToNetworkAction(String fn) {
        if (fn == null) return null;
        switch (fn) {
            case "Power": return "power";
            case "Vol+": return "volup";
            case "Vol-": return "voldown";
            case "Mute": return "mute";
            case "Input": return "input";
            case "Ch+": return "chup";
            case "Ch-": return "chdown";
            case "Up": return "up";
            case "Down": return "down";
            case "Left": return "left";
            case "Right": return "right";
            case "OK": return "ok";
            case "Back": return "back";
            case "Menu": return "menu";
            case "Home": return "home";
            case "Info": return "info";
            case "Guide": return "guide";
            case "Play": return "play";
            case "Pause": return "pause";
            case "Stop": return "stop";
            case "Next": return "next";
            case "Prev": return "prev";
            default:
                if (fn.startsWith("digit")) return fn;
                if (fn.length() == 1 && Character.isDigit(fn.charAt(0)))
                    return "digit" + fn;
                return null;
        }
    }
    /** Network action -> IR remote function name, or null. Used when
     *  a network key fails on a Smart TV that an IR remote is linked
     *  to (reverse link), so the command still goes out over IR. */
    public static String networkActionToIrFunction(String action) {
        if (action == null) return null;
        switch (action) {
            case "power": case "poweron": case "poweroff": return "Power";
            case "volup": return "Vol+";
            case "voldown": return "Vol-";
            case "mute": return "Mute";
            case "input": return "Input";
            case "chup": return "Ch+";
            case "chdown": return "Ch-";
            case "up": return "Up";
            case "down": return "Down";
            case "left": return "Left";
            case "right": return "Right";
            case "ok": case "enter": return "OK";
            case "back": return "Back";
            case "menu": return "Menu";
            case "home": return "Home";
            case "info": return "Info";
            case "guide": return "Guide";
            case "replay": return "InstantReplay";
            case "options": return "Info";
            case "play": case "playpause": return "Play";
            case "pause": return "Pause";
            case "stop": return "Stop";
            case "next": return "Next";
            case "prev": return "Prev";
            default:
                if (action.startsWith("digit")) return action;
                return null;
        }
    }

    // ---------- LAN-first routing (v7.16) ----------
    /** Network action to try FIRST for an IR function on a known
     *  Smart TV, or null when this platform has no LAN equivalent
     *  (then IR is the only path, not a fallback). Capability is
     *  checked against the platform's real key map, so e.g. Next/
     *  Prev route to ff/rew (the keys every platform actually has)
     *  instead of a "next" action no TV accepts. Digits arrive as
     *  "1".."0" from the number pad or "digit1" from All buttons. */
    public static String lanAction(String platform, String irFunction) {
        if (platform == null || platform.isEmpty() || irFunction == null)
            return null;
        String fn = irFunction.trim();
        String action;
        if (fn.length() == 1 && Character.isDigit(fn.charAt(0)))
            action = "digit" + fn;
        else switch (fn) {
            case "Next": action = "ff"; break;
            case "Prev": action = "rew"; break;
            default: action = irFunctionToNetworkAction(fn); break;
        }
        if (action == null) return null;
        return platformSupportsLan(platform, action) ? action : null;
    }
    /** Does this platform's LAN key map actually accept the action? */
    public static boolean platformSupportsLan(String platform,
            String action) {
        if (platform == null || action == null) return false;
        switch (platform) {
            case "roku": return rokuKey(action) != null;
            case "samsung": return samsungKey(action) != null;
            case "lg": return lgSsapUri(action) != null
                    || lgPointerButton(action) != null
                    || "power".equals(action);
            default: return adbKeyCode(action) >= 0; // fire/android
        }
    }
    /** Raw code-set button name ("VOL_UP", "ChannelUp", "KEY_3",
     *  "Play/Pause"...) -> canonical IR function send() understands,
     *  or null when it has no standard equivalent (Bass, presets,
     *  fan/AC functions stay IR-only). Used by All buttons so those
     *  taps route LAN-first too. */
    public static String canonicalIrFunction(String rawName) {
        if (rawName == null) return null;
        String n = rawName.toLowerCase(java.util.Locale.US)
                .replaceAll("[^a-z0-9]", "");
        if (n.length() == 1 && Character.isDigit(n.charAt(0))) return n;
        if (n.startsWith("digit") && n.length() == 6
                && Character.isDigit(n.charAt(5)))
            return n.substring(5);
        if ((n.startsWith("key") || n.startsWith("num"))
                && n.length() == 4 && Character.isDigit(n.charAt(3)))
            return n.substring(3);
        switch (n) {
            case "power": case "powertoggle": case "onoff":
            case "poweronoff": case "standby": case "onstandby":
                return "Power";
            case "volup": case "volumeup": case "volplus":
                return "Vol+";
            case "voldn": case "voldown": case "volumedown":
            case "vdown": case "volminus": return "Vol-";
            case "mute": return "Mute";
            case "input": case "source": case "tvvideo":
            case "inputsource": return "Input";
            case "chnext": case "chup": case "channelup":
            case "progup": case "prup": return "Ch+";
            case "chprev": case "chdn": case "chdown":
            case "channeldown": case "progdown": case "prdown":
                return "Ch-";
            case "up": case "directionup": case "navup":
            case "arrowup": case "cursorup": return "Up";
            case "down": case "directiondown": case "navdn":
            case "navdown": case "arrowdown": case "cursordown":
                return "Down";
            case "left": case "directionleft": case "navleft":
            case "arrowleft": return "Left";
            case "right": case "directionright": case "navright":
            case "arrowright": return "Right";
            case "ok": case "enter": case "select": case "confirm":
                return "OK";
            case "back": case "return": case "exit": case "prevmenu":
                return "Back";
            case "menu": case "setup": case "settings": return "Menu";
            case "home": return "Home";
            case "info": case "display": return "Info";
            case "guide": case "epg": return "Guide";
            case "play": return "Play";
            case "pause": return "Pause";
            case "playpause": return "Play";
            case "stop": return "Stop";
            case "next": case "skipnext": case "ff":
            case "fastforward": return "Next";
            case "prev": case "previous": case "skipprev":
            case "rew": case "rewind": return "Prev";
            default: return null;
        }
    }

    // ---------- Samsung Tizen KEY_ names ----------
    public static String samsungKey(String action) {
        switch (action) {
            case "power": return "KEY_POWER";
            case "poweron": return "KEY_POWERON";
            case "poweroff": return "KEY_POWEROFF";
            case "up": return "KEY_UP";
            case "down": return "KEY_DOWN";
            case "left": return "KEY_LEFT";
            case "right": return "KEY_RIGHT";
            case "ok": case "enter": return "KEY_ENTER";
            case "back": return "KEY_RETURN";
            case "home": return "KEY_HOME";
            case "menu": return "KEY_MENU";
            case "info": return "KEY_INFO";
            case "guide": return "KEY_GUIDE";
            case "volup": return "KEY_VOLUP";
            case "voldown": return "KEY_VOLDOWN";
            case "mute": return "KEY_MUTE";
            case "chup": return "KEY_CHUP";
            case "chdown": return "KEY_CHDOWN";
            case "play": return "KEY_PLAY";
            case "pause": return "KEY_PAUSE";
            case "rew": return "KEY_REWIND";
            case "ff": return "KEY_FF";
            case "stop": return "KEY_STOP";
            case "input": return "KEY_SOURCE";
            default:
                if (action.startsWith("digit"))
                    return "KEY_" + action.substring(5);
                return null;
        }
    }

    // ---------- Android TV / Fire TV ADB keyevents ----------
    public static int adbKeyCode(String action) {
        switch (action) {
            case "power": return 26;          // KEYCODE_POWER
            case "poweron": return 224;       // KEYCODE_WAKEUP
            case "poweroff": return 223;      // KEYCODE_SLEEP
            case "up": return 19;
            case "down": return 20;
            case "left": return 21;
            case "right": return 22;
            case "ok": return 23;             // DPAD_CENTER
            case "enter": return 66;
            case "back": return 4;
            case "home": return 3;
            case "menu": return 82;
            case "info": return 165;
            case "guide": return 172;
            case "volup": return 24;
            case "voldown": return 25;
            case "mute": return 164;
            case "chup": return 166;
            case "chdown": return 167;
            case "play": return 126;
            case "pause": return 127;
            case "rew": return 89;
            case "ff": return 90;
            case "stop": return 86;
            case "input": return 178;         // KEYCODE_TV_INPUT
            default:
                if (action.startsWith("digit")) {
                    try { return 7 + Integer.parseInt(action.substring(5)); }
                    catch (Exception e) { return -1; }
                }
                return -1;
        }
    }
    public static String adbKeyCommand(String action) {
        int code = adbKeyCode(action);
        return code < 0 ? null : "input keyevent " + code;
    }
    /** ADB text entry: spaces become %s, shell metachars stripped. */
    public static String adbTextCommand(String text) {
        String clean = text.replaceAll("[^A-Za-z0-9 .,_@\\-]", "")
                .trim().replace(" ", "%s");
        return clean.isEmpty() ? null : "input text '" + clean + "'";
    }

    // ---------- LG webOS ----------
    /** SSAP uri for actions with a direct service, else null (pointer socket). */
    public static String lgSsapUri(String action) {
        switch (action) {
            case "poweroff": return "ssap://system/turnOff";
            case "volup": return "ssap://audio/volumeUp";
            case "voldown": return "ssap://audio/volumeDown";
            case "chup": return "ssap://tv/channelUp";
            case "chdown": return "ssap://tv/channelDown";
            case "play": return "ssap://media.controls/play";
            case "pause": return "ssap://media.controls/pause";
            case "rew": return "ssap://media.controls/rewind";
            case "ff": return "ssap://media.controls/fastForward";
            case "stop": return "ssap://media.controls/stop";
            default: return null;
        }
    }
    public static String lgSsapPayload(String action) {
        return null; // all mapped SSAP actions take no payload
    }
    /** Pointer-input-socket button name for navigation-style actions. */
    public static String lgPointerButton(String action) {
        switch (action) {
            case "up": return "UP";
            case "down": return "DOWN";
            case "left": return "LEFT";
            case "right": return "RIGHT";
            case "ok": case "enter": return "ENTER";
            case "back": return "BACK";
            case "home": return "HOME";
            case "menu": return "MENU";
            case "info": return "INFO";
            case "guide": return "GUIDE";
            case "mute": return "MUTE";
            case "input": return "INPUT";
            case "exit": return "EXIT";
            default:
                if (action.startsWith("digit")) return action.substring(5);
                return null;
        }
    }
    public static String lgPointerMessage(String button) {
        return "type:button\nname:" + button + "\n\n";
    }
    /** Extract pointer socket path from getPointerInputSocket response. */
    public static String parseLgPointerPath(String json) {
        if (json == null) return null;
        Matcher m = Pattern.compile("\"socketPath\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1).replace("\\/", "/") : null;
    }

    // ---------- TV screen grab / preview (v7.15) ----------
    /** 2 = real screen image, 1 = what's-on info only, 0 = no capture.
     *  Fire/Android: ADB screencap. LG: SSAP tv/executeOneShot returns
     *  an imageUri (undocumented; some sets refuse). Roku ECP has no
     *  screenshot on retail sets (developer installer only), so the
     *  preview is active-app + media-player state + app icon. Samsung
     *  Tizen remote API (8001/8002) has no capture call at all. */
    public static int screenGrabSupport(String platform) {
        if (platform == null) return 0;
        switch (platform) {
            case "firetv": case "androidtv": case "lg": return 2;
            case "roku": return 1;
            default: return 0;
        }
    }
    /** Extract imageUri from an LG executeOneShot SSAP response. */
    public static String parseLgImageUri(String json) {
        if (json == null) return null;
        Matcher m = Pattern.compile(
                "\"imageUri\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        if (!m.find()) return null;
        String uri = m.group(1).replace("\\/", "/")
                .replace("\\u0026", "&");
        return uri.startsWith("http://") || uri.startsWith("https://")
                ? uri : null;
    }
    /** Trim an ADB screencap stream to the PNG itself: some Fire OS
     *  builds prepend log lines, and shell services can append a
     *  trailing newline. Returns null when no PNG signature/IEND. */
    public static byte[] extractPng(byte[] raw) {
        if (raw == null || raw.length < 24) return null;
        int start = -1;
        for (int i = 0; i + 8 <= raw.length; i++) {
            if ((raw[i] & 0xFF) == 0x89 && raw[i + 1] == 'P'
                    && raw[i + 2] == 'N' && raw[i + 3] == 'G'
                    && raw[i + 4] == 0x0D && raw[i + 5] == 0x0A
                    && raw[i + 6] == 0x1A && raw[i + 7] == 0x0A) {
                start = i; break;
            }
        }
        if (start < 0) return null;
        // IEND chunk: length 0, "IEND", CRC AE 42 60 82 (12 bytes).
        for (int i = raw.length - 12; i >= start + 8; i--) {
            if (raw[i] == 0 && raw[i + 1] == 0 && raw[i + 2] == 0
                    && raw[i + 3] == 0 && raw[i + 4] == 'I'
                    && raw[i + 5] == 'E' && raw[i + 6] == 'N'
                    && raw[i + 7] == 'D'
                    && (raw[i + 8] & 0xFF) == 0xAE
                    && raw[i + 9] == 0x42 && raw[i + 10] == 0x60
                    && (raw[i + 11] & 0xFF) == 0x82) {
                byte[] out = new byte[i + 12 - start];
                System.arraycopy(raw, start, out, 0, out.length);
                return out;
            }
        }
        return null;
    }
    /** Roku /query/media-player -> "state|positionMs|durationMs|live"
     *  (empty fields when absent), or "" when unparseable. */
    public static String rokuMediaPlayer(String xml) {
        if (xml == null || !xml.contains("<player")) return "";
        String state = "", pos = "", dur = "", live = "";
        Matcher sm = Pattern.compile("<player\\b[^>]*\\bstate\\s*=\\s*\"([^\"]*)\"",
                Pattern.CASE_INSENSITIVE).matcher(xml);
        if (sm.find()) state = sm.group(1).trim();
        Matcher pm = Pattern.compile("<position>([^<]*)</position>",
                Pattern.CASE_INSENSITIVE).matcher(xml);
        if (pm.find()) pos = pm.group(1).replaceAll("[^0-9]", "");
        Matcher dm = Pattern.compile("<duration>([^<]*)</duration>",
                Pattern.CASE_INSENSITIVE).matcher(xml);
        if (dm.find()) dur = dm.group(1).replaceAll("[^0-9]", "");
        Matcher lm = Pattern.compile("<is_live>([^<]*)</is_live>",
                Pattern.CASE_INSENSITIVE).matcher(xml);
        if (lm.find()) live = lm.group(1).trim();
        if (state.isEmpty() && pos.isEmpty()) return "";
        return state + "|" + pos + "|" + dur + "|" + live;
    }
    /** Human position/duration for the Roku preview, e.g. "12:34 / 45:00". */
    public static String mediaClock(String posMs, String durMs) {
        long p = parseLong(posMs), d = parseLong(durMs);
        if (p < 0) return "";
        return clock(p) + (d > 0 ? " / " + clock(d) : "");
    }
    private static long parseLong(String s) {
        try { return s == null || s.isEmpty() ? -1 : Long.parseLong(s); }
        catch (Exception e) { return -1; }
    }
    private static String clock(long ms) {
        long s = ms / 1000, h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.US, "%d:%02d", m, sec);
    }

    /** Can this platform type text from the phone keyboard? */
    public static boolean supportsTextEntry(String platform) {
        return !"samsung".equals(platform);
    }
    /** Can this platform show a number pad usefully? (Roku digits only
     *  land in text fields / some tuners, but harmless to offer.) */
    public static boolean supportsDigits(String platform) {
        return true;
    }

    // ---------- Power-on / Wake-on-LAN ----------
    /**
     * Decide how to toggle power. assumedOn: last known state.
     * Returns one of: "off" (send platform power-off), "wol+on" (magic
     * packet then platform power-on), "on" (platform power-on only).
     * LG has no network power-on command at all -- WoL or nothing.
     */
    public static String powerTogglePlan(String platform, boolean assumedOn,
                                         boolean hasMac) {
        if (assumedOn) return "off";
        if (hasMac) return "wol+on";
        return "on";
    }
    public static byte[] wolPacket(String mac) {
        byte[] addr = parseMac(mac);
        if (addr == null) return null;
        byte[] pkt = new byte[102];
        for (int i = 0; i < 6; i++) pkt[i] = (byte) 0xFF;
        for (int r = 0; r < 16; r++)
            System.arraycopy(addr, 0, pkt, 6 + r * 6, 6);
        return pkt;
    }
    public static byte[] parseMac(String mac) {
        if (mac == null) return null;
        String clean = mac.trim().toLowerCase(Locale.US)
                .replace("-", ":").replace(".", ":");
        String[] parts = clean.split(":");
        if (parts.length == 1 && clean.length() == 12) {
            parts = new String[6];
            for (int i = 0; i < 6; i++) parts[i] = clean.substring(i * 2, i * 2 + 2);
        }
        if (parts.length != 6) return null;
        byte[] out = new byte[6];
        try {
            for (int i = 0; i < 6; i++) {
                if (parts[i].length() != 2) return null;
                out[i] = (byte) Integer.parseInt(parts[i], 16);
            }
        } catch (Exception e) { return null; }
        boolean zero = true;
        for (byte b : out) if (b != 0) zero = false;
        return zero ? null : out;
    }
    public static String normalizeMac(String mac) {
        byte[] a = parseMac(mac);
        if (a == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format("%02x", a[i] & 0xFF));
        }
        return sb.toString();
    }
    private static final Pattern MAC_RE =
            Pattern.compile("(?i)\\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b");
    /** First plausible MAC in arbitrary text (device-info XML/JSON, ip link). */
    public static String findMac(String text) {
        if (text == null) return "";
        Matcher m = MAC_RE.matcher(text);
        while (m.find()) {
            String mac = normalizeMac(m.group());
            if (!mac.isEmpty() && !mac.equals("ff:ff:ff:ff:ff:ff")) return mac;
        }
        return "";
    }
    /** Prefer a named field's MAC (wifi-mac / ethernet-mac / macAddress). */
    public static String findMacField(String text, String... fields) {
        if (text == null) return "";
        for (String f : fields) {
            Matcher m = Pattern.compile("(?i)" + Pattern.quote(f)
                    + "[^0-9a-f]{0,24}(([0-9a-f]{2}[:-]){5}[0-9a-f]{2})")
                    .matcher(text);
            if (m.find()) {
                String mac = normalizeMac(m.group(1));
                if (!mac.isEmpty()) return mac;
            }
        }
        return findMac(text);
    }
}
