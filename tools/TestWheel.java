import com.tookus.irremote.WheelProtocol;

/** Color-wheel touch/HSV mapping tests (accent picker regression). */
public class TestWheel {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    static boolean near(float a, float b, float eps) { return Math.abs(a - b) <= eps; }
    static float hueDiff(float a, float b) {
        float d = Math.abs(WheelProtocol.normalizeHue(a) - WheelProtocol.normalizeHue(b));
        return Math.min(d, 360f - d);
    }

    public static void main(String[] args) {
        float cx = 200, cy = 200, r = 150, dz = 10;

        // Cardinal directions: 0 top, clockwise.
        check("top=0", hueDiff(WheelProtocol.touchToHsv(cx, cy - r, cx, cy, r, 99, 1, dz)[0], 0) < 0.01);
        check("right=90", hueDiff(WheelProtocol.touchToHsv(cx + r, cy, cx, cy, r, 99, 1, dz)[0], 90) < 0.01);
        check("bottom=180", hueDiff(WheelProtocol.touchToHsv(cx, cy + r, cx, cy, r, 99, 1, dz)[0], 180) < 0.01);
        check("left=270", hueDiff(WheelProtocol.touchToHsv(cx - r, cy, cx, cy, r, 99, 1, dz)[0], 270) < 0.01);
        check("NE=45", hueDiff(WheelProtocol.touchToHsv(cx + 100, cy - 100, cx, cy, r, 99, 1, dz)[0], 45) < 0.01);
        check("NW=315", hueDiff(WheelProtocol.touchToHsv(cx - 100, cy - 100, cx, cy, r, 99, 1, dz)[0], 315) < 0.01);

        // Saturation is EXACT distance/radius (no eager scaling): the
        // marker sits under the finger, not 6% beyond it.
        check("sat half", near(WheelProtocol.touchToHsv(cx + r / 2, cy, cx, cy, r, 0, 1, dz)[1], 0.5f, 0.001f));
        check("sat rim=1", near(WheelProtocol.touchToHsv(cx + r, cy, cx, cy, r, 0, 1, dz)[1], 1f, 0.001f));
        check("sat outside clamps", near(WheelProtocol.touchToHsv(cx + r * 3, cy, cx, cy, r, 0, 1, dz)[1], 1f, 0.001f));
        check("sat center=0", near(WheelProtocol.touchToHsv(cx, cy, cx, cy, r, 0, 1, dz)[1], 0f, 0.001f));

        // Center dead zone keeps previous hue (no spin/jump).
        check("dead zone keeps hue",
                hueDiff(WheelProtocol.touchToHsv(cx + 3, cy + 4, cx, cy, r, 218, 1, dz)[0], 218) < 0.01);

        // Brightness preserved through wheel drags; clamped.
        check("val preserved", near(WheelProtocol.touchToHsv(cx + r, cy, cx, cy, r, 0, 0.58f, dz)[2], 0.58f, 0.001f));
        check("val clamped", near(WheelProtocol.touchToHsv(cx + r, cy, cx, cy, r, 0, 1.7f, dz)[2], 1f, 0.001f));

        // Drag start only on/near the circle: corner taps don't jump.
        check("start on rim", WheelProtocol.isDragStart(cx + r, cy, cx, cy, r, 28));
        check("start near rim", WheelProtocol.isDragStart(cx + r + 20, cy, cx, cy, r, 28));
        check("corner tap rejected", !WheelProtocol.isDragStart(0, 0, cx, cy, r, 28));
        check("far tap rejected", !WheelProtocol.isDragStart(cx + r + 60, cy, cx, cy, r, 28));

        // Marker position is the exact inverse of touch mapping:
        // touch -> hsv -> marker == clamped touch point.
        boolean inv = true;
        for (float ang = 0; ang < 360; ang += 15) {
            for (float frac : new float[]{0.2f, 0.55f, 1f, 1.6f}) {
                double a = Math.toRadians(ang);
                float tx = cx + (float) Math.sin(a) * r * frac;
                float ty = cy - (float) Math.cos(a) * r * frac;
                float[] hsv = WheelProtocol.touchToHsv(tx, ty, cx, cy, r, 0, 1, dz);
                float[] m = WheelProtocol.markerXY(cx, cy, r, hsv[0], hsv[1]);
                float ex = cx + (float) Math.sin(a) * r * Math.min(1f, frac);
                float ey = cy - (float) Math.cos(a) * r * Math.min(1f, frac);
                if (!near(m[0], ex, 0.5f) || !near(m[1], ey, 0.5f)) inv = false;
            }
        }
        check("marker == clamped touch (96 pts)", inv);

        // HSV <-> RGB round-trips.
        check("red", WheelProtocol.hsvToColor(0, 1, 1) == 0xFFFF0000);
        check("green", WheelProtocol.hsvToColor(120, 1, 1) == 0xFF00FF00);
        check("blue", WheelProtocol.hsvToColor(240, 1, 1) == 0xFF0000FF);
        check("white center", WheelProtocol.hsvToColor(200, 0, 1) == 0xFFFFFFFF);
        check("black val0", WheelProtocol.hsvToColor(200, 1, 0) == 0xFF000000);
        boolean rt = true;
        for (int c : new int[]{0xFF256FFF, 0xFF95006D, 0xFF957500, 0xFF16A34A,
                               0xFFF97316, 0xFFDB2777, 0xFF0E9594, 0xFF7C3AED}) {
            float[] hsv = WheelProtocol.colorToHsv(c);
            int back = WheelProtocol.hsvToColor(hsv[0], hsv[1], hsv[2]);
            for (int sh : new int[]{16, 8, 0})
                if (Math.abs(((back >> sh) & 255) - ((c >> sh) & 255)) > 1) rt = false;
        }
        check("rgb->hsv->rgb roundtrip", rt);
        // Justin's video color: #95006D is hue ~316, sat 1, val .58.
        float[] v = WheelProtocol.colorToHsv(0xFF95006D);
        check("video color hsv", hueDiff(v[0], 316) < 2 && near(v[1], 1, 0.01f) && near(v[2], 0.58f, 0.01f));

        // Hue normalization.
        check("normalize", near(WheelProtocol.normalizeHue(-90), 270, 0.001f)
                && near(WheelProtocol.normalizeHue(450), 90, 0.001f));

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
