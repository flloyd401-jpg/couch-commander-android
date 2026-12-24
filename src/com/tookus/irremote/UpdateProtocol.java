package com.tookus.irremote;

import java.util.Locale;

/** Pure helpers for GitHub-release update checking (unit-tested in
 *  tools/TestUpdate.java). Networking / UI live in MainActivity; this
 *  class only decides versions, assets and text so it stays testable
 *  on a plain JVM like the other *Protocol classes. */
public final class UpdateProtocol {
    /** The one place the update source is named. Change this slug if
     *  the repo is ever renamed/moved and everything else follows. */
    public static final String REPO_SLUG = "flloyd401-jpg/couch-commander-android";
    public static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/" + REPO_SLUG + "/releases/latest";
    /** Latest two releases in one call, so the update prompt can show
     *  what's new in the newest release and, underneath it, the
     *  previous release's notes too. Drafts/prereleases in the list
     *  are filtered out by selectReleaseIndexes (the /latest endpoint
     *  skipped those, and the prompt keeps that behavior). */
    public static final String RELEASES_URL =
            "https://api.github.com/repos/" + REPO_SLUG
                    + "/releases?per_page=2";
    public static final String RELEASES_PAGE_URL =
            "https://github.com/" + REPO_SLUG + "/releases";
    /** Auto-check delay after launch: late enough to never fight the
     *  first screen / a widget deep link, soon enough to be noticed. */
    public static final long AUTO_CHECK_DELAY_MS = 40000L;

    private UpdateProtocol() {}

    /** "v7.1" / " V7.1.2 " -> "7.1" / "7.1.2". Null-safe. */
    public static String normalizeVersion(String tag) {
        if (tag == null) return "";
        String v = tag.trim();
        if (v.length() > 1 && (v.charAt(0) == 'v' || v.charAt(0) == 'V')
                && Character.isDigit(v.charAt(1)))
            v = v.substring(1).trim();
        return v;
    }

    /** Numeric dotted compare ("7.10" > "7.9", "7.1" == "7.1.0").
     *  A "-beta"-style suffix makes a version older than the plain
     *  release with the same numbers (semver rule); build metadata
     *  after '+' is ignored. Unparseable input compares as 0. */
    public static int compareVersions(String a, String b) {
        String[] pa = splitVersion(a), pb = splitVersion(b);
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            long va = i < pa.length ? leadingNumber(pa[i]) : 0;
            long vb = i < pb.length ? leadingNumber(pb[i]) : 0;
            if (va != vb) return va < vb ? -1 : 1;
        }
        boolean preA = hasPrerelease(a), preB = hasPrerelease(b);
        if (preA != preB) return preA ? -1 : 1;
        return 0;
    }

    public static boolean isNewer(String remoteTag, String currentVersion) {
        String remote = normalizeVersion(remoteTag);
        if (remote.isEmpty() || leadingNumber(remote) == 0
                && !remote.startsWith("0"))
            return false; // garbage tag: never prompt
        return compareVersions(remote, normalizeVersion(currentVersion)) > 0;
    }

    private static String[] splitVersion(String v) {
        String s = normalizeVersion(v);
        int cut = s.length();
        int dash = s.indexOf('-'); if (dash >= 0) cut = Math.min(cut, dash);
        int plus = s.indexOf('+'); if (plus >= 0) cut = Math.min(cut, plus);
        return s.substring(0, cut).split("\\.");
    }

    private static boolean hasPrerelease(String v) {
        String s = normalizeVersion(v);
        int dash = s.indexOf('-'), plus = s.indexOf('+');
        return dash >= 0 && (plus < 0 || dash < plus) && dash < s.length() - 1;
    }

    private static long leadingNumber(String segment) {
        if (segment == null) return 0;
        long value = 0; boolean any = false;
        for (int i = 0; i < segment.length(); i++) {
            char c = segment.charAt(i);
            if (c < '0' || c > '9') break;
            any = true;
            value = value * 10 + (c - '0');
            if (value > 1000000000L) break; // absurd segment: stop growing
        }
        return any ? value : 0;
    }

    public static boolean isApkAsset(String name) {
        return name != null
                && name.trim().toLowerCase(Locale.US).endsWith(".apk");
    }

    /** Index of the APK asset to install, or -1 if the release has
     *  none. With several APKs, prefer one named for the app and
     *  avoid debug builds; otherwise take the first APK. */
    public static int pickApkIndex(String[] assetNames) {
        if (assetNames == null) return -1;
        int first = -1, firstNonDebug = -1;
        for (int i = 0; i < assetNames.length; i++) {
            if (!isApkAsset(assetNames[i])) continue;
            String n = assetNames[i].toLowerCase(Locale.US);
            if (first < 0) first = i;
            boolean debug = n.contains("debug");
            if (!debug && firstNonDebug < 0) firstNonDebug = i;
            if (!debug && (n.contains("couch") || n.contains("commander")))
                return i;
        }
        return firstNonDebug >= 0 ? firstNonDebug : first;
    }

    /** Release-notes summary for the update dialog: trimmed, runs of
     *  blank lines collapsed, cut at a word boundary with an ellipsis. */
    public static String truncateNotes(String body, int maxChars) {
        if (body == null) return "";
        String s = body.replace("\r\n", "\n").trim()
                .replaceAll("\n{3,}", "\n\n");
        if (s.length() <= maxChars) return s;
        int cut = s.lastIndexOf(' ', maxChars);
        if (cut < maxChars / 2) cut = maxChars;
        return s.substring(0, cut).trim() + "\u2026";
    }

    /** Indexes {latest, previous} of the first two stable (non-draft,
     *  non-prerelease) releases in API order (newest first), or -1
     *  where there is none. Null-safe. */
    public static int[] selectReleaseIndexes(boolean[] draft,
            boolean[] prerelease) {
        int[] picked = {-1, -1};
        if (draft == null || prerelease == null) return picked;
        int n = Math.min(draft.length, prerelease.length);
        for (int i = 0; i < n; i++) {
            if (draft[i] || prerelease[i]) continue;
            if (picked[0] < 0) picked[0] = i;
            else { picked[1] = i; break; }
        }
        return picked;
    }

    /** GitHub release body (Markdown) -> plain readable text for the
     *  scrollable update dialog: heading markers, bold/italic/code
     *  ticks, links and images stripped to their text, list markers
     *  become bullets, rules/blockquotes dropped, blank-line runs
     *  collapsed. Long bodies are cut at a word boundary (the dialog
     *  scrolls, so the cap is generous). */
    public static String formatReleaseNotes(String body, int maxChars) {
        if (body == null) return "";
        String[] lines = body.replace("\r\n", "\n")
                .replace('\r', '\n').split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.matches("([-*_])\\1{2,}")) continue; // --- rule
            line = line.replaceFirst("^#{1,6}\\s+", "");    // ## Heading
            line = line.replaceFirst("^>\\s?", "");          // > quote
            line = line.replaceFirst("^[-*+]\\s+", "\u2022 "); // - item
            line = line.replaceAll("!\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
            line = line.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");
            line = line.replaceAll("\\*\\*([^*]+)\\*\\*", "$1");
            line = line.replaceAll("__([^_]+)__", "$1");
            line = line.replaceAll("\\*([^*]+)\\*", "$1");
            line = line.replace("`", "");
            out.append(line).append('\n');
        }
        return truncateNotes(out.toString(), maxChars);
    }

    /** GitHub asset digest "sha256:<hex>" -> lowercase hex, or ""
     *  when absent/malformed (older assets have no digest). */
    public static String sha256FromDigest(String digest) {
        if (digest == null) return "";
        String d = digest.trim().toLowerCase(Locale.US);
        if (!d.startsWith("sha256:")) return "";
        String hex = d.substring(7).trim();
        if (hex.length() != 64) return "";
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')))
                return "";
        }
        return hex;
    }

    public static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    /** Safe local file name for a downloaded update APK. */
    public static String apkFileName(String version) {
        String v = normalizeVersion(version)
                .replaceAll("[^A-Za-z0-9._-]", "_");
        if (v.isEmpty()) v = "latest";
        return "couch-commander-" + v + ".apk";
    }
}
