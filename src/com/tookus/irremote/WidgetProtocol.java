package com.tookus.irremote;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

/** Pure home-screen widget config logic (unit-tested in
 *  tools/TestWidgets.java). A config is one flat string per widget id:
 *  kind=device|room|favorites;member=dev:<id>;room=<id>;
 *  members=dev:<id>,light:<id>;actions=volup,voldown;label=..;theme=..
 *  Values are URL-encoded so labels/names can contain anything.
 *
 *  Battery contract: widgets NEVER poll. updatePeriodMillis=0, no
 *  alarms/WorkManager, no network in the render path — rendering reads
 *  cached local state only, and refreshes happen only on explicit
 *  events (config saved, device renamed/deleted/reordered, room or
 *  theme changed, a widget tap finished). */
public final class WidgetProtocol {
    private WidgetProtocol() {}

    public static final String KIND_DEVICE = "device";
    public static final String KIND_ROOM = "room";
    public static final String KIND_FAVORITES = "favorites";

    /** Quick actions a device widget can show (max 4 buttons + hero
     *  power). Canonical ids; labels/glyphs below. */
    public static final String[] ACTIONS = {
            "volup", "voldown", "mute", "playpause", "chup", "chdown",
            "input", "home", "back", "ok",
            "bright25", "bright50", "bright100", "open"};
    public static final String[] ACTION_LABELS = {
            "Vol +", "Vol −", "Mute", "Play/Pause", "Ch +", "Ch −",
            "Input", "Home", "Back", "OK",
            "25%", "50%", "100%", "Open remote"};
    public static final String[] ACTION_GLYPHS = {
            "Vol +", "Vol -", "Mute", "Play", "Ch +", "Ch -",
            "Input", "Home", "Back", "OK",
            "25%", "50%", "100%", "Open"};
    public static final int MAX_ACTIONS = 4;
    public static final int MAX_FAVORITES = 8;
    public static final int MAX_ROOM_ROWS = 4;

    public static final String[] THEMES = {"app", "light", "dark", "oled"};
    public static final String[] THEME_LABELS = {"Follow app", "Light", "Dark", "OLED black"};

    /** Streaming shortcut chips on Smart TV device widgets. */
    public static final String[] STREAM_CHIPS = {"netflix", "disney", "youtube"};
    public static final String[] STREAM_LABELS = {"Netflix", "Disney+", "YouTube"};

    public static boolean isAction(String a) {
        if (a == null) return false;
        for (String x : ACTIONS) if (x.equals(a)) return true;
        return false;
    }
    public static String actionLabel(String a) {
        for (int i = 0; i < ACTIONS.length; i++)
            if (ACTIONS[i].equals(a)) return ACTION_LABELS[i];
        return a == null ? "" : a;
    }
    public static String actionGlyph(String a) {
        for (int i = 0; i < ACTIONS.length; i++)
            if (ACTIONS[i].equals(a)) return ACTION_GLYPHS[i];
        return a == null ? "" : a;
    }
    /** Default quick actions by device flavour. */
    public static List<String> defaultActions(boolean isLight, boolean isSmartTv) {
        if (isLight) return new ArrayList<>(Arrays.asList("bright25", "bright50", "bright100", "open"));
        return new ArrayList<>(Arrays.asList("voldown", "volup", "mute", "playpause"));
    }
    /** Device widgets always carry power (hero) + volume: Vol-/Vol+
     *  are guaranteed in the first slots for non-light devices, even
     *  if the user unchecked them or saved an older config. Lights
     *  keep brightness actions instead. */
    public static List<String> ensurePowerVolume(List<String> in,
                                                 boolean isLight) {
        List<String> list = cleanActions(in);
        if (isLight) return list;
        List<String> out = new ArrayList<>(Arrays.asList("voldown", "volup"));
        for (String a : list)
            if (!out.contains(a) && out.size() < MAX_ACTIONS) out.add(a);
        return out;
    }
    /** Keep only valid actions, deduped, order preserved, capped. */
    public static List<String> cleanActions(List<String> in) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (in != null) for (String a : in) if (isAction(a)) out.add(a);
        List<String> list = new ArrayList<>(out);
        return list.size() > MAX_ACTIONS
                ? new ArrayList<>(list.subList(0, MAX_ACTIONS)) : list;
    }
    public static List<String> cleanMembers(List<String> in) {
        List<String> list = RoomsProtocol.cleanMembers(in);
        return list.size() > MAX_FAVORITES
                ? new ArrayList<>(list.subList(0, MAX_FAVORITES)) : list;
    }
    public static String validTheme(String t) {
        if (t != null) for (String x : THEMES) if (x.equals(t)) return t;
        return "app";
    }
    public static String validKind(String k) {
        if (KIND_ROOM.equals(k) || KIND_FAVORITES.equals(k)) return k;
        return KIND_DEVICE;
    }
    public static boolean isKind(String k) {
        return KIND_DEVICE.equals(k) || KIND_ROOM.equals(k)
                || KIND_FAVORITES.equals(k);
    }
    /** Widget kind from the provider class name (manifest component). */
    public static String kindFromProviderClass(String className) {
        if (className == null) return KIND_DEVICE;
        if (className.endsWith("RoomWidgetProvider")) return KIND_ROOM;
        if (className.endsWith("FavoritesWidgetProvider")) return KIND_FAVORITES;
        return KIND_DEVICE;
    }
    /** Config entry resolution: explicit kind extra (tap-to-setup / pin
     *  callback) wins; otherwise derive from the provider the launcher
     *  bound this widget id to; device is the safe default. */
    public static String resolveKind(String extraKind, String providerClass) {
        if (isKind(extraKind)) return extraKind;
        return kindFromProviderClass(providerClass);
    }
    /** Unique PendingIntent request code per widget id for the config
     *  intent (distinct range from tap/open intents). */
    public static int configRequestCode(int widgetId) {
        return 0x0CC00000 + widgetId;
    }
    /** Unique data URI so config PendingIntents for different widget
     *  ids/kinds can never be considered identical (PendingIntent
     *  identity ignores extras). */
    public static String configDataUri(int widgetId, String kind) {
        return "ccwidget://config/" + widgetId + "/" + validKind(kind);
    }

    /** Responsive layout tier from the widget's current size in dp
     *  (Android 12+ size map / onAppWidgetOptionsChanged). */
    public static final int TIER_COMPACT = 0;  // true ~2x1: name only
    public static final int TIER_STANDARD = 1; // ~2x2 / 4x2: + action row
    public static final int TIER_LARGE = 2;    // tall/wide: + chips/rows
    public static final int TIER_INLINE = 3;   // wide-but-short ~4x1:
                                               // name + power + Vol-/Vol+ in one row
    public static int tier(int widthDp, int heightDp) {
        // Unknown/zero size (some launchers report 0 before first
        // layout, MagicOS included): default to STANDARD so power +
        // volume always render instead of a bare name on black.
        if (heightDp <= 0) return TIER_STANDARD;
        // Wide-but-short (Justin's ~4x1, v6.2 video): plenty of
        // horizontal room, so controls go INLINE next to the name
        // instead of dropping to name-only just because height is
        // small. Compact name-only is reserved for widgets that are
        // BOTH narrow AND short (a true 2x1).
        if (widthDp >= 250 && heightDp >= 40 && heightDp < 90)
            return TIER_INLINE;
        if (heightDp < 90) return TIER_COMPACT;
        if (heightDp >= 170 || (widthDp >= 250 && heightDp >= 140)) return TIER_LARGE;
        return TIER_STANDARD;
    }
    /** Tier from AppWidgetOptions. NOTE the classic trap:
     *  MIN_WIDTH/MAX_HEIGHT are the PORTRAIT width/height and
     *  MAX_WIDTH/MIN_HEIGHT the LANDSCAPE width/height. Reading
     *  MIN_HEIGHT alone made a tall 4x3 widget on MagicOS report a
     *  small height and render name-only; taking the max of each
     *  pair (v6.2) instead invented a size that exists in neither
     *  orientation and hid that a portrait 4x1 is wide-but-short.
     *  Pick the pair for the CURRENT orientation; fall back to the
     *  other value when a launcher reports 0 for one of them. */
    public static int tierFromOptions(int minW, int maxW, int minH, int maxH) {
        return tierFromOptions(minW, maxW, minH, maxH, false);
    }
    public static int tierFromOptions(int minW, int maxW, int minH, int maxH,
                                      boolean landscape) {
        int w = landscape ? (maxW > 0 ? maxW : minW)
                          : (minW > 0 ? minW : maxW);
        int h = landscape ? (minH > 0 ? minH : maxH)
                          : (maxH > 0 ? maxH : minH);
        return tier(w, h);
    }

    /** Optimistic state: a power tap flips the shown state immediately,
     *  before the network/IR send finishes (reverted on failure). */
    public static boolean optimisticFlip(boolean shownOn) { return !shownOn; }

    // ---- config encode/decode ----
    public static final class Config {
        public String kind = KIND_DEVICE;
        public String member = "";          // device widget target
        public String room = "";            // room widget target
        public List<String> members = new ArrayList<>(); // favorites
        public List<String> actions = new ArrayList<>();
        public String label = "";           // custom label, "" = device name
        public String theme = "app";
        public boolean configured() {
            if (KIND_ROOM.equals(kind)) return !room.isEmpty();
            if (KIND_FAVORITES.equals(kind)) return !members.isEmpty();
            return RoomsProtocol.isMemberKey(member);
        }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }
        catch (UnsupportedEncodingException e) { return ""; }
    }
    private static String dec(String s) {
        try { return URLDecoder.decode(s == null ? "" : s, "UTF-8"); }
        catch (Exception e) { return ""; }
    }
    private static String join(List<String> xs) {
        StringBuilder sb = new StringBuilder();
        for (String x : xs) { if (sb.length() > 0) sb.append(','); sb.append(enc(x)); }
        return sb.toString();
    }
    private static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String p : s.split(",")) if (!p.isEmpty()) out.add(dec(p));
        return out;
    }

    public static String encode(Config c) {
        return "kind=" + enc(validKind(c.kind))
                + ";member=" + enc(c.member)
                + ";room=" + enc(c.room)
                + ";members=" + join(cleanMembers(c.members))
                + ";actions=" + join(cleanActions(c.actions))
                + ";label=" + enc(c.label == null ? "" : c.label.trim())
                + ";theme=" + enc(validTheme(c.theme));
    }

    public static Config decode(String s, String fallbackKind) {
        Config c = new Config();
        c.kind = validKind(fallbackKind);
        if (s == null || s.isEmpty()) return c;
        for (String pair : s.split(";")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = pair.substring(0, eq), v = pair.substring(eq + 1);
            switch (k) {
                case "kind": c.kind = validKind(dec(v)); break;
                case "member": c.member = dec(v); break;
                case "room": c.room = dec(v); break;
                case "members": c.members = cleanMembers(split(v)); break;
                case "actions": c.actions = cleanActions(split(v)); break;
                case "label": c.label = dec(v); break;
                case "theme": c.theme = validTheme(dec(v)); break;
                default: break;
            }
        }
        if (!RoomsProtocol.isMemberKey(c.member)) c.member = "";
        return c;
    }

    /** Drop favorites whose device/light was deleted. */
    public static List<String> pruneMembers(List<String> members,
                                            java.util.Set<String> existing) {
        return RoomsProtocol.pruneMembers(cleanMembers(members), existing);
    }
}
