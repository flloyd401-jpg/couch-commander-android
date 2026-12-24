import com.tookus.irremote.TextFit;

/**
 * Deterministic text-fit tests: simulate Paint measurement as
 * widthDp = chars * avgAdvanceEm * sizeSp * fontScale (+ letter spacing
 * and italic overhang reserves, mirroring FitTextView.refit), then assert
 * the fitted size's rendered width fits the available dp for every
 * screen width 320-480dp and fontScale 1.0-1.5.
 */
public class TestTextFit {
    static int fails = 0;
    static void check(String n, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + n);
        if (!ok) fails++;
    }

    /** Rendered width (dp) of text at sizeSp, incl. reserves refit() adds. */
    static float renderedDp(String s, float sizeSp, float fontScale,
                            float avgEm, float letterSpacingEm, float padDp) {
        float px = sizeSp * fontScale; // dp-equivalent of sp at this fontScale
        return s.length() * avgEm * px
                + Math.abs(letterSpacingEm) * px * s.length()
                + px * 0.16f + padDp;
    }

    /** Fit s (maxSp) into availDp; return rendered width at fitted size. */
    static float fitRendered(String s, float maxSp, float minSp, float availDp,
                             float fontScale, float avgEm, float lsEm, float padDp) {
        float measured = renderedDp(s, maxSp, fontScale, avgEm, lsEm, 0);
        float size = TextFit.fittedSizeSp(measured, availDp, maxSp, minSp, padDp);
        return renderedDp(s, size, fontScale, avgEm, lsEm, padDp);
    }

    public static void main(String[] a) {
        // Basic math
        check("fits already -> max", TextFit.fittedSizeSp(100, 200, 40, 18) == 40);
        check("half width -> half size", Math.abs(TextFit.fittedSizeSp(200, 100, 40, 18) - 20) < 0.01);
        check("below min keeps shrinking (no clip)",
                TextFit.fittedSizeSp(400, 100, 40, 18) == 10);
        check("zero avail -> max", TextFit.fittedSizeSp(100, 0, 40, 18) == 40);
        check("buddy narrow", TextFit.buddyDp(320) == 67);
        check("buddy wide capped", TextFit.buddyDp(800) == 80);
        check("hero avail 360", Math.abs(TextFit.heroTitleAvailDp(360, 1f)
                - (320 - 76 - 48 - 14)) < 0.01);

        float[] fontScales = {1.0f, 1.15f, 1.3f, 1.5f};
        float[] densityScales = {0.9f, 1.0f, 1.12f}; // button-size settings
        boolean heroOk = true, tagOk = true, cardOk = true, padOk = true;
        String worst = "";
        for (int w = 320; w <= 480; w += 8) {
            for (float fs : fontScales) {
                for (float ds : densityScales) {
                    float heroAvail = TextFit.heroTitleAvailDp(w, ds);
                    float heroMax = TextFit.heroTitleMaxSp(heroAvail);
                    // "Commander": 9 chars, black italic ~0.64em avg advance
                    float r = fitRendered("Commander", heroMax, 18, heroAvail, fs, 0.64f, 0.005f, 0);
                    if (r > heroAvail + 0.5f) { heroOk = false; worst = "hero w=" + w + " fs=" + fs + " ds=" + ds + " r=" + r + " avail=" + heroAvail; }
                    // Tagline pill: 16 chars bold ~0.62em, 0.12em spacing, 16dp padding
                    r = fitRendered("UNIVERSAL REMOTE", 11, 7, heroAvail, fs, 0.62f, 0.12f, 16);
                    if (r > heroAvail + 0.5f) { tagOk = false; worst = "tag w=" + w + " fs=" + fs + " r=" + r + " avail=" + heroAvail; }
                    // Card name from Justin's screenshot: 21 chars bold ~0.55em
                    float cardAvail = TextFit.cardNameAvailDp(w, ds);
                    r = fitRendered("Living room sound bar", 18, 10, cardAvail, fs, 0.55f, 0f, 0);
                    if (r > cardAvail + 0.5f) { cardOk = false; worst = "card w=" + w + " fs=" + fs + " ds=" + ds + " r=" + r + " avail=" + cardAvail; }
                    // Pad title, long name
                    float padAvail = TextFit.padTitleAvailDp(w, ds);
                    r = fitRendered("Living room sound bar", 26, 13, padAvail, fs, 0.55f, 0f, 0);
                    if (r > padAvail + 0.5f) { padOk = false; worst = "pad w=" + w + " fs=" + fs + " r=" + r + " avail=" + padAvail; }
                }
            }
        }
        check("Commander fits 320-480dp x fs1.0-1.5 " + worst, heroOk);
        check("tagline pill fits all widths/fontScales", tagOk);
        check("card name fits all widths/fontScales", cardOk);
        check("pad title fits all widths/fontScales", padOk);

        // Justin's case: ~360dp, large font 1.3 — fitted hero size sane
        float avail = TextFit.heroTitleAvailDp(360, 1f);
        float max = TextFit.heroTitleMaxSp(avail);
        float measured = renderedDp("Commander", max, 1.3f, 0.64f, 0.005f, 0);
        float size = TextFit.fittedSizeSp(measured, avail, max, 18);
        System.out.println("Justin case: avail=" + avail + "dp max=" + max
                + "sp fitted=" + size + "sp rendered="
                + renderedDp("Commander", size, 1.3f, 0.64f, 0.005f, 0) + "dp");
        check("Justin hero size readable (>=18sp)", size >= 18);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
