package com.tookus.irremote;

/**
 * Deterministic text-fit math (pure Java, unit-tested).
 *
 * Android's autosize TextView stops shrinking at its configured minimum
 * size; at large system font scales that minimum can still be wider than
 * the available space, so the text clips ("Commander" -> "Comman").
 * Here we measure the text at the maximum size with Paint and scale the
 * size down by exactly avail/measured, so the result always fits —
 * on any screen width and any font scale.
 */
public final class TextFit {
    private TextFit() {}

    /** Absolute floor: below this text is unreadable; still returned if
     *  that is what fitting requires (clipping is worse). */
    public static final float ABS_MIN_SP = 5f;

    /**
     * Size (sp) at which text measured {@code measuredAtMaxPx} wide at
     * {@code maxSp} fits within {@code availPx}. {@code minSp} is a
     * preferred floor only — if even minSp is too wide we keep shrinking
     * (that is the whole point: never clip).
     */
    public static float fittedSizeSp(float measuredAtMaxPx, float availPx,
                                     float maxSp, float minSp) {
        return fittedSizeSp(measuredAtMaxPx, availPx, maxSp, minSp, 0f);
    }

    /**
     * As above, with {@code fixedPx} of non-scaling width (view padding)
     * reserved first — padding does not shrink with the text, so scaling
     * it along with the measured width would overflow slightly.
     */
    public static float fittedSizeSp(float measuredAtMaxPx, float availPx,
                                     float maxSp, float minSp, float fixedPx) {
        if (maxSp <= 0) return ABS_MIN_SP;
        float textAvail = availPx - Math.max(0f, fixedPx);
        if (measuredAtMaxPx <= 0 || textAvail <= 0) return maxSp;
        if (measuredAtMaxPx <= textAvail) return maxSp;
        float scaled = maxSp * (textAvail / measuredAtMaxPx);
        return Math.max(ABS_MIN_SP, scaled);
    }

    /** Buddy icon size (dp) for the hero header: prominent on wide
     *  screens, smaller on narrow ones so the title keeps room. */
    public static int buddyDp(int screenWidthDp) {
        return Math.max(60, Math.min(80, Math.round(screenWidthDp * 0.21f)));
    }

    /** Gear tap target (dp) in the hero header. */
    public static final int GEAR_DP = 48;
    /** Titles column left+right padding (dp). */
    public static final int TITLE_PAD_DP = 14;

    /**
     * Width (dp) available to the hero title lines: content column
     * (capped at 680dp for tablets/foldables, root side padding 20dp
     * scaled by the button-size setting) minus buddy, gear and the
     * titles padding.
     */
    public static float heroTitleAvailDp(int screenWidthDp, float densityScale) {
        float content = Math.min(screenWidthDp, 680) - 40f * densityScale;
        return content - buddyDp(screenWidthDp) - GEAR_DP - TITLE_PAD_DP;
    }

    /** Hero title maximum size (sp) before fit-scaling: big on wide
     *  screens, tamer where space is tight. */
    public static float heroTitleMaxSp(float titleAvailDp) {
        return Math.max(26f, Math.min(38f, titleAvailDp * 0.21f));
    }

    /**
     * Width (dp) available to a device/light card name: content column
     * minus card padding (18+18, button-size scaled), icon (54 scaled),
     * name column left padding (14 scaled) and power button (58 scaled).
     */
    public static float cardNameAvailDp(int screenWidthDp, float densityScale) {
        float content = Math.min(screenWidthDp, 680) - 40f * densityScale;
        return content - (36f + 54f + 14f + 58f) * densityScale;
    }

    /** Width (dp) available to a pad/light header title: content column
     *  minus back button (48 scaled) and pencil button (52 scaled). */
    public static float padTitleAvailDp(int screenWidthDp, float densityScale) {
        float content = Math.min(screenWidthDp, 680) - 40f * densityScale;
        return content - 100f * densityScale;
    }
}
