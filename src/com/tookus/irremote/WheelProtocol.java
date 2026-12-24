package com.tookus.irremote;

/**
 * Pure math for the hue/saturation color wheel (accent picker + light
 * wheels). No Android deps so it is unit-testable on the desktop.
 *
 * Convention: hue 0° is at the TOP of the wheel and increases clockwise
 * (90° right, 180° bottom, 270° left) — matching the SweepGradient stops
 * drawn by ColorWheelView. Saturation is distance-from-center / radius,
 * clamped to [0,1] with NO scaling factor: the marker must sit exactly
 * under the finger (clamped to the rim when the finger goes outside).
 */
public final class WheelProtocol {
    private WheelProtocol() {}

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static float normalizeHue(float hue) {
        float h = hue % 360f;
        return h < 0f ? h + 360f : h;
    }

    /**
     * Hue for a touch offset (dx,dy) from wheel center. Inside the dead
     * zone around the center the angle is meaningless/noisy, so the
     * previous hue is kept — the marker glides through the center
     * instead of spinning wildly.
     */
    public static float hueFromTouch(float dx, float dy, float prevHue, float deadZone) {
        if (Math.hypot(dx, dy) < deadZone) return normalizeHue(prevHue);
        double deg = Math.toDegrees(Math.atan2(dx, -dy)); // 0=top, clockwise
        return normalizeHue((float) deg);
    }

    /** Saturation for a touch distance: exact, clamped to the rim. */
    public static float satFromDistance(double dist, float radius) {
        if (radius <= 0f) return 0f;
        return clamp01((float) (dist / radius));
    }

    /**
     * Should a touch-down start a drag? Only on/near the wheel itself.
     * Taps in the square view's corners (far outside the circle) must
     * NOT jump the marker to the rim — they belong to the page scroll.
     * Once a drag has started, moves may go anywhere (clamped).
     */
    public static boolean isDragStart(float x, float y, float cx, float cy,
                                      float radius, float slop) {
        return Math.hypot(x - cx, y - cy) <= radius + slop;
    }

    /** Touch point -> {hue, sat, val}; val (brightness) is preserved. */
    public static float[] touchToHsv(float x, float y, float cx, float cy,
                                     float radius, float prevHue, float val,
                                     float deadZone) {
        float dx = x - cx, dy = y - cy;
        return new float[]{
                hueFromTouch(dx, dy, prevHue, deadZone),
                satFromDistance(Math.hypot(dx, dy), radius),
                clamp01(val)};
    }

    /** Marker center {x,y} for a hue/sat — inverse of touchToHsv. */
    public static float[] markerXY(float cx, float cy, float radius,
                                   float hue, float sat) {
        double a = Math.toRadians(normalizeHue(hue));
        float d = radius * clamp01(sat);
        return new float[]{cx + (float) Math.sin(a) * d,
                           cy - (float) Math.cos(a) * d};
    }

    /** HSV -> packed 0xFFRRGGBB (same math as android.graphics.Color). */
    public static int hsvToColor(float hue, float sat, float val) {
        float h = normalizeHue(hue);
        float s = clamp01(sat), v = clamp01(val);
        float c = v * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = v - c;
        float r, g, b;
        if (h < 60f)       { r = c; g = x; b = 0; }
        else if (h < 120f) { r = x; g = c; b = 0; }
        else if (h < 180f) { r = 0; g = c; b = x; }
        else if (h < 240f) { r = 0; g = x; b = c; }
        else if (h < 300f) { r = x; g = 0; b = c; }
        else               { r = c; g = 0; b = x; }
        return 0xFF000000
                | (Math.round((r + m) * 255f) << 16)
                | (Math.round((g + m) * 255f) << 8)
                | Math.round((b + m) * 255f);
    }

    /** Packed color -> {hue, sat, val} (same math as Color.colorToHSV). */
    public static float[] colorToHsv(int color) {
        float r = ((color >> 16) & 255) / 255f;
        float g = ((color >> 8) & 255) / 255f;
        float b = (color & 255) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float hue;
        if (d == 0f) hue = 0f;
        else if (max == r) hue = 60f * (((g - b) / d) % 6f);
        else if (max == g) hue = 60f * ((b - r) / d + 2f);
        else hue = 60f * ((r - g) / d + 4f);
        float sat = max == 0f ? 0f : d / max;
        return new float[]{normalizeHue(hue), sat, max};
    }
}
