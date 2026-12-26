package com.tookus.irremote;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.ConsumerIrManager;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Headless command engine for home-screen widgets: the same blocking
 *  IR / smart-light / Smart-TV senders MainActivity uses, without any
 *  UI, so a widget tap works without opening the app. Short-lived:
 *  created per tap, no wakelocks, no service, nothing periodic.
 *  Sender bodies below are extracted verbatim from MainActivity
 *  (v5.6) with UI calls (toast/bg/onUi) adapted to throw/return. */
final class CcEngine {
    final Context ctx;
    final SharedPreferences prefs;
    final ConsumerIrManager ir;
    final UsbManager usbManager;
    final Map<String, Long> cloudLastCmd = new HashMap<>();
    /** Which transport carried the last command ("LAN"/"IR"...),
     *  for the widget route toast (v7.16). */
    String lastRoute = "";

    CcEngine(Context c) {
        ctx = c.getApplicationContext();
        prefs = ctx.getSharedPreferences("remotes", Context.MODE_PRIVATE);
        ir = (ConsumerIrManager) ctx.getSystemService(Context.CONSUMER_IR_SERVICE);
        usbManager = (UsbManager) ctx.getSystemService(Context.USB_SERVICE);
    }

    // ---------- cached local state (render path: prefs only) ----------
    List<JSONObject> saved() { return list("saved"); }
    List<JSONObject> lights() { return list("lights"); }
    List<JSONObject> rooms() { return list("rooms"); }
    private List<JSONObject> list(String key) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(o);
            }
        } catch (Exception ignored) {}
        return out;
    }
    JSONObject deviceByKey(String memberKey) {
        if (memberKey == null || !memberKey.startsWith("dev:")) return null;
        String id = memberKey.substring(4);
        for (JSONObject r : saved()) if (id.equals(r.optString("ccId"))) return r;
        return null;
    }
    JSONObject lightByKey(String memberKey) {
        if (memberKey == null || !memberKey.startsWith("light:")) return null;
        String id = memberKey.substring(6);
        for (JSONObject r : lights()) if (id.equals(r.optString("ccId"))) return r;
        return null;
    }
    JSONObject roomById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (JSONObject r : rooms()) if (id.equals(r.optString("id"))) return r;
        return null;
    }
    static List<String> roomMembers(JSONObject room) {
        List<String> out = new ArrayList<>();
        JSONArray arr = room == null ? null : room.optJSONArray("members");
        if (arr != null) for (int i = 0; i < arr.length(); i++) out.add(arr.optString(i));
        return RoomsProtocol.cleanMembers(out);
    }
    private void persistList(String key, List<JSONObject> items) {
        JSONArray arr = new JSONArray();
        for (JSONObject o : items) arr.put(o);
        prefs.edit().putString(key, arr.toString()).apply();
    }

    /** Shown on/off from cached state; null = unknown (IR devices). */
    Boolean cachedOn(String memberKey) {
        JSONObject light = lightByKey(memberKey);
        if (light != null) return light.optBoolean("on");
        JSONObject dev = deviceByKey(memberKey);
        if (dev != null && linkedSmartOf(dev) != null)
            return linkedSmartOf(dev).optBoolean("on", true);
        if (dev != null && "Smart TV".equals(dev.optString("type"))) {
            JSONObject smart = dev.optJSONObject("smart");
            if (smart != null) return smart.optBoolean("on", true);
        }
        return null;
    }

    // ---------- execute (blocking; call off the main thread) ----------
    /** action: power|volup|voldown|mute|playpause|chup|chdown|input|
     *  home|back|ok|bright25|bright50|bright100|stream:<serviceId> */
    void execute(String memberKey, String action) throws Exception {
        JSONObject light = lightByKey(memberKey);
        if (light != null) { executeLight(light, action); return; }
        JSONObject dev = deviceByKey(memberKey);
        if (dev == null) throw new Exception("device was deleted — reconfigure the widget");
        if ("Smart TV".equals(dev.optString("type"))) executeSmartTv(dev, action);
        else executeIr(dev, action);
    }

    private void executeLight(JSONObject r, String action) throws Exception {
        int bri = Math.max(1, r.optInt("brightness", 100));
        switch (action) {
            case "power": {
                boolean target = !r.optBoolean("on");
                smartSendBlocking(r, "power", target ? 1 : 0, 0, 0, bri);
                r.put("on", target); persistLightsWith(r);
                break;
            }
            case "bright25": case "bright50": case "bright100": {
                int pct = Integer.parseInt(action.substring(6));
                smartSendBlocking(r, "brightness", pct, 0, 0, pct);
                if (!r.optBoolean("on")) smartSendBlocking(r, "power", 1, 0, 0, pct);
                r.put("brightness", pct); r.put("on", true); persistLightsWith(r);
                break;
            }
            default: throw new Exception("lights don't do " + action);
        }
    }
    private void persistLightsWith(JSONObject changed) {
        List<JSONObject> all = lights();
        for (int i = 0; i < all.size(); i++)
            if (changed.optString("ccId").equals(all.get(i).optString("ccId")))
                all.set(i, changed);
        persistList("lights", all);
    }

    private void executeSmartTv(JSONObject dev, String action) throws Exception {
        JSONObject smart = dev.optJSONObject("smart");
        if (smart == null) throw new Exception("TV not linked yet — open the app to link it");
        if (action.equals("power")) {
            Integer fst = probeSmartOn(smart);
            boolean assumedOn = fst != null && fst == 1;
            try {
                smartTvPowerBlocking(smart, assumedOn);
            } catch (Exception e) {
                // v7.14: network power failed -> IR Power blast.
                JSONObject ir = irRemoteForSmartTv(dev);
                if (ir == null) throw e;
                appendPowerLog(smart, "Network power "
                        + (assumedOn ? "OFF" : "ON") + " failed ("
                        + e.getMessage() + ") -> IR fallback blast");
                irBlast(ir, "Power");
                lastRoute = "IR (LAN didn't answer)";
                return;
            }
            lastRoute = "LAN";
            smart.put("on", !assumedOn);
            List<JSONObject> all = saved();
            for (int i = 0; i < all.size(); i++)
                if (dev.optString("ccId").equals(all.get(i).optString("ccId")))
                    all.set(i, dev);
            persistList("saved", all);
            return;
        }
        if (action.startsWith("stream:")) {
            String id = action.substring(7);
            for (StreamingProtocol.Service svc : StreamingProtocol.SERVICES)
                if (svc.key.equals(id)) { launchServiceBlocking(smart, svc, null); return; }
            throw new Exception("unknown streaming service");
        }
        String key = action.equals("playpause") ? "play" : action;
        try {
            smartTvKeyBlocking(smart, key);
            lastRoute = "LAN";
        } catch (Exception e) {
            // v7.14: network failed -> IR fallback via reverse link.
            JSONObject ir = irRemoteForSmartTv(dev);
            String fn = SmartTvProtocol.networkActionToIrFunction(key);
            if (ir == null || fn == null) throw e;
            try { irBlast(ir, fn); }
            catch (Exception irErr) {
                if ("Play".equals(fn)) irBlast(ir, "Pause");
                else throw e;
            }
            lastRoute = "IR (LAN didn't answer)";
        }
    }
    /** IR remote linked TO this Smart TV (reverse link), or null. */
    JSONObject irRemoteForSmartTv(JSONObject smartDev) {
        JSONObject smart = smartDev.optJSONObject("smart");
        for (JSONObject d : saved()) {
            if ("Smart TV".equals(d.optString("type"))) continue;
            JSONObject nl = d.optJSONObject("netLink");
            if (nl != null && "dev".equals(nl.optString("kind"))
                    && nl.optString("ccId")
                            .equals(smartDev.optString("ccId")))
                return d;
            JSONObject ls = linkedSmartOf(d);
            if (ls != null && smart != null
                    && !ls.optString("ip").isEmpty()
                    && ls.optString("ip").equals(smart.optString("ip"))
                    && ls.optString("platform")
                            .equals(smart.optString("platform")))
                return d;
        }
        return null;
    }

    /** Smart object for an IR device's network link, or null. */
    JSONObject linkedSmartOf(JSONObject dev) {
        JSONObject nl = dev.optJSONObject("netLink");
        if (nl != null && "dev".equals(nl.optString("kind"))) {
            for (JSONObject d : saved())
                if (nl.optString("ccId").equals(d.optString("ccId"))
                        && d.optJSONObject("smart") != null)
                    return d.optJSONObject("smart");
            if (!nl.optString("ip").isEmpty()) {
                try {
                    JSONObject sm = new JSONObject();
                    sm.put("id", nl.optString("smartId"));
                    sm.put("platform", nl.optString("platform"));
                    sm.put("ip", nl.optString("ip"));
                    sm.put("mac", nl.optString("mac"));
                    return sm;
                } catch (Exception ignored) {}
            }
        }
        JSONObject sm = dev.optJSONObject("smart");
        return sm != null && !sm.optString("ip").isEmpty() ? sm : null;
    }
    private void executeIr(JSONObject dev, String action) throws Exception {
        // Linked IR TV widget power: network first (works from
        // another room), IR blast only if the network fails.
        if ("power".equals(action)) {
            JSONObject nl = dev.optJSONObject("netLink");
            if (nl != null && "light".equals(nl.optString("kind"))) {
                for (JSONObject lt : lights())
                    if (nl.optString("ccId").equals(lt.optString("ccId"))) {
                        executeLight(lt, "power"); return;
                    }
            }
            JSONObject smart = linkedSmartOf(dev);
            if (smart != null) {
                Integer fst = probeSmartOn(smart);
                boolean assumedOn = fst != null && fst == 1;
                try {
                    smartTvPowerBlocking(smart, assumedOn);
                    lastRoute = "LAN";
                    smart.put("on", !assumedOn);
                    return;
                } catch (Exception e) {
                    // IR only after network attempts are logged (v7.12).
                    appendPowerLog(smart, "Network power "
                            + (assumedOn ? "OFF" : "ON") + " failed ("
                            + e.getMessage() + ") -> IR fallback blast");
                }
            }
        }
        String fn;
        switch (action) {
            case "power": fn = "Power"; break;
            case "volup": fn = "Vol+"; break;
            case "voldown": fn = "Vol-"; break;
            case "mute": fn = "Mute"; break;
            case "chup": fn = "Ch+"; break;
            case "chdown": fn = "Ch-"; break;
            case "input": fn = "Input"; break;
            case "home": fn = "Home"; break;
            case "back": fn = "Back"; break;
            case "ok": fn = "OK"; break;
            case "playpause":
                fn = hasFunction(dev, "Play") ? "Play" : "Pause"; break;
            default: throw new Exception("no widget action " + action);
        }
        // LAN first (v7.16): known Smart TV linked to this IR
        // device + a LAN key for the function -> network carries
        // it, IR only if LAN fails. Power already went LAN-first
        // above (and only reaches here after LAN power failed).
        JSONObject smart = "power".equals(action) ? null
                : linkedSmartOf(dev);
        String netAction = smart == null
                || smart.optString("ip").isEmpty() ? null
                : SmartTvProtocol.lanAction(
                        smart.optString("platform"), fn);
        if (netAction != null) {
            try {
                smartTvKeyBlocking(smart, netAction);
                lastRoute = "LAN";
                return;
            } catch (Exception lanErr) {
                try {
                    irBlast(dev, fn);
                    lastRoute = "IR (LAN didn't answer)";
                    return;
                } catch (Exception irErr) {
                    throw new Exception(fn + " failed over LAN ("
                            + lanErr.getMessage() + ") and IR ("
                            + irErr.getMessage() + ")");
                }
            }
        }
        irBlast(dev, fn);
        lastRoute = smart != null ? "IR (no LAN key)" : "IR";
    }

    /** Room power: explicit target state (v7.12). Room OFF always
     *  runs the verified off path for Smart/linked TVs -- cached
     *  "off" can be a PowerOn blank-panel set, and a toggle would
     *  wake it. Pure IR toggles only when assumed state differs. */
    void roomPower(String roomId, boolean turnOn) throws Exception {
        JSONObject room = roomById(roomId);
        if (room == null) throw new Exception("room was deleted — reconfigure the widget");
        Exception last = null;
        for (String member : roomMembers(room)) {
            try {
                Boolean on = cachedOn(member);
                if (turnOn && on != null && on) continue;
                executePowerTarget(member, turnOn);
                Thread.sleep(350);
            } catch (Exception e) { last = e; }
        }
        if (last != null) throw last;
    }
    void executePowerTarget(String memberKey, boolean turnOn)
            throws Exception {
        JSONObject light = lightByKey(memberKey);
        if (light != null) {
            if (light.optBoolean("on") != turnOn) executeLight(light, "power");
            return;
        }
        JSONObject dev = deviceByKey(memberKey);
        if (dev == null)
            throw new Exception("device was deleted — reconfigure the widget");
        if ("Smart TV".equals(dev.optString("type"))) {
            JSONObject smart = dev.optJSONObject("smart");
            if (smart == null)
                throw new Exception("TV not linked yet — open the app to link it");
            try {
                smartTvPowerBlocking(smart, !turnOn);
            } catch (Exception e) {
                // v7.14: network power failed -> IR Power blast.
                JSONObject ir = irRemoteForSmartTv(dev);
                if (ir == null) throw e;
                appendPowerLog(smart, "Network power "
                        + (turnOn ? "ON" : "OFF") + " failed ("
                        + e.getMessage() + ") -> IR fallback blast");
                irBlast(ir, "Power");
                lastRoute = "IR (LAN didn't answer)";
                return;
            }
            lastRoute = "LAN";
            try { smart.put("on", turnOn); } catch (Exception ignored) {}
            List<JSONObject> all = saved();
            for (int i = 0; i < all.size(); i++)
                if (dev.optString("ccId").equals(all.get(i).optString("ccId")))
                    all.set(i, dev);
            persistList("saved", all);
            return;
        }
        JSONObject nl = dev.optJSONObject("netLink");
        if (nl != null && "light".equals(nl.optString("kind"))) {
            for (JSONObject lt : lights())
                if (nl.optString("ccId").equals(lt.optString("ccId"))) {
                    if (lt.optBoolean("on") != turnOn)
                        executeLight(lt, "power");
                    return;
                }
        }
        JSONObject smart = linkedSmartOf(dev);
        if (smart != null) {
            try {
                smartTvPowerBlocking(smart, !turnOn);
                lastRoute = "LAN";
                try { smart.put("on", turnOn); } catch (Exception ignored) {}
                return;
            } catch (Exception e) {
                // IR only after the network attempts are logged (v7.12).
                appendPowerLog(smart, "Network power "
                        + (turnOn ? "ON" : "OFF") + " failed (" + e.getMessage()
                        + ") -> IR fallback blast");
            }
            irBlast(dev, "Power");
            lastRoute = "IR (LAN didn't answer)";
            return;
        }
        boolean assumed = prefs.getBoolean("widget_state_" + memberKey, false);
        if (assumed != turnOn) {
            irBlast(dev, "Power");
            prefs.edit().putBoolean("widget_state_" + memberKey, turnOn).apply();
        }
    }
    void irBlast(JSONObject dev, String fn) throws Exception {
        JSONArray code = findButton(dev, fn);
        if (code == null) throw new Exception("No " + fn + " code in this remote");
        IrEncoder.Signal sig;
        if ("RAW".equals(code.optString(0))) {
            JSONArray d = code.getJSONArray(2); int[] data = new int[d.length()];
            for (int i = 0; i < d.length(); i++) data[i] = d.getInt(i);
            sig = IrEncoder.raw(code.optInt(1, 38000), data);
        } else {
            sig = IrEncoder.encode(code.optString(0), code.optLong(1), code.optLong(2));
        }
        if (sig == null) throw new Exception("Unsupported code format");
        // v7.28 carrier-variant code sets carry carrierHz on the remote.
        sig = IrEncoder.withCarrier(sig, dev.optInt("carrierHz", 0));
        transmitAny(sig);
    }

    boolean hasIr() { try { return ir != null && ir.hasIrEmitter(); } catch (Exception e) { return false; } }



    static String norm(String s) { return s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", ""); }
    static final Map<String, String[]> ALIASES = new LinkedHashMap<>();
    static {
        ALIASES.put("Power", new String[]{"power", "powertoggle", "onoff", "poweronoff", "standby", "onstandby", "powa", "poweron"});
        ALIASES.put("Vol+", new String[]{"volup", "volumeup", "vol", "volume", "up"}); // up only as fallback handled below
        ALIASES.put("Vol-", new String[]{"voldn", "voldown", "volumedown", "vdown", "down"});
        ALIASES.put("Mute", new String[]{"mute"});
        ALIASES.put("Input", new String[]{"input", "source", "tvvideo", "inputsource"});
        ALIASES.put("Ch+", new String[]{"chnext", "chup", "channelup", "progup", "prup"});
        ALIASES.put("Ch-", new String[]{"chprev", "chdn", "chdown", "channeldown", "progdown", "prdown"});
        ALIASES.put("Up", new String[]{"up", "directionup", "navup", "arrowup", "cursorup"});
        ALIASES.put("Down", new String[]{"down", "directiondown", "navdn", "navdown", "arrowdown", "cursordown"});
        ALIASES.put("Left", new String[]{"left", "directionleft", "navleft", "arrowleft"});
        ALIASES.put("Right", new String[]{"right", "directionright", "navright", "arrowright"});
        ALIASES.put("OK", new String[]{"ok", "enter", "select", "confirm"});
        ALIASES.put("Back", new String[]{"back", "return", "exit", "prev"});
        ALIASES.put("Menu", new String[]{"menu", "setup", "settings", "home"});
        ALIASES.put("Home", new String[]{"home", "menu"});
        ALIASES.put("Play", new String[]{"play", "playpause"});
        ALIASES.put("Pause", new String[]{"pause", "playpause"});
        ALIASES.put("Stop", new String[]{"stop"});
        ALIASES.put("Next", new String[]{"next", "skipnext", "ff", "fastforward"});
        ALIASES.put("Prev", new String[]{"prev", "previous", "skipprev", "rew", "rewind"});
        ALIASES.put("Bass+", new String[]{"bassup", "bass", "subwooferup", "subup", "swup"});
        ALIASES.put("Bass-", new String[]{"bassdn", "bassdown", "subwooferdown", "subdown", "swdown"});
        ALIASES.put("Treble+", new String[]{"trebleup", "treble"});
        ALIASES.put("Treble-", new String[]{"trebledn", "trebledown"});
        ALIASES.put("Temp+", new String[]{"temp", "tempup", "temperatureup", "up"});
        ALIASES.put("Temp-", new String[]{"temp", "tempdn", "tempdown", "temperaturedown", "down"});
        ALIASES.put("Mode", new String[]{"mode"});
        ALIASES.put("Fan Speed", new String[]{"fan", "fanspeed", "windspeed", "speed"});
        ALIASES.put("Swing", new String[]{"swing", "oscillate", "udwindmode", "lrwindmode"});
        ALIASES.put("Timer", new String[]{"timer", "sleep"});
        ALIASES.put("Speed", new String[]{"speed", "fanspeed", "windspeed"});
        ALIASES.put("Oscillate", new String[]{"oscillate", "swing", "rotate"});
        ALIASES.put("EQ", new String[]{"eq", "soundmode", "sound", "audio", "surround"});
        ALIASES.put("Info", new String[]{"info", "display"});
        ALIASES.put("Guide", new String[]{"guide", "epg"});
    }
    JSONArray findButton(JSONObject remote, String function) {
        JSONObject btns = remote.optJSONObject("buttons");
        if (btns == null) return null;
        // exact-ish normalized match on function name first
        String want = norm(function);
        Iterator<String> it = btns.keys();
        while (it.hasNext()) { String k = it.next(); if (norm(k).equals(want)) return btns.optJSONArray(k); }
        if (function.length() == 1
                && Character.isDigit(function.charAt(0))) {
            String[] digitNames = {function, "digit" + function,
                    "num" + function, "key" + function};
            for (String dn : digitNames) {
                it = btns.keys();
                while (it.hasNext()) { String k = it.next();
                    if (norm(k).equals(dn)) return btns.optJSONArray(k); }
            }
        }
        String[] aliases = ALIASES.get(function);
        if (aliases != null) for (String a : aliases) {
            // for Vol+/Temp+ the bare "up"/"temp" alias is ambiguous; only accept if no real Vol code exists (handled by order)
            it = btns.keys();
            while (it.hasNext()) { String k = it.next(); if (norm(k).equals(a)) {
                if ((function.equals("Vol+") || function.equals("Vol-")) && (a.equals("up") || a.equals("down"))
                        && hasAny(btns, "volup", "voldn", "volumeup", "volumedown")) continue;
                return btns.optJSONArray(k);
            } }
        }
        // contains match
        it = btns.keys();
        while (it.hasNext()) { String k = it.next(); if (norm(k).contains(want) && want.length() > 2) return btns.optJSONArray(k); }
        return null;
    }
    boolean hasAny(JSONObject btns, String... names) {
        Iterator<String> it = btns.keys();
        while (it.hasNext()) { String nk = norm(it.next()); for (String n : names) if (nk.equals(n)) return true; }
        return false;
    }
    boolean hasFunction(JSONObject r, String f) { return findButton(r, f) != null; }

    void transmitCompat(IrEncoder.Signal sig) throws Exception {
        int carrier = sig.carrierHz > 0 ? sig.carrierHz : 38000;
        try {
            ConsumerIrManager.CarrierFrequencyRange[] ranges = ir.getCarrierFrequencies();
            if (ranges != null && ranges.length > 0) {
                boolean ok = false; int best = carrier; long bestDist = Long.MAX_VALUE;
                for (ConsumerIrManager.CarrierFrequencyRange r : ranges) {
                    if (carrier >= r.getMinFrequency() && carrier <= r.getMaxFrequency()) { ok = true; break; }
                    int cand = carrier < r.getMinFrequency() ? r.getMinFrequency() : r.getMaxFrequency();
                    long d = Math.abs((long) cand - carrier);
                    if (d < bestDist) { bestDist = d; best = cand; }
                }
                if (!ok) carrier = best;
            }
        } catch (Exception ignored) {}
        int[] pattern = sig.pattern;
        long total = 0; for (int v : pattern) total += v;
        if (total > 1900000L) { // trim trailing repeats to fit API limit
            int n = 0; long acc = 0;
            while (n < pattern.length && acc + pattern[n] <= 1900000L) { acc += pattern[n]; n++; }
            if (n > 0 && n % 2 == 0) n--; // end on a mark
            int[] trimmed = new int[Math.max(n, 1)];
            System.arraycopy(pattern, 0, trimmed, 0, trimmed.length);
            pattern = trimmed;
        }
        try { ir.transmit(carrier, pattern); }
        catch (Exception e1) {
            if (carrier != 38000) ir.transmit(38000, pattern); // manufacturer quirk fallback
            else throw e1;
        }
    }

    synchronized javax.crypto.SecretKey secretKey() throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 23)
            throw new Exception("AndroidKeyStore AES needs API 23");
        java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias("cc_secret")) {
            javax.crypto.SecretKey existing =
                    (javax.crypto.SecretKey) ks.getKey("cc_secret", null);
            if (existing != null) return existing;
        }
        javax.crypto.KeyGenerator kg = javax.crypto.KeyGenerator.getInstance(
                android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new android.security.keystore.KeyGenParameterSpec.Builder("cc_secret",
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return kg.generateKey();
    }
    void storeSecret(String prefKey, String value) {
        if (Build.VERSION.SDK_INT < 23) { // no AndroidKeyStore AES pre-23
            prefs.edit().putString(prefKey, "plain:" + value).commit();
            return;
        }
        try {
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, secretKey());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
            // commit(), not apply(): the ADB identity must survive an immediate kill
            prefs.edit().putString(prefKey, "v1:" + Base64.encodeToString(iv, Base64.NO_WRAP)
                    + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)).commit();
        } catch (Exception e) {
            prefs.edit().putString(prefKey, "plain:" + value).commit(); // last-resort fallback
        }
    }
    String loadSecret(String prefKey) {
        String stored = prefs.getString(prefKey, "");
        if (stored.startsWith("plain:")) return stored.substring(6);
        if (!stored.startsWith("v1:") || Build.VERSION.SDK_INT < 23) return "";
        try {
            String[] parts = stored.split(":");
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            javax.crypto.SecretKey key = (javax.crypto.SecretKey) ks.getKey("cc_secret", null);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, key,
                    new javax.crypto.spec.GCMParameterSpec(128, Base64.decode(parts[1], Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(parts[2], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    // ---------- low-level networking ----------
    static final class HttpRes { int code; String body = ""; }
    HttpRes http(String method, String url, String body, Map<String, String> headers) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            Compat.enableTls12(conn);
            conn.setRequestMethod(method);
            conn.setConnectTimeout(6000); conn.setReadTimeout(8000);
            conn.setRequestProperty("Content-Type", "application/json");
            if (headers != null) for (Map.Entry<String, String> e : headers.entrySet())
                conn.setRequestProperty(e.getKey(), e.getValue());
            if (body != null) {
                conn.setDoOutput(true);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            HttpRes res = new HttpRes();
            res.code = conn.getResponseCode();
            try (InputStream in = res.code >= 400 ? conn.getErrorStream() : conn.getInputStream()) {
                if (in != null) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    res.body = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                }
            }
            return res;
        } finally {
            conn.disconnect();
        }
    }
    void udpSend(String ip, int port, byte[] data) throws Exception {
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setBroadcast(true);
            sock.send(new DatagramPacket(data, data.length, InetAddress.getByName(ip), port));
        }
    }
    /** Fast-timeout HTTP for wake probes/keys (sleeping TV must not
     *  stall a widget tap for the normal 6-8s timeouts). */
    HttpRes httpFast(String method, String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            Compat.enableTls12(conn);
            conn.setRequestMethod(method);
            conn.setConnectTimeout(1500); conn.setReadTimeout(2000);
            if ("POST".equals(method)) {
                conn.setDoOutput(true);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(new byte[0]);
                }
            }
            HttpRes res = new HttpRes();
            res.code = conn.getResponseCode();
            try (InputStream in = res.code >= 400 ? conn.getErrorStream()
                    : conn.getInputStream()) {
                if (in != null) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    res.body = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                }
            }
            return res;
        } finally {
            conn.disconnect();
        }
    }
    static String xmlTag(String xml, String tag) {
        if (xml == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "<" + tag + ">([^<]*)</" + tag + ">").matcher(xml);
        return m.find() ? m.group(1).trim() : "";
    }

    void smartSendBlocking(JSONObject r, String action, int v1, int v2, int v3, int bri) throws Exception {
        String brand = r.optString("brand"), ip = r.optString("ip");
        switch (brand) {
            case "Govee": goveeSend(r, action, v1, v2, v3); break;
            case "WiZ": {
                String msg = action.equals("power") ? SmartLightProtocol.wizPower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.wizBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.wizColor(v1, v2, v3, bri)
                        : SmartLightProtocol.wizKelvin(v1, bri);
                udpSend(ip, SmartLightProtocol.WIZ_PORT, msg.getBytes(StandardCharsets.UTF_8));
                break; }
            case "Yeelight": {
                String msg = action.equals("power") ? SmartLightProtocol.yeelightPower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.yeelightBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.yeelightColor(v1, v2, v3)
                        : SmartLightProtocol.yeelightKelvin(v1);
                yeelightTcp(ip, msg, false);
                break; }
            case "Philips Hue": {
                String body = action.equals("power") ? SmartLightProtocol.huePower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.hueBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.hueColor(v1, v2, v3, bri)
                        : SmartLightProtocol.hueKelvin(v1, bri);
                HttpRes res = http("PUT", "http://" + ip + "/api/" + r.optString("token")
                        + "/lights/" + r.optString("hueId") + "/state", body, null);
                if (res.code >= 400 || res.body.contains("\"error\""))
                    throw new Exception("Hue bridge rejected command");
                break; }
            case "Nanoleaf": {
                String body = action.equals("power") ? SmartLightProtocol.nanoleafPower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.nanoleafBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.nanoleafColor(v1, v2, v3)
                        : SmartLightProtocol.nanoleafKelvin(v1);
                HttpRes res = http("PUT", "http://" + ip + ":" + SmartLightProtocol.NANOLEAF_PORT
                        + "/api/v1/" + r.optString("token") + "/state", body, null);
                if (res.code >= 400) throw new Exception("Nanoleaf rejected command (" + res.code + ")");
                break; }
            case "LIFX": {
                byte[] target = SmartLightProtocol.hexToBytes(r.optString("deviceId"));
                byte[] pkt = action.equals("power") ? SmartLightProtocol.lifxPower(target, v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.lifxBrightness(target, v1,
                                r.optInt("r", 255), r.optInt("g", 255), r.optInt("b", 255))
                        : action.equals("color") ? SmartLightProtocol.lifxColor(target, v1, v2, v3, bri)
                        : SmartLightProtocol.lifxKelvin(target, v1, bri);
                udpSend(ip, SmartLightProtocol.LIFX_PORT, pkt);
                break; }
            case "Razer Chroma": razerSend(r, action, v1, v2, v3, bri); break;
            case "Kasa":
                udpSend(ip, BulbProtocol.KASA_PORT,
                        BulbProtocol.kasaEncrypt(BulbProtocol
                                .kasaCommand(action, v1, v2, v3, bri)));
                break;
            case "Shelly": {
                HttpRes res = http("GET", "http://" + ip
                        + BulbProtocol.shellyGen2Path(action, v1, v2, v3, bri),
                        null, null);
                if (res.code >= 400)
                    http("GET", "http://" + ip + BulbProtocol
                            .shellyGen1Path(action, v1, v2, v3, bri),
                            null, null);
                break; }
            case "WLED":
                http("POST", "http://" + ip + "/json/state",
                        BulbProtocol.wledBody(action, v1, v2, v3, bri), null);
                break;
            case "MagicHome": {
                byte[] frame = action.equals("power")
                        ? BulbProtocol.magicPower(v1 == 1)
                        : BulbProtocol.magicColor(action, v1, v2, v3, bri);
                try (java.net.Socket sock = new java.net.Socket()) {
                    sock.connect(new InetSocketAddress(ip,
                            BulbProtocol.MAGIC_TCP_PORT), 3000);
                    java.io.OutputStream os = sock.getOutputStream();
                    os.write(frame); os.flush();
                }
                break; }
            case "Elgato":
                http("PUT", "http://" + ip + ":" + BulbProtocol.ELGATO_PORT
                        + "/elgato/lights",
                        BulbProtocol.elgatoBody(action, v1, v2, v3, bri), null);
                break;
            case "Tasmota":
                http("GET", "http://" + ip
                        + BulbProtocol.tasmotaPath(action, v1, v2, v3, bri),
                        null, null);
                break;
            default: throw new Exception("unknown brand");
        }
    }
    String yeelightTcp(String ip, String msg, boolean readReply) throws Exception {
        try (java.net.Socket sock = new java.net.Socket()) {
            sock.connect(new InetSocketAddress(ip, SmartLightProtocol.YEELIGHT_PORT), 5000);
            sock.setSoTimeout(5000);
            OutputStream os = sock.getOutputStream();
            os.write(msg.getBytes(StandardCharsets.UTF_8)); os.flush();
            if (!readReply) return "";
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    sock.getInputStream(), StandardCharsets.UTF_8));
            String line = br.readLine();
            return line == null ? "" : line;
        }
    }
    // Govee: LAN first when we have an IP, else cloud with API key.
    void goveeSend(JSONObject r, String action, int v1, int v2, int v3) throws Exception {
        String ip = r.optString("ip");
        if (!ip.isEmpty()) {
            if (GoveeProtocol.knownLanSegments(r.optString("sku")) > 0
                    && (action.equals("color") || action.equals("kelvin")))
                udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                        GoveeProtocol.lanRazerDisable().getBytes(StandardCharsets.UTF_8));
            String msg = action.equals("power") ? GoveeProtocol.lanTurn(v1 == 1)
                    : action.equals("brightness") ? GoveeProtocol.lanBrightness(v1)
                    : action.equals("color") ? GoveeProtocol.lanColor(v1, v2, v3)
                    : GoveeProtocol.lanKelvin(v1);
            udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT, msg.getBytes(StandardCharsets.UTF_8));
            return;
        }
        String key = loadSecret("govee_api_key");
        if (key.isEmpty()) throw new Exception("no LAN IP and no Govee API key saved");
        String sku = r.optString("sku"), dev = r.optString("deviceId");
        String req = String.valueOf(System.currentTimeMillis());
        String body = action.equals("power") ? GoveeProtocol.cloudPower(sku, dev, v1 == 1, req)
                : action.equals("brightness") ? GoveeProtocol.cloudBrightness(sku, dev, v1, req)
                : action.equals("color") ? GoveeProtocol.cloudColor(sku, dev, v1, v2, v3, req)
                : GoveeProtocol.cloudKelvin(sku, dev, v1, req);
        // Throttle cloud: Govee rate-limits per device; coalesce by spacing.
        synchronized (cloudLastCmd) {
            long wait = 650 - (System.currentTimeMillis() - Compat.getOrDefault(cloudLastCmd, dev, 0L));
            if (wait > 0) Thread.sleep(wait);
            cloudLastCmd.put(dev, System.currentTimeMillis());
        }
        Map<String, String> h = new HashMap<>(); h.put("Govee-API-Key", key);
        HttpRes res = http("POST", GoveeProtocol.CLOUD_BASE + "/router/api/v1/device/control", body, h);
        if (res.code == 429) throw new Exception("Govee cloud rate limit — wait a moment");
        if (res.code >= 400) throw new Exception("Govee cloud error " + res.code);
    }
    // Razer: Chroma SDK REST server runs on the PC (Synapse). Session is
    // created on demand and cached in prefs; heartbeat before each command.
    void razerSend(JSONObject r, String action, int v1, int v2, int v3, int bri) throws Exception {
        String pcIp = r.optString("ip");
        String uri = prefs.getString("razer_uri_" + pcIp, "");
        if (uri.isEmpty() || !razerHeartbeat(uri)) {
            HttpRes res = http("POST", "http://" + pcIp + ":" + SmartLightProtocol.RAZER_PORT
                    + "/razer/chromasdk", SmartLightProtocol.razerRegisterBody(), null);
            uri = SmartLightProtocol.parseRazerSessionUri(res.body, pcIp);
            if (uri.isEmpty()) throw new Exception("Chroma SDK not reachable — is Synapse running on the PC?");
            prefs.edit().putString("razer_uri_" + pcIp, uri).apply();
        }
        String body;
        if (action.equals("power") && v1 == 0) body = SmartLightProtocol.razerNone();
        else if (action.equals("color")) body = SmartLightProtocol.razerStatic(v1, v2, v3);
        else if (action.equals("kelvin")) {
            int[] rgb = SmartLightProtocol.kelvinToRgb(v1);
            body = SmartLightProtocol.razerStatic(rgb[0], rgb[1], rgb[2]);
        } else { // power on / brightness: scale last color
            float f = (action.equals("brightness") ? v1 : bri) / 100f;
            body = SmartLightProtocol.razerStatic(
                    Math.round(r.optInt("r", 255) * f), Math.round(r.optInt("g", 180) * f),
                    Math.round(r.optInt("b", 90) * f));
        }
        Exception last = null;
        for (String dev : SmartLightProtocol.RAZER_DEVICES) {
            try {
                HttpRes res = http("PUT", uri + "/" + dev, body, null);
                if (res.code >= 400) last = new Exception("Chroma rejected " + dev);
            } catch (Exception e) { last = e; }
        }
        if (last != null && body.contains("STATIC")) { /* some device kinds absent is normal */ }
    }
    boolean razerHeartbeat(String uri) {
        try { return http("PUT", uri + "/heartbeat", "{}", null).code < 400; }
        catch (Exception e) { return false; }
    }

    // State fetch; callback on UI thread with State (known=false if unreachable).

    UsbDevice findDongle() {
        if (usbManager == null) return null;
        for (UsbDevice d : usbManager.getDeviceList().values())
            if (DongleProtocol.familyOf(d.getVendorId(), d.getProductId()) != DongleProtocol.FAMILY_NONE)
                return d;
        return null;
    }

    /** v7.27: heal a stale/invalid ir_output pref. Stored "usb" on a
     *  phone with a built-in blaster and no dongle plugged in (the
     *  Honor 400 Pro tester bug) resets to Auto so the built-in
     *  emitter is used; explicit USB with a dongle present is kept. */
    String irOutputMode() {
        String raw = prefs.getString("ir_output", "auto");
        boolean builtin = hasIr(), dongle = findDongle() != null;
        if (DongleProtocol.irOutputNeedsMigration(raw, builtin, dongle)) {
            prefs.edit().putString("ir_output", "auto").apply();
            return "auto";
        }
        return DongleProtocol.normalizeIrOutput(raw);
    }
    void transmitAny(IrEncoder.Signal sig) throws Exception {
        String mode = irOutputMode();
        String out = DongleProtocol.resolveIrOutput(mode, hasIr(),
                findDongle() != null, ir != null);
        if (out.equals("audio1") || out.equals("audio2")) {
            transmitAudio(sig, out.equals("audio2")); return;
        }
        if (out.equals("usb")) { transmitUsb(sig); return; }
        if (out.equals("builtin")) {
            try { transmitCompat(sig); return; }
            catch (Exception e) {
                // Auto + hasIrEmitter() false-negative: only now may a
                // plugged-in dongle take over. Never USB while the
                // built-in path works.
                if (mode.equals("auto") && !hasIr() && findDongle() != null) {
                    transmitUsb(sig); return;
                }
                if (!hasIr()) throw new Exception(
                        "No IR blaster found on this phone");
                throw e;
            }
        }
        throw new Exception("No IR blaster or USB dongle found — see Settings, IR output");
    }


    void transmitUsb(IrEncoder.Signal sig) throws Exception {
        UsbDevice dev = findDongle();
        if (dev == null) throw new Exception("No supported USB IR dongle plugged in");
        if (!usbManager.hasPermission(dev))
            throw new Exception("Open Couch Commander once to grant USB permission");
        transmitUsbBlocking(dev, sig);
    }

    void transmitUsbBlocking(UsbDevice dev, IrEncoder.Signal sig) throws Exception {
        int family = DongleProtocol.familyOf(dev.getVendorId(), dev.getProductId());
        UsbInterface iface = null; UsbEndpoint epIn = null, epOut = null;
        for (int i = 0; i < dev.getInterfaceCount() && iface == null; i++) {
            UsbInterface cand = dev.getInterface(i);
            UsbEndpoint in = null, out = null;
            for (int e = 0; e < cand.getEndpointCount(); e++) {
                UsbEndpoint ep = cand.getEndpoint(e);
                if (ep.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
                if (ep.getDirection() == UsbConstants.USB_DIR_IN) in = ep; else out = ep;
            }
            if (in != null && out != null) { iface = cand; epIn = in; epOut = out; }
        }
        if (iface == null) throw new Exception("dongle has no bulk endpoints");
        UsbDeviceConnection conn = usbManager.openDevice(dev);
        if (conn == null) throw new Exception("could not open dongle");
        try {
            if (!conn.claimInterface(iface, true)) throw new Exception("could not claim dongle interface");
            byte[] tmp = new byte[Math.max(64, epIn.getMaxPacketSize())];
            while (conn.bulkTransfer(epIn, tmp, tmp.length, 10) > 0) { }
            List<byte[]> frames;
            if (family == DongleProtocol.FAMILY_TIQIAA) {
                byte[] hs = DongleProtocol.tiqiaaHandshake();
                if (conn.bulkTransfer(epOut, hs, hs.length, 250) <= 0)
                    throw new Exception("dongle handshake failed");
                while (conn.bulkTransfer(epIn, tmp, tmp.length, 20) > 0) { }
                frames = DongleProtocol.tiqiaaFrames(sig.pattern);
            } else {
                byte[] ident = DongleProtocol.elkIdentify();
                if (conn.bulkTransfer(epOut, ident, ident.length, 200) != ident.length)
                    throw new Exception("dongle identify failed");
                int subtype = DongleProtocol.ELK_UNKNOWN;
                long deadline = System.currentTimeMillis() + 600;
                while (System.currentTimeMillis() < deadline && subtype == DongleProtocol.ELK_UNKNOWN) {
                    int n = conn.bulkTransfer(epIn, tmp, tmp.length, 150);
                    if (n > 0) subtype = DongleProtocol.elkSubtype(tmp, n);
                }
                if (subtype == DongleProtocol.ELK_UNKNOWN)
                    throw new Exception("ElkSmart dongle didn't identify itself");
                frames = DongleProtocol.elkFrames(subtype,
                        sig.carrierHz > 0 ? sig.carrierHz : 38000, sig.pattern);
            }
            for (byte[] frame : frames) {
                if (conn.bulkTransfer(epOut, frame, frame.length, 400) <= 0)
                    throw new Exception("dongle write failed");
                if (family == DongleProtocol.FAMILY_ELKSMART) Thread.sleep(2);
            }
            long totalUs = 0; for (int v : sig.pattern) totalUs += Math.max(0, v);
            Thread.sleep(Math.min(2000, totalUs / 1000 + 30));
            while (conn.bulkTransfer(epIn, tmp, tmp.length, 20) > 0) { }
        } finally {
            try { conn.releaseInterface(iface); } catch (Exception ignored) {}
            conn.close();
        }
    }


    void transmitAudio(IrEncoder.Signal sig, boolean antiPhase) throws Exception {
        short[] pcm = DongleProtocol.audioPcm(
                sig.carrierHz > 0 ? sig.carrierHz : 38000, sig.pattern, antiPhase);
        int bufSize = Math.max(AudioTrack.getMinBufferSize(DongleProtocol.AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), pcm.length * 2);
        AudioTrack track;
        if (Build.VERSION.SDK_INT >= 21) {
            track = new AudioTrack(
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    new AudioFormat.Builder()
                            .setSampleRate(DongleProtocol.AUDIO_SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                    bufSize, AudioTrack.MODE_STATIC,
                    AudioManager.AUDIO_SESSION_ID_GENERATE);
        } else {
            track = new AudioTrack(AudioManager.STREAM_MUSIC,
                    DongleProtocol.AUDIO_SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT, bufSize,
                    AudioTrack.MODE_STATIC);
        }
        try {
            track.write(pcm, 0, pcm.length);
            if (Build.VERSION.SDK_INT >= 21) track.setVolume(1.0f);
            else track.setStereoVolume(1.0f, 1.0f);
            track.play();
            Thread.sleep(pcm.length / 2 * 1000L / DongleProtocol.AUDIO_SAMPLE_RATE + 120);
            track.stop();
        } finally { track.release(); }
    }

    byte[][] atvIdentity() throws Exception {
        String combined = loadSecret("atv_remote_identity");
        if (combined.contains(".")) {
            String[] parts = combined.split("\\.", 2);
            return new byte[][]{Base64.decode(parts[0], Base64.NO_WRAP),
                    Base64.decode(parts[1], Base64.NO_WRAP)};
        }
        throw new Exception("TV not code-paired yet -- open Couch Commander "
                + "and pair with TV code first");
    }
    boolean isRemoteTransport(JSONObject smart) {
        return smart != null && "remote".equals(smart.optString("transport"));
    }
    void smartTvKeyBlocking(JSONObject smart, String action) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        switch (platform) {
            case "roku": {
                String key = SmartTvProtocol.rokuKey(action);
                if (key == null) throw new Exception("Roku has no " + action + " key");
                HttpRes res = http("POST", StreamingProtocol.rokuKeyUrl(ip, key), "", null);
                if (res.code >= 400)
                    throw new Exception("Roku rejected it (" + res.code
                            + ") — enable Control by mobile apps");
                break;
            }
            case "samsung": {
                String key = SmartTvProtocol.samsungKey(action);
                if (key == null) throw new Exception("Samsung has no " + action + " key");
                samsungKey(ip, loadSecret("tv_" + smart.optString("id")), key);
                break;
            }
            case "lg": {
                String key = loadSecret("tv_" + smart.optString("id"));
                String uri = SmartTvProtocol.lgSsapUri(action);
                if (uri != null) { lgRequest(ip, key, uri, null); break; }
                String button = SmartTvProtocol.lgPointerButton(action);
                if (button == null) throw new Exception("LG has no " + action + " key");
                lgPointerKey(ip, key, button);
                break;
            }
            default: {
                int code = SmartTvProtocol.adbKeyCode(action);
                if (code < 0) throw new Exception("no keyevent for " + action);
                if (isRemoteTransport(smart)) {
                    byte[][] id = atvIdentity();
                    AtvRemoteClient.sendKey(ip, id[0], id[1], code);
                } else {
                    adbShell(ip, SmartTvProtocol.adbKeyCommand(action));
                }
            }
        }
    }

    /** LG navigation keys ride the pointer-input socket. */
    void lgPointerKey(String ip, String key, String button) throws Exception {
        String resp = lgRequestBody(ip, key,
                "ssap://com.webos.service.networkinput/getPointerInputSocket", null);
        String path = SmartTvProtocol.parseLgPointerPath(resp);
        if (path == null)
            throw new Exception("LG didn't offer a pointer socket — re-pair the TV");
        // socketPath is a full ws:// or wss:// URL on the TV.
        boolean tls = path.startsWith("wss://");
        String rest = path.replaceFirst("^wss?://", "");
        int slash = rest.indexOf('/');
        String hostPort = slash >= 0 ? rest.substring(0, slash) : rest;
        String wsPath = slash >= 0 ? rest.substring(slash) : "/";
        int colon = hostPort.lastIndexOf(':');
        String host = colon > 0 ? hostPort.substring(0, colon) : ip;
        int port = colon > 0 ? Integer.parseInt(hostPort.substring(colon + 1))
                : (tls ? 3001 : 3000);
        try (java.net.Socket sock = wsConnect(host, port, wsPath, tls)) {
            wsSend(sock, SmartTvProtocol.lgPointerMessage(button));
            Thread.sleep(250);
        }
    }

    void smartTvPowerBlocking(JSONObject smart, boolean assumedOn) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        String mac = smart.optString("mac");
        String plan = SmartTvProtocol.powerTogglePlan(platform, assumedOn,
                SmartTvProtocol.parseMac(mac) != null);
        if (plan.equals("off")) {
            switch (platform) {
                case "roku": rokuPowerOffBlocking(smart); break;
                case "samsung":
                    try { smartTvKeyBlocking(smart, "poweroff"); }
                    catch (Exception e) { smartTvKeyBlocking(smart, "power"); }
                    break;
                case "lg": smartTvKeyBlocking(smart, "poweroff"); break;
                default: smartTvKeyBlocking(smart, "poweroff"); break; // ADB SLEEP
            }
            return;
        }
        // Wake: aggressive sequence (v7.8, mirrors MainActivity).
        // One WoL burst + one PowerOn did not wake a Hisense Roku
        // with Fast TV start ON. Rediscover (stale IP), repeated WoL
        // ports 9+7, ECP PowerOn/Home/launch, probe 15s, succeed
        // only on network confirmation.
        if (!wakeTvAggressive(smart))
            throw new Exception("TV didn't confirm wake in 15s");
    }

    /** Persisted power (wake/off) diagnostics, same prefs key
     *  MainActivity's Share power diagnostics reads (v7.12). */
    void powerLog(JSONObject smart, List<String> log, String stage) {
        log.add(stage);
        try {
            prefs.edit().putString("wake_log_" + smart.optString("id")
                    + "@" + smart.optString("ip"),
                    String.join("\n", log)).apply();
        } catch (Exception ignored) {}
    }
    void appendPowerLog(JSONObject smart, String line) {
        String k = "wake_log_" + smart.optString("id") + "@"
                + smart.optString("ip");
        String prev = prefs.getString(k, "");
        try {
            prefs.edit().putString(k, prev.isEmpty() ? line
                    : prev + "\n" + line).apply();
        } catch (Exception ignored) {}
    }
    String rokuActiveParsed(JSONObject smart) {
        String a = smart.optString("lastActiveApp");
        return "(query failed)".equals(a) ? null : a;
    }
    String rokuStateLine(JSONObject smart, Integer st) {
        return (st == null ? "no reply"
                : st == 1 ? "ON (app/screensaver)" : "off/standby/blank")
                + " power-mode=" + smart.optString("lastPowerMode")
                + " active-app=" + (smart.optString("lastActiveApp").isEmpty()
                        ? "(blank/none)" : smart.optString("lastActiveApp"));
    }
    void rokuEcp(JSONObject smart, List<String> log, String what, String key) {
        try {
            HttpRes res = httpFast("POST",
                    StreamingProtocol.rokuKeyUrl(smart.optString("ip"), key));
            powerLog(smart, log, "ECP " + what + " -> HTTP " + res.code
                    + (res.code >= 400 ? " (rejected: check Control by "
                            + "mobile apps = Permissive)" : ""));
        } catch (Exception e) {
            powerLog(smart, log, "ECP " + what + " -> no answer (" + e + ")");
        }
    }
    boolean verifyRokuOff(JSONObject smart, List<String> log,
                          boolean baseReachable, String label) {
        int noReply = 0, stillOn = 0;
        for (int i = 0; i < 3; i++) {
            try { Thread.sleep(900); } catch (Exception ignored) {}
            Integer st = probeSmartOn(smart);
            powerLog(smart, log, "Verify " + label + " #" + (i + 1) + ": "
                    + rokuStateLine(smart, st));
            if (st == null) {
                if (baseReachable && ++noReply >= 2) {
                    powerLog(smart, log, "Off CONFIRMED: TV stopped "
                            + "answering after a reachable baseline");
                    return true;
                }
                continue;
            }
            noReply = 0;
            int cls = SmartTvProtocol.rokuOffState(
                    smart.optString("lastPowerMode"), rokuActiveParsed(smart));
            if (cls == 0) return true;
            if (cls == 1 && ++stillOn >= 2) return false;
        }
        return false;
    }
    /** Verified Roku power OFF (v7.12, mirror of MainActivity):
     *  fresh probe -> keypress/PowerOff -> verify Ready/DisplayOff/
     *  blank -> retry -> Power toggle only if still confirmed
     *  on -> verify. Throws unconfirmed so IR fallback can run,
     *  after every network attempt is logged. */
    void rokuPowerOffBlocking(JSONObject smart) throws Exception {
        List<String> log = new ArrayList<>();
        powerLog(smart, log, "Power OFF start: roku ip="
                + smart.optString("ip"));
        Integer st = probeSmartOn(smart);
        boolean baseReachable = st != null;
        powerLog(smart, log, "Fresh probe: " + rokuStateLine(smart, st));
        if (st == null) {
            rediscoverRoku(smart);
            st = probeSmartOn(smart);
            baseReachable = st != null;
            powerLog(smart, log, "Probe after rediscover: "
                    + rokuStateLine(smart, st));
        }
        for (int attempt = 1; attempt <= 2; attempt++) {
            rokuEcp(smart, log, "keypress/PowerOff (attempt " + attempt + ")",
                    "PowerOff");
            if (verifyRokuOff(smart, log, baseReachable,
                    "after PowerOff #" + attempt)) {
                powerLog(smart, log, "Power OFF CONFIRMED after PowerOff #"
                        + attempt + ": " + rokuStateLine(smart,
                                probeSmartOn(smart)));
                try { smart.put("on", false); } catch (Exception ignored) {}
                return;
            }
        }
        st = probeSmartOn(smart);
        powerLog(smart, log, "Pre-toggle probe: " + rokuStateLine(smart, st));
        if (st != null && SmartTvProtocol.rokuStillOn(
                smart.optString("lastPowerMode"), rokuActiveParsed(smart))) {
            rokuEcp(smart, log, "keypress/Power (toggle fallback, "
                    + "confirmed still on)", "Power");
            if (verifyRokuOff(smart, log, true, "after Power toggle")) {
                powerLog(smart, log, "Power OFF CONFIRMED after Power "
                        + "toggle: " + rokuStateLine(smart,
                                probeSmartOn(smart)));
                try { smart.put("on", false); } catch (Exception ignored) {}
                return;
            }
        } else {
            powerLog(smart, log, "Power toggle SKIPPED: not confirmed "
                    + "still on (toggling Ready/unknown could wake it)");
        }
        powerLog(smart, log, "Power OFF FAILED: no Ready/DisplayOff/"
                + "blank-panel confirmation. Last: "
                + rokuStateLine(smart, st)
                + ". Check Control by mobile apps = Permissive.");
        throw new Exception("Roku didn't confirm off — see power "
                + "diagnostics in the app");
    }

    void wolBurst(JSONObject smart) {
        java.util.List<byte[]> pkts = new java.util.ArrayList<>();
        java.util.LinkedHashSet<String> macs = new java.util.LinkedHashSet<>();
        for (String k : new String[]{"mac", "wifiMac", "ethMac"}) {
            String m = smart.optString(k);
            if (!m.isEmpty()) macs.add(m.toUpperCase(java.util.Locale.US));
        }
        for (String m : macs) {
            byte[] pkt = SmartTvProtocol.wolPacket(m);
            if (pkt != null) pkts.add(pkt);
        }
        if (pkts.isEmpty()) return;
        String ip = smart.optString("ip");
        java.util.List<String> targets = new java.util.ArrayList<>();
        targets.add("255.255.255.255");
        String own = localIpv4();
        if (!own.isEmpty())
            targets.add(own.substring(0, own.lastIndexOf('.')) + ".255");
        if (!ip.isEmpty()) targets.add(ip);
        for (int round = 0; round < 3; round++) {
            for (String t : targets)
                for (int port : new int[]{9, 7})
                    for (byte[] pkt : pkts)
                        try { udpSend(t, port, pkt); } catch (Exception ignored) {}
            if (round < 2) try { Thread.sleep(350); } catch (Exception ignored) {}
        }
    }

    Integer probeSmartOn(JSONObject smart) {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        if (ip.isEmpty()) return null;
        try {
            switch (platform) {
                case "roku": {
                    HttpRes res = httpFast("GET",
                            "http://" + ip + ":8060/query/device-info");
                    if (res.code != 200) return null;
                    String wmac = xmlTag(res.body, "wifi-mac");
                    String emac = xmlTag(res.body, "ethernet-mac");
                    String mac = !wmac.isEmpty() ? wmac : emac;
                    try {
                        if (!wmac.isEmpty()) smart.put("wifiMac", wmac);
                        if (!emac.isEmpty()) smart.put("ethMac", emac);
                        if (!mac.isEmpty()) smart.put("mac", mac);
                        String serial = xmlTag(res.body, "serial-number");
                        if (!serial.isEmpty()) smart.put("serial", serial);
                        String nm = xmlTag(res.body, "user-device-name");
                        if (!nm.isEmpty()) smart.put("tvName", nm);
                    } catch (Exception ignored) {}
                    String pm = xmlTag(res.body, "power-mode");
                    String activeXml = null;
                    try {
                        HttpRes ar = httpFast("GET", "http://" + ip
                                + ":8060/query/active-app");
                        if (ar.code == 200) activeXml = ar.body;
                    } catch (Exception ignored) {}
                    try {
                        smart.put("lastPowerMode", pm);
                        smart.put("lastActiveApp", activeXml == null
                                ? "(query failed)"
                                : SmartTvProtocol.rokuActiveApp(activeXml));
                    } catch (Exception ignored) {}
                    int mapped = SmartTvProtocol.rokuState(pm, activeXml);
                    return mapped < 0 ? null : mapped;
                }
                case "samsung": {
                    HttpRes res = httpFast("GET", "http://" + ip + ":8001/api/v2/");
                    if (res.code != 200) return null;
                    String ps = "";
                    try { ps = new JSONObject(res.body).optJSONObject("device")
                            .optString("PowerState"); } catch (Exception ignored) {}
                    return ps.equalsIgnoreCase("standby") ? 0 : 1;
                }
                case "lg": {
                    for (int port : new int[]{3001, 3000})
                        try (java.net.Socket sock = new java.net.Socket()) {
                            sock.connect(new InetSocketAddress(ip, port), 700);
                            return 1;
                        } catch (Exception ignored) {}
                    return null;
                }
                default: {
                    if (isRemoteTransport(smart)) {
                        byte[][] id = atvIdentity();
                        return AtvRemoteClient.probeStarted(ip, id[0], id[1]);
                    }
                    String out;
                    try { out = adbShell(ip,
                            "dumpsys power | grep -i mWakefulness"); }
                    catch (Exception e) { return null; }
                    if (out == null) return null;
                    String low = out.toLowerCase(java.util.Locale.US);
                    if (low.contains("awake")) return 1;
                    if (low.contains("asleep") || low.contains("dozing")) return 0;
                    return null;
                }
            }
        } catch (Exception e) { return null; }
    }

    /** Quick SSDP rediscovery to refresh a stale Roku IP/MAC. */
    void rediscoverRoku(JSONObject smart) {
        java.util.Set<String> ips = new java.util.HashSet<>();
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setBroadcast(true); sock.setSoTimeout(400);
            for (String st : new String[]{"roku:ecp", "ssdp:all"}) {
                String msg = "M-SEARCH * HTTP/1.1\r\n"
                        + "HOST: 239.255.255.250:1900\r\n"
                        + "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + st
                        + "\r\n\r\n";
                byte[] data = msg.getBytes(StandardCharsets.UTF_8);
                sock.send(new DatagramPacket(data, data.length,
                        InetAddress.getByName("239.255.255.250"), 1900));
                sock.send(new DatagramPacket(data, data.length,
                        InetAddress.getByName("255.255.255.255"), 1900));
            }
            long deadline = System.currentTimeMillis() + 2500;
            byte[] buf = new byte[4096];
            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                    sock.receive(pkt);
                    String resp = new String(pkt.getData(), 0, pkt.getLength(),
                            StandardCharsets.UTF_8).toLowerCase(
                                    java.util.Locale.US);
                    if (resp.contains("roku"))
                        ips.add(pkt.getAddress().getHostAddress());
                } catch (Exception timeout) {}
            }
        } catch (Exception ignored) {}
        String wantSerial = smart.optString("serial");
        String wantMac = smart.optString("mac");
        String wantName = smart.optString("tvName");
        String best = null;
        for (String ip : ips) {
            try {
                HttpRes res = httpFast("GET",
                        "http://" + ip + ":8060/query/device-info");
                if (res.code != 200) continue;
                String serial = xmlTag(res.body, "serial-number");
                String mac = xmlTag(res.body, "wifi-mac");
                if (mac.isEmpty()) mac = xmlTag(res.body, "ethernet-mac");
                String nm = xmlTag(res.body, "user-device-name");
                if ((!wantSerial.isEmpty() && wantSerial.equals(serial))
                        || (!wantMac.isEmpty() && wantMac.equalsIgnoreCase(mac))) {
                    best = ip;
                    try { if (!mac.isEmpty()) smart.put("mac", mac); }
                    catch (Exception ignored) {}
                    break;
                }
                if (!wantName.isEmpty() && wantName.equals(nm) && best == null)
                    best = ip;
            } catch (Exception ignored) {}
        }
        if (best == null && ips.size() == 1) best = ips.iterator().next();
        if (best != null) {
            try { smart.put("ip", best); } catch (Exception ignored) {}
            probeSmartOn(smart);
        }
    }

    boolean wakeTvAggressive(JSONObject smart) {
        // Mirror of MainActivity: never early-return on Roku
        // PowerOn (blank panel; screensaver exits via Home); WoL + Home +
        // PowerOn only (v7.13: no launch/<input> -- it switched the
        // TV to HDMI 1 on every wake), confirm via active-app.
        String platform = smart.optString("platform");
        boolean roku = "roku".equals(platform);
        Integer st = probeSmartOn(smart);
        String baseApp = smart.optString("lastActiveApp");
        if (st == null && roku) rediscoverRoku(smart);
        long deadline = System.currentTimeMillis() + 15000;
        int round = 0;
        while (System.currentTimeMillis() < deadline) {
            round++;
            wolBurst(smart);
            if (roku) {
                String ip = smart.optString("ip");
                try { httpFast("POST", StreamingProtocol.rokuKeyUrl(ip, "Home")); }
                catch (Exception ignored) {}
                try { Thread.sleep(600); } catch (Exception ignored) {}
                st = probeSmartOn(smart);
                if (wakeConfirmed(smart, st, baseApp)) {
                    try { smart.put("on", true); } catch (Exception ignored) {}
                    return true;
                }
                try { httpFast("POST", StreamingProtocol.rokuKeyUrl(ip, "PowerOn")); }
                catch (Exception ignored) {}
                try { Thread.sleep(600); } catch (Exception ignored) {}
                // No launch/<input> here: waking must not change inputs.
                if (round >= 2 && !"PowerOn".equalsIgnoreCase(
                        smart.optString("lastPowerMode"))) {
                    Integer chk = probeSmartOn(smart);
                    if (chk == null || chk == 0)
                        try { httpFast("POST",
                                StreamingProtocol.rokuKeyUrl(ip, "Power")); }
                        catch (Exception ignored) {}
                }
            } else if (!"lg".equals(platform)) {
                try { smartTvKeyBlocking(smart, "poweron"); }
                catch (Exception e) {
                    if ("samsung".equals(platform))
                        try { smartTvKeyBlocking(smart, "power"); }
                        catch (Exception ignored) {}
                }
            }
            long roundEnd = Math.min(deadline,
                    System.currentTimeMillis() + 5000);
            while (System.currentTimeMillis() < roundEnd) {
                try { Thread.sleep(1000); } catch (Exception ignored) {}
                st = probeSmartOn(smart);
                if (wakeConfirmed(smart, st, baseApp)) {
                    try { smart.put("on", true); } catch (Exception ignored) {}
                    return true;
                }
            }
        }
        return false;
    }
    boolean wakeConfirmed(JSONObject smart, Integer st, String baseApp) {
        if (st == null || st != 1) return false;
        if (!"roku".equals(smart.optString("platform"))) return true;
        String now = smart.optString("lastActiveApp");
        // v7.13: PowerOn + real app confirms; no app change required
        // (that change was forced by the removed HDMI1 launch).
        return !now.isEmpty() && !"(query failed)".equals(now)
                && !SmartTvProtocol.rokuScreensaver(now);
    }

    String localIpv4() {
        try {
            WifiManager wm = (WifiManager) ctx
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.getConnectionInfo() != null) {
                int ip = wm.getConnectionInfo().getIpAddress();
                if (ip != 0) return (ip & 0xFF) + "." + ((ip >> 8) & 0xFF) + "."
                        + ((ip >> 16) & 0xFF) + "." + ((ip >> 24) & 0xFF);
            }
        } catch (Exception ignored) { }
        try {
            java.util.Enumeration<java.net.NetworkInterface> ifs =
                    java.net.NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                java.util.Enumeration<InetAddress> addrs = ifs.nextElement().getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!a.isLoopbackAddress() && a.isSiteLocalAddress()
                            && a.getHostAddress().contains("."))
                        return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return "";
    }

    void launchServiceBlocking(JSONObject smart, StreamingProtocol.Service svc, String title) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        switch (platform) {
            case "roku": {
                if (svc == null) {
                    HttpRes res = http("POST", StreamingProtocol.rokuSearchUrl(ip, title), "", null);
                    if (res.code >= 400) throw new Exception("Roku search rejected (" + res.code + ") — enable Control by mobile apps");
                    break;
                }
                int appId = svc.rokuId;
                try {
                    HttpRes apps = http("GET", "http://" + ip + ":8060/query/apps", null, null);
                    appId = StreamingProtocol.rokuAppId(svc, StreamingProtocol.parseRokuApps(apps.body));
                } catch (Exception ignored) {}
                if (appId == 0) throw new Exception(svc.name + " isn't installed on this Roku");
                HttpRes res = http("POST", StreamingProtocol.rokuLaunchUrl(ip, appId), "", null);
                if (res.code >= 400) throw new Exception("Roku launch rejected (" + res.code + ")");
                if (title != null) {
                    Thread.sleep(3500);
                    for (char c : title.toCharArray())
                        http("POST", StreamingProtocol.rokuKeyUrl(ip,
                                "Lit_" + StreamingProtocol.enc(String.valueOf(c))), "", null);
                }
                break;
            }
            case "samsung": {
                if (svc == null) {
                    samsungKey(ip, loadSecret("tv_" + smart.optString("id")), "KEY_SEARCH");
                    break;
                }
                boolean ok = false;
                for (String id : new String[]{svc.samsungAppId, svc.name}) {
                    if (id == null || id.isEmpty()) continue;
                    try {
                        HttpRes res = http("POST", StreamingProtocol.samsungLaunchUrl(ip, id), "", null);
                        if (res.code < 400) { ok = true; break; }
                    } catch (Exception ignored) {}
                }
                if (!ok) throw new Exception(svc.name + " launch failed (app id varies by region/model)");
                break;
            }
            case "lg": {
                String key = loadSecret("tv_" + smart.optString("id"));
                if (svc == null) {
                    lgRequest(ip, key, "ssap://system.launcher/launch",
                            "{\"id\":\"com.webos.app.discovery\"}");
                    break;
                }
                lgRequest(ip, key, "ssap://system.launcher/launch",
                        "{\"id\":\"" + svc.lgAppId + "\"}");
                if (title != null) {
                    Thread.sleep(3000);
                    try { lgRequest(ip, key, "ssap://com.webos.service.ime/insertText",
                            "{\"text\":\"" + StreamingProtocol.jsonEscape(title) + "\",\"replace\":0}"); }
                    catch (Exception ignored) { }
                }
                break;
            }
            default: {
                String cmd = svc == null
                        ? StreamingProtocol.adbGlobalSearchCommand(title)
                        : title == null ? StreamingProtocol.adbLaunchCommand(svc)
                        : StreamingProtocol.adbSearchCommand(svc, title);
                String out = adbShell(ip, cmd);
                if (out.contains("Error") && out.contains("not exist"))
                    throw new Exception(svc != null ? svc.name + " isn't installed on this TV" : "search failed");
            }
        }
    }


    java.net.Socket wsConnect(String ip, int port, String path, boolean tls) throws Exception {
        java.net.Socket sock;
        if (tls && Compat.isLocalLanHost(ip)) {
            javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
            ctx.init(null, new javax.net.ssl.TrustManager[]{new javax.net.ssl.X509TrustManager() {
                public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a) {}
                public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a) {}
                public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[0]; }
            }}, new java.security.SecureRandom());
            sock = Compat.tls12Factory(ctx.getSocketFactory()).createSocket();
        } else if (tls) {
            sock = Compat.tls12DefaultFactory().createSocket();
        } else sock = new java.net.Socket();
        sock.connect(new InetSocketAddress(ip, port), 6000);
        sock.setSoTimeout(15000);
        OutputStream out = sock.getOutputStream();
        out.write(StreamingProtocol.wsHandshakeRequest(ip, port, path)
                .getBytes(StandardCharsets.UTF_8));
        out.flush();
        InputStream in = sock.getInputStream();
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int b = in.read();
            if (b < 0) throw new Exception("TV closed the connection");
            head.write(b);
            matched = (b == "\r\n\r\n".charAt(matched)) ? matched + 1 : (b == '\r' ? 1 : 0);
        }
        String resp = head.toString("UTF-8");
        if (!resp.contains("101")) throw new Exception("WebSocket upgrade refused");
        return sock;
    }
    void wsSend(java.net.Socket sock, String text) throws Exception {
        OutputStream out = sock.getOutputStream();
        out.write(StreamingProtocol.wsTextFrame(text));
        out.flush();
    }
    String wsReadUntil(java.net.Socket sock, String needle, long timeoutMs) throws Exception {
        InputStream in = sock.getInputStream();
        sock.setSoTimeout(1000);
        byte[] buf = new byte[65536];
        int len = 0;
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            String[] frame = StreamingProtocol.wsDecodeFrame(buf, len);
            if (frame != null) {
                int consumed = Integer.parseInt(frame[1]);
                System.arraycopy(buf, consumed, buf, 0, len - consumed);
                len -= consumed;
                if (frame[0] != null && (needle == null || frame[0].contains(needle)))
                    return frame[0];
                continue;
            }
            try {
                int n = in.read(buf, len, buf.length - len);
                if (n < 0) break;
                len += n;
            } catch (java.net.SocketTimeoutException ignored) {}
        }
        return null;
    }
    String samsungPair(String ip) throws Exception {
        String name = Base64.encodeToString("Couch Commander".getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP);
        try (java.net.Socket sock = wsConnect(ip, 8002,
                StreamingProtocol.samsungWsPath(name, null), true)) {
            String msg = wsReadUntil(sock, "ms.channel.connect", 45000);
            if (msg == null) throw new Exception("no answer — accept the Allow prompt on the TV");
            return StreamingProtocol.parseSamsungToken(msg);
        }
    }

    void samsungKey(String ip, String token, String key) throws Exception {
        String name = Base64.encodeToString("Couch Commander".getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP);
        try (java.net.Socket sock = wsConnect(ip, 8002,
                StreamingProtocol.samsungWsPath(name, token), true)) {
            wsReadUntil(sock, "ms.channel.connect", 10000);
            wsSend(sock, StreamingProtocol.samsungKeyJson(key));
            Thread.sleep(300);
        }
    }

    void lgRequest(String ip, String key, String uri, String payload) throws Exception {
        lgRequestBody(ip, key, uri, payload);
    }
    String lgRequestBody(String ip, String key, String uri, String payload) throws Exception {
        Exception last = null;
        for (int[] cfg : new int[][]{{3001, 1}, {3000, 0}}) {
            try (java.net.Socket sock = wsConnect(ip, cfg[0], "/", cfg[1] == 1)) {
                wsSend(sock, StreamingProtocol.lgRegisterJson(key));
                String reg = wsReadUntil(sock, "registered", 20000);
                if (reg == null) throw new Exception("LG didn't accept the pairing key — re-link the TV");
                wsSend(sock, StreamingProtocol.lgRequestJson("req1", uri, payload));
                String resp = wsReadUntil(sock, "req1", 8000);
                if (resp != null && resp.contains("\"error\""))
                    throw new Exception("LG refused the request");
                return resp == null ? "" : resp;
            } catch (Exception e) { last = e; }
        }
        throw last != null ? last : new Exception("LG request failed");
    }

    // ---------- ADB client (Android TV / Fire TV) ----------
    java.security.KeyPair adbKeyCache;

    // so the pair can never be half-written / mismatched by interleaved
    // stores; legacy adb_priv/adb_pub are read as fallback and migrated.
    // synchronized: parallel launches must never race into generating two
    // identities and storing priv from one with pub from the other.
    synchronized java.security.KeyPair adbKeyPair() throws Exception {
        if (adbKeyCache != null) return adbKeyCache;
        java.security.KeyFactory kf = java.security.KeyFactory.getInstance("RSA");
        String priv = "", pub = "";
        String combined = loadSecret("adb_keypair");
        if (combined.contains(".")) {
            String[] parts = combined.split("\\.", 2);
            priv = parts[0]; pub = parts[1];
        }
        if (priv.isEmpty() || pub.isEmpty()) {
            priv = loadSecret("adb_priv"); pub = loadSecret("adb_pub");
        }
        if (!priv.isEmpty() && !pub.isEmpty()) {
            try {
                java.security.KeyPair kp = new java.security.KeyPair(
                        kf.generatePublic(new java.security.spec.X509EncodedKeySpec(
                                Base64.decode(pub, Base64.NO_WRAP))),
                        kf.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(
                                Base64.decode(priv, Base64.NO_WRAP))));
                // Verify the pair matches using the real ADB AUTH signing
                // construction (token-as-SHA1-digest), not SHA1withRSA.
                byte[] probe = new byte[20];
                new java.security.SecureRandom().nextBytes(probe);
                java.security.interfaces.RSAPrivateKey privKey =
                        (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
                java.security.interfaces.RSAPublicKey pubKey =
                        (java.security.interfaces.RSAPublicKey) kp.getPublic();
                byte[] sig = StreamingProtocol.adbSignToken(
                        privKey.getPrivateExponent(), privKey.getModulus(), probe);
                if (StreamingProtocol.adbVerifyToken(
                        pubKey.getPublicExponent(), pubKey.getModulus(), probe, sig)) {
                    if (combined.isEmpty()) // migrate legacy pair to combined secret
                        storeSecret("adb_keypair", priv + "." + pub);
                    adbKeyCache = kp; return kp;
                }
                adbAuthStep("stored ADB key pair failed self-check — regenerating");
            } catch (Exception corrupt) {
                adbAuthStep("stored ADB key unreadable (" + corrupt.getClass().getSimpleName()
                        + ") — regenerating");
            }
        }
        java.security.KeyPairGenerator gen = java.security.KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        java.security.KeyPair kp = gen.generateKeyPair();
        String privB64 = Base64.encodeToString(kp.getPrivate().getEncoded(), Base64.NO_WRAP);
        String pubB64 = Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP);
        storeSecret("adb_keypair", privB64 + "." + pubB64);
        storeSecret("adb_priv", privB64);
        storeSecret("adb_pub", pubB64);
        adbKeyCache = kp;
        adbAuthStep("new ADB identity generated, MD5 "
                + StreamingProtocol.adbMd5Fingerprint(
                        ((java.security.interfaces.RSAPublicKey) kp.getPublic()).getModulus(),
                        ((java.security.interfaces.RSAPublicKey) kp.getPublic()).getPublicExponent()));
        return kp;
    }
    void adbAuthLog(String result) {
        String when = new java.text.SimpleDateFormat("MMM d, h:mm a",
                java.util.Locale.US).format(new java.util.Date());
        prefs.edit().putString("adb_last_auth", when + " \u2014 " + result).commit();
    }
    /** Timestamped handshake step log shown in Settings (last connection). */
    synchronized void adbAuthStep(String step) {
        String when = new java.text.SimpleDateFormat("h:mm:ss a",
                java.util.Locale.US).format(new java.util.Date());
        String prev = prefs.getString("adb_auth_steps", "");
        String next = (prev.isEmpty() ? "" : prev + "\n") + when + "  " + step;
        String[] lines = next.split("\n");
        if (lines.length > 14) {
            StringBuilder sb = new StringBuilder();
            for (int i = lines.length - 14; i < lines.length; i++) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(lines[i]);
            }
            next = sb.toString();
        }
        prefs.edit().putString("adb_auth_steps", next).commit();
    }
    void adbAuthStepsClear(String ip) {
        prefs.edit().putString("adb_auth_steps", "").commit();
        adbAuthStep("connecting to " + ip + ":5555");
    }
    /** MD5 fingerprint of the stored ADB identity (same format/value as the
     *  TV prompt), without generating a key just because Settings opened. */
    String adbFingerprintForSettings() {
        try {
            java.security.interfaces.RSAPublicKey rsa = null;
            if (adbKeyCache != null) {
                rsa = (java.security.interfaces.RSAPublicKey) adbKeyCache.getPublic();
            } else {
                String pub = "";
                String combined = loadSecret("adb_keypair");
                if (combined.contains(".")) pub = combined.split("\\.", 2)[1];
                if (pub.isEmpty()) pub = loadSecret("adb_pub");
                if (pub.isEmpty())
                    return "Not created yet \u2014 created on first Android TV / Fire TV launch";
                rsa = (java.security.interfaces.RSAPublicKey)
                        java.security.KeyFactory.getInstance("RSA").generatePublic(
                                new java.security.spec.X509EncodedKeySpec(
                                        Base64.decode(pub, Base64.NO_WRAP)));
            }
            return StreamingProtocol.adbMd5Fingerprint(
                    rsa.getModulus(), rsa.getPublicExponent());
        } catch (Exception e) {
            return "Stored key unreadable \u2014 reset the ADB identity below";
        }
    }
    // One kept-alive ADB connection per TV: repeated launches reuse the
    // authenticated session instead of re-running AUTH every time (also a
    // mitigation if a TV is slow to trust). Dropped + reconnected once on
    // any failure.
    java.net.Socket adbSock;
    InputStream adbIn;
    OutputStream adbOut;
    String adbSockIp;
    int adbLocalId = 1;
    boolean lastAdbPublicKeySent;
    /** Signature sent but TV never re-challenged / closed before the
     *  public key went out (Google TV adbd): reconnect pubkey-first,
     *  which is what actually triggers the Allow prompt. */
    static class AdbAuthRetry extends Exception {
        AdbAuthRetry(String m) { super(m); }
    }
    synchronized void adbCloseCached() {
        try { if (adbSock != null) adbSock.close(); } catch (Exception ignored) {}
        adbSock = null; adbIn = null; adbOut = null; adbSockIp = null;
    }
    synchronized String adbShell(String ip, String command) throws Exception {
        boolean reused = adbSock != null && ip.equals(adbSockIp)
                && adbSock.isConnected() && !adbSock.isClosed();
        try {
            return adbShellOnce(ip, command, reused);
        } catch (AdbAuthRetry e) {
            adbCloseCached();
            adbAuthStep("TV didn't re-challenge after signature ("
                    + e.getMessage() + ") — reconnecting and sending "
                    + "public key first to trigger the Allow prompt");
            return adbShellOnceMode(ip, command, false, true);
        } catch (Exception e) {
            adbCloseCached();
            if (reused) {
                adbAuthStep("kept-alive connection failed (" + e.getMessage()
                        + ") — reconnecting fresh");
                return adbShellOnce(ip, command, false);
            }
            throw e;
        }
    }
    String adbShellOnce(String ip, String command, boolean reused) throws Exception {
        return adbShellOnceMode(ip, command, reused, false);
    }
    String adbShellOnceMode(String ip, String command, boolean reused,
                            boolean pubkeyFirst) throws Exception {
        if (!reused) {
            adbAuthStepsClear(ip);
            java.security.KeyPair kp = adbKeyPair();
            java.net.Socket sock = new java.net.Socket();
            sock.connect(new InetSocketAddress(ip, 5555), 6000);
            sock.setSoTimeout(60000); // Allow prompt may need a human
            adbSock = sock; adbSockIp = ip;
            adbIn = sock.getInputStream(); adbOut = sock.getOutputStream();
            adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_CNXN,
                    0x01000000, 256 * 1024, "host::couchcommander\0".getBytes(StandardCharsets.UTF_8)));
            adbOut.flush();
            adbAuthStep("CNXN sent (version 0x01000000, maxdata 256K)");
            boolean sentSignature = false;
            boolean sentPublicKey = false;
            lastAdbPublicKeySent = false;
            int authRounds = 0;
            try {
            while (true) {
                Object[] msg = adbRead(adbIn);
                int cmd = (Integer) msg[0], arg0 = (Integer) msg[1];
                byte[] payload = (byte[]) msg[3];
                if (cmd == StreamingProtocol.ADB_CNXN) {
                    adbAuthStep("CNXN received from TV — authenticated"
                            + (sentPublicKey ? " after Allow prompt"
                               : sentSignature ? " by signature, no prompt" : " with no auth"));
                    adbAuthLog(sentPublicKey
                            ? "public key sent, prompt shown and allowed \u2014 next launch should connect with no prompt"
                            : sentSignature
                            ? "signature accepted \u2014 connected with no prompt"
                            : "connected without an auth prompt");
                    break;
                }
                if (cmd == StreamingProtocol.ADB_AUTH && arg0 == 1) {
                    if (++authRounds > 4) {
                        adbAuthStep("too many AUTH rounds — giving up");
                        throw new Exception("ADB auth loop — revoke USB debugging "
                                + "authorizations on the TV and try again");
                    }
                    adbAuthStep("AUTH token received (" + payload.length + " bytes)");
                    if (StreamingProtocol.adbAuthAction(sentSignature,
                            sentPublicKey, pubkeyFirst) == 3) {
                        java.security.interfaces.RSAPublicKey rsa =
                                (java.security.interfaces.RSAPublicKey) kp.getPublic();
                        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_AUTH, 3, 0,
                                StreamingProtocol.adbPublicKeyPayload(
                                        rsa.getModulus(), rsa.getPublicExponent(),
                                        StreamingProtocol.ADB_KEY_NAME)));
                        sentPublicKey = true;
                        lastAdbPublicKeySent = true;
                        sentSignature = false; // sign again if adbd re-challenges
                        sock.setSoTimeout(60000); // human taps Allow
                        adbAuthStep((pubkeyFirst
                                ? "public key sent first (AUTH type 3) to trigger Allow prompt"
                                : "signature not recognized — public key sent (AUTH type 3)")
                                + ", 722-byte key " + StreamingProtocol.ADB_KEY_NAME
                                        + ", MD5 " + StreamingProtocol.adbMd5Fingerprint(
                                        rsa.getModulus(), rsa.getPublicExponent())
                                + ", Allow prompt expected on the TV");
                        adbAuthLog("public key sent \u2014 Allow prompt "
                                + "expected on the TV");
                    } else if (!sentSignature) {
                        // adbd treats the 20-byte token as the SHA-1 digest
                        // itself (RSA_verify NID_sha1, DigestInfo prefix
                        // ending 04 14). Only sign here; the public key is
                        // sent ONLY if adbd answers with a second AUTH
                        // token (signature not recognized), never on a
                        // timer -- a premature pubkey triggers the prompt.
                        java.security.interfaces.RSAPrivateKey privKey =
                                (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
                        byte[] signature = StreamingProtocol.adbSignToken(
                                privKey.getPrivateExponent(), privKey.getModulus(), payload);
                        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_AUTH,
                                2, 0, signature));
                        sentSignature = true;
                        // Trusted: CNXN is instant. Untrusted: second
                        // AUTH is instant -- or Google TV stalls/closes
                        // and we retry pubkey-first. No human needed
                        // yet, so don't sit 60s with no prompt showing.
                        sock.setSoTimeout(12000);
                        adbAuthStep("signature sent (AUTH type 2)");
                    } else {
                        adbAuthStep("AUTH token after public key — signing fresh token");
                        java.security.interfaces.RSAPrivateKey privKey =
                                (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
                        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_AUTH, 2, 0,
                                StreamingProtocol.adbSignToken(privKey.getPrivateExponent(),
                                        privKey.getModulus(), payload)));
                        sentSignature = true;
                    }
                    adbOut.flush();
                    continue;
                }
                adbAuthStep("handshake failed (unexpected ADB message 0x"
                        + Integer.toHexString(cmd) + " arg0=" + arg0 + ")");
                adbAuthLog("handshake failed (unexpected ADB message)");
                throw new Exception("ADB handshake failed — is ADB debugging on?");
            }
            } catch (Exception e) {
                // Google TV adbd can stall/close after an untrusted
                // signature instead of sending the second AUTH token
                // that normally prompts us for the public key -- so
                // the Allow prompt never appears. Signal a reconnect
                // that sends the public key first.
                if (sentSignature && !sentPublicKey && !pubkeyFirst)
                    throw new AdbAuthRetry(String.valueOf(e.getMessage()));
                if (sentPublicKey) {
                    // Key went out, TV never answered: prompt not
                    // shown/answered on the TV (debugging is on -- it
                    // answered AUTH). Say that, not "turn debugging on".
                    boolean timedOut = e instanceof java.net.SocketTimeoutException;
                    String md5 = StreamingProtocol.adbMd5Fingerprint(
                            ((java.security.interfaces.RSAPublicKey) kp.getPublic())
                                    .getModulus(),
                            ((java.security.interfaces.RSAPublicKey) kp.getPublic())
                                    .getPublicExponent());
                    adbAuthStep("public key sent but TV "
                            + (timedOut ? "never answered (60s)"
                                        : "closed the connection")
                            + " -- Allow prompt not shown/answered on TV");
                    adbAuthLog("public key sent, Allow prompt not "
                            + "shown/answered on the TV");
                    throw new Exception(StreamingProtocol
                            .adbPromptNotAnswered(timedOut, md5));
                }
                throw e;
            }
            adbSock.setSoTimeout(20000);
        } else {
            adbAuthStep("reusing authenticated connection to " + ip);
        }
        int localId = adbLocalId++;
        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_OPEN, localId, 0,
                ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8)));
        adbOut.flush();
        StringBuilder output = new StringBuilder();
        int remoteId = 0;
        while (true) {
            Object[] msg = adbRead(adbIn);
            int cmd = (Integer) msg[0], arg0 = (Integer) msg[1];
            byte[] payload = (byte[]) msg[3];
            if (cmd == StreamingProtocol.ADB_OKAY) remoteId = arg0;
            else if (cmd == StreamingProtocol.ADB_WRTE) {
                output.append(new String(payload, StandardCharsets.UTF_8));
                adbOut.write(StreamingProtocol.adbPacket(
                        StreamingProtocol.ADB_OKAY, localId, remoteId, null));
                adbOut.flush();
            } else if (cmd == StreamingProtocol.ADB_CLSE) break;
        }
        return output.toString();
    }
    Object[] adbRead(InputStream in) throws Exception {
        byte[] head = readFully(in, 24);
        int cmd = StreamingProtocol.readLe(head, 0);
        int arg0 = StreamingProtocol.readLe(head, 4);
        int arg1 = StreamingProtocol.readLe(head, 8);
        int len = StreamingProtocol.readLe(head, 12);
        byte[] payload = len > 0 ? readFully(in, len) : new byte[0];
        return new Object[]{cmd, arg0, arg1, payload};
    }
    byte[] readFully(InputStream in, int n) throws Exception {
        byte[] buf = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(buf, off, n - off);
            if (r < 0) throw new Exception("connection closed");
            off += r;
        }
        return buf;
    }

}
