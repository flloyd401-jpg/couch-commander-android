package com.tookus.irremote;

import java.util.List;

/** Pure helpers for hold-and-drag reordering of the home device/light
 *  lists (unit-tested; MainActivity owns the touch/animation side). */
public final class ReorderProtocol {
    private ReorderProtocol() {}

    /** Move item from one index to another (any distance); returns the
     *  destination index, or -1 if either index is out of range.
     *  Same-index is a valid no-op returning that index. */
    public static int moveTo(List<?> list, int from, int to) {
        if (list == null || from < 0 || from >= list.size()
                || to < 0 || to >= list.size()) return -1;
        if (from == to) return from;
        Object item = list.remove(from);
        @SuppressWarnings("unchecked")
        List<Object> raw = (List<Object>) list;
        raw.add(to, item);
        return to;
    }

    /** Insertion index for the dragged card: how many OTHER cards have
     *  their (original, pre-drag) center above the dragged card's current
     *  center. Result is in [0, centers.length-1] — the index the dragged
     *  item would occupy if dropped now. */
    public static int targetIndex(float[] centers, int from, float draggedCenter) {
        if (centers == null || centers.length == 0) return 0;
        int target = 0;
        for (int i = 0; i < centers.length; i++) {
            if (i == from) continue;
            if (centers[i] < draggedCenter) target++;
        }
        return Math.max(0, Math.min(centers.length - 1, target));
    }

    /** Vertical shift a non-dragged card should animate to so the gap
     *  follows the dragged card: cards between the old and new slot move
     *  one slot (dragged height + margin) toward the vacated space. */
    public static float offsetFor(int i, int from, int target, float slotPx) {
        if (i == from) return 0f;
        if (from < target && i > from && i <= target) return -slotPx;
        if (target < from && i >= target && i < from) return slotPx;
        return 0f;
    }

    /** Edge auto-scroll step (px/frame) for a finger at rawY while the
     *  scroll viewport spans [viewTop, viewBottom] on screen: negative
     *  scrolls up near the top edge, positive down near the bottom,
     *  0 in the middle. Speed ramps up the closer to the edge. */
    public static int autoScrollStep(float rawY, int viewTop, int viewBottom,
                                     int edgePx, int maxStepPx) {
        if (edgePx <= 0 || maxStepPx <= 0) return 0;
        if (rawY < viewTop + edgePx) {
            float depth = Math.min(1f, (viewTop + edgePx - rawY) / edgePx);
            return -Math.max(1, Math.round(maxStepPx * depth));
        }
        if (rawY > viewBottom - edgePx) {
            float depth = Math.min(1f, (rawY - (viewBottom - edgePx)) / edgePx);
            return Math.max(1, Math.round(maxStepPx * depth));
        }
        return 0;
    }
}
