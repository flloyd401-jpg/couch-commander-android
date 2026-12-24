package com.tookus.irremote;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Couch Commander themes: curated + user themes rendered as segment colors.
 * Govee "Share Space" (user-shared DIY effects) has no public API/feed, so
 * themes here are (a) built-in approximations sent as LAN/cloud segment
 * colors, (b) locally saved custom themes, and (c) shareable theme codes
 * (CC-THEME1:...) users can paste to each other. Pure Java, unit-tested.
 */
public final class ThemeProtocol {
    private ThemeProtocol() {}

    public static final String CODE_PREFIX = "CC-THEME1:";

    // Govee segment themes ride Razer/DreamView streaming: the light
    // drops out of that mode about a minute after frames stop and
    // reverts to its previous color. So a theme is not "sent once" --
    // it must be kept alive: animated themes stream frames, static
    // themes re-send theirs well inside that window, and Razer mode
    // itself is re-enabled periodically in case the light dropped it.
    public static final long STATIC_KEEPALIVE_MS = 10000;
    public static final long ANIMATED_FRAME_MS = 140;
    public static final long CLOUD_FRAME_MS = 1500;
    public static final long RAZER_REENABLE_MS = 30000;

    public static boolean isAnimated(Theme t) {
        return t != null && t.anim != null && !t.anim.equals("static");
    }
    /** Cadence at which frames must keep going out for the theme to stay. */
    public static long keepAliveIntervalMs(boolean animated, boolean cloudOnly) {
        if (!animated) return STATIC_KEEPALIVE_MS;
        return cloudOnly ? CLOUD_FRAME_MS : ANIMATED_FRAME_MS;
    }

    public static final class Theme {
        public String name = "";
        public int[] palette = new int[0]; // packed RGB stops / exact colors
        public String anim = "static";     // static|flow|chase|pulse|twinkle|alternate
        public int brightness = 0;         // 0 = leave as-is
        public Theme() {}
        public Theme(String name, String anim, int... palette) {
            this.name = name; this.anim = anim; this.palette = palette;
        }
    }

    /** Curated themes (approximations of popular Share Space styles). */
    public static List<Theme> builtins() {
        List<Theme> out = new ArrayList<>();
        out.add(new Theme("Christmas", "alternate", 0xE02020, 0x18B048, 0xFFD23C, 0xFFFFFF));
        out.add(new Theme("Halloween", "twinkle", 0xFF6A00, 0x7A1FD0, 0x1AFF5A, 0x200030));
        out.add(new Theme("July 4th", "chase", 0xE02030, 0xFFFFFF, 0x2040E0));
        out.add(new Theme("Valentine", "pulse", 0xFF2A6A, 0xFF7AB0, 0xC00040));
        out.add(new Theme("Rainbow Flow", "flow",
                0xFF0000, 0xFF8000, 0xFFD800, 0x20D040, 0x2080FF, 0x8020FF));
        out.add(new Theme("Ocean Waves", "flow", 0x0030A0, 0x0080D0, 0x20D0C8, 0x80F0E0));
        out.add(new Theme("Sunset Glow", "static", 0xFF5A20, 0xFF9040, 0xFFC860, 0xB03080));
        out.add(new Theme("Aurora", "flow", 0x00E080, 0x00B0A0, 0x4060E0, 0xA040E0));
        out.add(new Theme("Party", "chase", 0xFF2080, 0xFFD000, 0x00E0FF, 0x40FF40));
        out.add(new Theme("Game Room", "flow", 0x30FF60, 0x8020FF, 0x102040));
        out.add(new Theme("Fireplace", "twinkle", 0xFF4000, 0xFF8000, 0xFFC040, 0x801000));
        out.add(new Theme("Movie Night", "static", 0x302050, 0x483070, 0x201838));
        out.add(new Theme("Candy", "alternate", 0xFF60B0, 0x60E0FF, 0xFFE060, 0x90FF90));
        out.add(new Theme("Ice", "pulse", 0xA0E8FF, 0x4080FF, 0xE0FFFF));
        return out;
    }

    static int lerpColor(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }
    static int scale(int c, double f) {
        f = Math.max(0, Math.min(1, f));
        return ((int) (((c >> 16) & 255) * f) << 16)
                | ((int) (((c >> 8) & 255) * f) << 8) | (int) ((c & 255) * f);
    }
    /** Smooth gradient across palette stops (wraps if wrap). */
    static int gradientAt(int[] pal, double pos, boolean wrap) {
        if (pal.length == 0) return 0xFFFFFF;
        if (pal.length == 1) return pal[0] & 0xFFFFFF;
        double p = wrap ? ((pos % 1.0) + 1.0) % 1.0 : Math.max(0, Math.min(1, pos));
        double x = p * (wrap ? pal.length : pal.length - 1);
        int i = (int) Math.floor(x);
        double t = x - i;
        int a = pal[i % pal.length], b = pal[(i + 1) % pal.length];
        if (!wrap && i >= pal.length - 1) return pal[pal.length - 1] & 0xFFFFFF;
        return lerpColor(a, b, t);
    }

    /** Segment colors for a theme at animation tick (tick advances ~8/sec). */
    public static int[] frame(Theme theme, int count, int tick) {
        int[] out = new int[Math.max(0, count)];
        if (count <= 0 || theme.palette.length == 0) return out;
        String anim = theme.anim == null ? "static" : theme.anim;
        for (int i = 0; i < count; i++) {
            double pos = count == 1 ? 0 : (double) i / (count - 1);
            switch (anim) {
                case "flow":
                    out[i] = gradientAt(theme.palette, (double) i / count + tick * 0.02, true);
                    break;
                case "chase": {
                    int base = theme.palette[i % theme.palette.length];
                    int head = ((tick % count) + count) % count;
                    int dist = Math.min(Math.abs(i - head), count - Math.abs(i - head));
                    out[i] = scale(base, dist == 0 ? 1.0 : dist == 1 ? 0.55 : 0.22);
                    break;
                }
                case "pulse": {
                    double f = 0.45 + 0.55 * (0.5 + 0.5 * Math.sin(tick * 0.35));
                    out[i] = scale(gradientAt(theme.palette, pos, false), f);
                    break;
                }
                case "twinkle": {
                    int base = theme.palette[i % theme.palette.length];
                    long h = (i + 1L) * 2654435761L ^ (tick / 2L) * 40503L;
                    double f = 0.25 + 0.75 * (((h >> 16) & 0xFF) / 255.0);
                    out[i] = scale(base, f);
                    break;
                }
                case "alternate": {
                    int shift = (tick / 6) % theme.palette.length;
                    out[i] = theme.palette[(i + shift) % theme.palette.length] & 0xFFFFFF;
                    break;
                }
                default:
                    out[i] = gradientAt(theme.palette, pos, false);
            }
        }
        return out;
    }

    /** Resample exact saved colors onto a different segment count. */
    public static int[] resample(int[] colors, int count) {
        if (colors == null || colors.length == 0) return new int[Math.max(0, count)];
        if (colors.length == count) return colors.clone();
        Theme t = new Theme("", "static", colors.clone());
        // exact-ish: nearest neighbor keeps hard section boundaries
        int[] out = new int[count];
        for (int i = 0; i < count; i++)
            out[i] = colors[Math.min(colors.length - 1,
                    (int) Math.round((double) i * (colors.length - 1) / Math.max(1, count - 1)))];
        return out;
    }

    // ---------- shareable theme codes ----------
    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
    public static String encode(Theme t) {
        StringBuilder sb = new StringBuilder("{\"v\":1,\"name\":\"").append(esc(t.name))
                .append("\",\"anim\":\"").append(esc(t.anim)).append("\",\"colors\":[");
        for (int i = 0; i < t.palette.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(t.palette[i] & 0xFFFFFF);
        }
        sb.append("]}");
        return CODE_PREFIX + base64Url(sb.toString().getBytes(StandardCharsets.UTF_8));
    }
    /** Decode a theme code; null if invalid. Accepts surrounding whitespace/text. */
    public static Theme decode(String code) {
        if (code == null) return null;
        int i = code.indexOf(CODE_PREFIX);
        if (i < 0) return null;
        String b64 = code.substring(i + CODE_PREFIX.length()).trim().split("\\s")[0];
        try {
            String json = new String(base64UrlDecode(b64), StandardCharsets.UTF_8);
            Theme t = new Theme();
            Matcher nm = Pattern.compile("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
            t.name = nm.find() ? nm.group(1).replace("\\\"", "\"").replace("\\\\", "\\") : "Imported theme";
            Matcher am = Pattern.compile("\"anim\"\\s*:\\s*\"([a-z]+)\"").matcher(json);
            t.anim = am.find() ? am.group(1) : "static";
            Matcher cm = Pattern.compile("\"colors\"\\s*:\\s*\\[([0-9,\\s]*)\\]").matcher(json);
            if (!cm.find()) return null;
            List<Integer> cols = new ArrayList<>();
            for (String part : cm.group(1).split(",")) {
                part = part.trim();
                if (!part.isEmpty()) cols.add(Integer.parseInt(part) & 0xFFFFFF);
            }
            if (cols.isEmpty() || cols.size() > 120) return null;
            t.palette = new int[cols.size()];
            for (int k = 0; k < cols.size(); k++) t.palette[k] = cols.get(k);
            if (t.name.isEmpty()) t.name = "Imported theme";
            return t;
        } catch (Exception e) { return null; }
    }

    static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    public static String base64Url(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 255;
            int b1 = i + 1 < data.length ? data[i + 1] & 255 : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 255 : 0;
            sb.append(B64.charAt(b0 >> 2));
            sb.append(B64.charAt(((b0 & 3) << 4) | (b1 >> 4)));
            if (i + 1 < data.length) sb.append(B64.charAt(((b1 & 15) << 2) | (b2 >> 6)));
            if (i + 2 < data.length) sb.append(B64.charAt(b2 & 63));
        }
        return sb.toString();
    }
    public static byte[] base64UrlDecode(String s) {
        s = s.replace('+', '-').replace('/', '_').replace("=", "");
        List<Byte> out = new ArrayList<>();
        int acc = 0, bits = 0;
        for (char c : s.toCharArray()) {
            int v = B64.indexOf(c);
            if (v < 0) throw new IllegalArgumentException("bad base64");
            acc = (acc << 6) | v; bits += 6;
            if (bits >= 8) { bits -= 8; out.add((byte) (acc >> bits)); }
        }
        byte[] r = new byte[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }
}
