import com.tookus.irremote.AnimProtocol;

/** UI animation policy tests (v6.7): toggle + reduced-motion gating,
 *  push direction inference, parallax offsets, stagger caps. */
public class TestAnim {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    static boolean near(float a, float b) { return Math.abs(a - b) < 0.01f; }

    public static void main(String[] args) {
        // Toggle + system animator scale (reduced motion).
        check("on + scale 1", AnimProtocol.enabled(true, 1f));
        check("on + scale 0.5", AnimProtocol.enabled(true, 0.5f));
        check("on + scale 0 = reduced motion off", !AnimProtocol.enabled(true, 0f));
        check("toggle off", !AnimProtocol.enabled(false, 1f));
        check("toggle off + scale 0", !AnimProtocol.enabled(false, 0f));
        check("NaN scale treated as reduced", !AnimProtocol.enabled(true, Float.NaN));
        check("negative scale treated as reduced", !AnimProtocol.enabled(true, -1f));

        // Screen transition gating: refreshes and first screen never slide.
        check("nav animates", AnimProtocol.shouldAnimateScreen(true, false, true, 1080));
        check("refresh never slides", !AnimProtocol.shouldAnimateScreen(true, true, true, 1080));
        check("first screen no slide", !AnimProtocol.shouldAnimateScreen(true, false, false, 1080));
        check("disabled no slide", !AnimProtocol.shouldAnimateScreen(false, false, true, 1080));
        check("zero width no slide", !AnimProtocol.shouldAnimateScreen(true, false, true, 0));

        // Direction inference.
        check("explicit back wins", AnimProtocol.resolveDirection(
                AnimProtocol.DIR_BACK, true, false) == AnimProtocol.DIR_BACK);
        check("explicit forward wins", AnimProtocol.resolveDirection(
                AnimProtocol.DIR_FORWARD, false, true) == AnimProtocol.DIR_FORWARD);
        check("home -> pad forward", AnimProtocol.resolveDirection(
                AnimProtocol.DIR_NONE, true, false) == AnimProtocol.DIR_FORWARD);
        check("pad -> home back", AnimProtocol.resolveDirection(
                AnimProtocol.DIR_NONE, false, true) == AnimProtocol.DIR_BACK);
        check("home -> home fade", AnimProtocol.resolveDirection(
                AnimProtocol.DIR_NONE, true, true) == AnimProtocol.DIR_NONE);
        check("deep -> deep forward", AnimProtocol.resolveDirection(
                AnimProtocol.DIR_NONE, false, false) == AnimProtocol.DIR_FORWARD);
        check("garbage request inferred", AnimProtocol.resolveDirection(
                99, false, true) == AnimProtocol.DIR_BACK);

        // Push-over offsets: incoming from full width, outgoing parallax.
        check("forward enter +w", near(AnimProtocol.enterOffsetX(AnimProtocol.DIR_FORWARD, 1000), 1000));
        check("back enter -w", near(AnimProtocol.enterOffsetX(AnimProtocol.DIR_BACK, 1000), -1000));
        check("fade enter 0", near(AnimProtocol.enterOffsetX(AnimProtocol.DIR_NONE, 1000), 0));
        check("forward exit parallax", near(AnimProtocol.exitOffsetX(AnimProtocol.DIR_FORWARD, 1000), -280));
        check("back exit parallax", near(AnimProtocol.exitOffsetX(AnimProtocol.DIR_BACK, 1000), 280));
        check("negative width clamped", near(AnimProtocol.enterOffsetX(AnimProtocol.DIR_FORWARD, -5), 0));

        // Stagger: step, cap, total stays snappy.
        check("stagger 0", AnimProtocol.staggerDelayMs(0) == 0);
        check("stagger negative", AnimProtocol.staggerDelayMs(-3) == 0);
        check("stagger 1 step", AnimProtocol.staggerDelayMs(1) == AnimProtocol.STAGGER_STEP_MS);
        check("stagger capped", AnimProtocol.staggerDelayMs(50)
                == AnimProtocol.STAGGER_MAX * AnimProtocol.STAGGER_STEP_MS);
        check("entrance total capped < 500ms", AnimProtocol.entranceTotalMs(50) < 500);
        check("entrance empty", AnimProtocol.entranceTotalMs(0) == 0);

        // Durations in the tasteful 200-300ms band; press is quicker.
        check("screen 200-300", AnimProtocol.SCREEN_MS >= 200 && AnimProtocol.SCREEN_MS <= 300);
        check("enter 200-300", AnimProtocol.ENTER_MS >= 200 && AnimProtocol.ENTER_MS <= 300);
        check("dialog 200-300", AnimProtocol.DIALOG_MS >= 200 && AnimProtocol.DIALOG_MS <= 300);
        check("press quicker", AnimProtocol.PRESS_MS < AnimProtocol.SCREEN_MS);
        check("press scale subtle", AnimProtocol.PRESS_SCALE > 0.9f && AnimProtocol.PRESS_SCALE < 1f);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
