package com.tookus.irremote;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure matching logic for linking an IR device to its network
 * counterpart (Smart TV / smart light) so the home card can show
 * real, network-fetched power state while controls stay IR.
 * No Android dependencies: unit-tested in tools/TestLink.java.
 */
public final class LinkProtocol {
    private LinkProtocol() {}

    /** Words that carry no identity for matching. */
    static final String[] STOP = {
        "tv", "television", "smart", "remote", "the", "a", "an", "my",
        "device", "roku", "fire", "android", "google", "lg", "webos",
        "samsung", "insignia", "tcl", "skyworth", "polaroid", "hisense",
        "amazon", "vizio", "sony", "philips", "toshiba", "sharp"
    };

    public static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Identity tokens of a name: normalized, stop-words removed,
     *  "livingroom" split so it matches "Living Room". */
    public static Set<String> tokens(String name) {
        Set<String> out = new LinkedHashSet<>();
        String n = norm(name)
                .replace("livingroom", "living room")
                .replace("bedroom", "bed room")
                .replace("gameroom", "game room");
        for (String t : n.split(" ")) {
            if (t.isEmpty()) continue;
            boolean stop = false;
            for (String s : STOP) if (s.equals(t)) { stop = true; break; }
            if (!stop) out.add(t);
        }
        return out;
    }

    /** Platforms a brand's smart TVs commonly run. Empty = unknown. */
    public static List<String> brandPlatforms(String brand, String model) {
        String b = norm(brand) + " " + norm(model);
        List<String> out = new ArrayList<>();
        if (b.contains("samsung")) out.add("samsung");
        else if (b.contains("lg")) out.add("lg");
        else if (b.contains("insignia") || b.contains("amazon")) {
            out.add("firetv"); out.add("roku");
        } else if (b.contains("tcl")) {
            out.add("roku"); out.add("androidtv"); out.add("firetv");
        } else if (b.contains("skyworth") || b.contains("sky worth")) {
            out.add("androidtv"); out.add("roku");
        } else if (b.contains("polaroid")) {
            out.add("roku"); out.add("androidtv"); out.add("firetv");
        } else if (b.contains("hisense")) {
            out.add("androidtv"); out.add("roku"); out.add("firetv");
        } else if (b.contains("roku")) out.add("roku");
        else if (b.contains("fire")) out.add("firetv");
        else if (b.contains("sony") || b.contains("philips")
                || b.contains("toshiba") || b.contains("sharp")
                || b.contains("vizio")) {
            out.add("androidtv"); out.add("firetv"); out.add("roku");
        }
        return out;
    }

    public static String platformLabel(String platform) {
        if (platform == null) return "";
        switch (platform) {
            case "roku": return "Roku";
            case "firetv": return "Fire TV";
            case "androidtv": return "Android TV";
            case "samsung": return "Samsung";
            case "lg": return "LG webOS";
            default: return platform;
        }
    }

    /**
     * Score how likely candidate is the same physical device as the
     * IR device. Higher = better. Reasons are appended human-readable
     * for the picker ("same room", "name matches", "TCL runs Roku").
     * roomNamesA/B: room names each device belongs to (may be empty).
     */
    public static int score(String irName, String irBrand, String irModel,
                            String irType, List<String> irRooms,
                            String candName, String candBrand,
                            String candPlatform, boolean candIsLight,
                            List<String> candRooms, List<String> reasons) {
        int score = 0;
        Set<String> a = tokens(irName), b = tokens(candName);
        int shared = 0;
        for (String t : a) if (b.contains(t)) shared++;
        if (shared > 0) {
            score += 40 * shared;
            if (reasons != null) reasons.add("name matches");
        }
        if (!a.isEmpty() && a.equals(b)) score += 25;
        if (!norm(irName).isEmpty() && norm(irName).equals(norm(candName))) score += 25;
        // Same room is a strong signal for a TV pair.
        if (irRooms != null && candRooms != null) {
            for (String r : irRooms)
                for (String r2 : candRooms)
                    if (norm(r).equals(norm(r2)) && !norm(r).isEmpty()) {
                        score += 35;
                        if (reasons != null && !reasons.contains("same room"))
                            reasons.add("same room");
                    }
        }
        // Brand -> platform fit (Livingroom TCL <-> Roku, Lucas's
        // Insignia <-> Fire TV, SkyWorth <-> Android TV...).
        List<String> plats = brandPlatforms(irBrand, irModel);
        if (candPlatform != null && plats.contains(candPlatform)) {
            score += 30;
            if (reasons != null) reasons.add(
                    irBrand + " TVs run " + platformLabel(candPlatform));
        }
        if (!norm(irBrand).isEmpty() && norm(irBrand).equals(norm(candBrand))) {
            score += 20;
            if (reasons != null) reasons.add("same brand");
        }
        // A TV remote almost certainly pairs with a Smart TV, not a
        // light; a light-ish IR device pairs the other way.
        boolean irIsTv = irType != null && (irType.equals("TV")
                || irType.equals("Streaming") || irType.equals("Cable Box"));
        if (irIsTv && !candIsLight) score += 15;
        if (irIsTv && candIsLight) score -= 60;
        if (!irIsTv && candIsLight) score += 5;
        return score;
    }

    /** Confident enough to banner-suggest on home. */
    public static boolean confident(int score) { return score >= 70; }
}
