package com.tookus.irremote;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Pure helpers for "Report an issue" (unit-tested in
 *  tools/TestReport.java). No Android, no networking.
 *
 *  Why a prefilled link instead of filing the issue directly: the
 *  GitHub API needs a token to create an issue, and any token baked
 *  into the APK could be extracted by anyone who downloads the app
 *  (spam/abuse until GitHub revokes it). So the app builds the whole
 *  issue -- title, the user's description, and full diagnostics --
 *  into a github.com "new issue" URL and opens it; the user reviews
 *  it and taps Submit (signing in to GitHub once if needed). Nothing
 *  is sent before that tap, and no secret ships in the app. */
public final class ReportProtocol {
    public static final String REPO_SLUG =
            "flloyd401-jpg/couch-commander-android";
    public static final String NEW_ISSUE_URL =
            "https://github.com/" + REPO_SLUG + "/issues/new";
    /** Keep the whole URL comfortably inside browser/GitHub limits.
     *  Diagnostics are truncated (and marked) to fit. */
    public static final int MAX_URL_LENGTH = 6000;
    static final int MAX_TITLE_LENGTH = 110;
    static final int MAX_DESCRIPTION_LENGTH = 2000;
    static final String TRUNCATED_MARKER =
            "\n... [diagnostics truncated to fit the GitHub link -- "
            + "use Copy report in the app for the full text]";

    private ReportProtocol() {}

    /** RFC 3986 percent-encoding (space -> %20, not '+', so the
     *  title/body survive every browser and the GitHub app). */
    public static String urlEncode(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() * 2);
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            boolean unreserved = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~';
            if (unreserved) out.append((char) c);
            else out.append('%')
                    .append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                    .append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
        }
        return out.toString();
    }

    private static final Pattern JSON_SECRET = Pattern.compile(
            "(?i)(\"(?:api[_-]?key|access[_-]?token|auth[_-]?token|token"
            + "|password|passwd|secret|client[_-]?secret|local[_-]?key"
            + "|authorization)\"\\s*:\\s*\")[^\"]*(\")");
    private static final Pattern ASSIGNED_SECRET = Pattern.compile(
            "(?i)\\b(api[_-]?key|access[_-]?token|auth[_-]?token|token"
            + "|password|passwd|secret|client[_-]?secret|local[_-]?key"
            + "|key)(\\s*[:=]\\s*)[^\\s,;\"']+");
    private static final Pattern BEARER = Pattern.compile(
            "(?i)\\b(Bearer)\\s+[^\\s,;\"']+");
    private static final Pattern KNOWN_TOKEN_SHAPE = Pattern.compile(
            "\\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{20,}\\b"
            + "|\\bgithub_pat_[A-Za-z0-9_]{20,}\\b"
            + "|\\bsk-[A-Za-z0-9]{20,}\\b");

    /** Defensive scrub: diagnostics should never contain secrets
     *  (pairing tokens/keys are stored separately and never logged),
     *  but a report goes to a public tracker, so anything that even
     *  looks like a key/token/password value is blanked first. */
    public static String redact(String s) {
        if (s == null) return "";
        String out = JSON_SECRET.matcher(s).replaceAll("$1[redacted]$2");
        out = ASSIGNED_SECRET.matcher(out).replaceAll("$1$2[redacted]");
        out = BEARER.matcher(out).replaceAll("$1 [redacted]");
        out = KNOWN_TOKEN_SHAPE.matcher(out).replaceAll("[redacted]");
        return out;
    }

    /** "[Android 7.39] <first line of the description>", or the
     *  plain fallback when the user typed nothing. */
    public static String titleFor(String description, String version) {
        String v = version == null || version.trim().isEmpty()
                ? "?" : version.trim();
        String first = "";
        if (description != null) {
            for (String line : description.split("\n")) {
                if (!line.trim().isEmpty()) { first = line.trim(); break; }
            }
        }
        if (first.isEmpty()) return "[Android " + v + "] Issue report";
        String title = "[Android " + v + "] " + first;
        if (title.length() > MAX_TITLE_LENGTH)
            title = title.substring(0, MAX_TITLE_LENGTH - 1).trim() + "\u2026";
        return title;
    }

    private static String cleanDescription(String description) {
        String d = description == null ? "" : redact(description.trim());
        if (d.isEmpty()) d = "(no description -- see diagnostics below)";
        if (d.length() > MAX_DESCRIPTION_LENGTH)
            d = d.substring(0, MAX_DESCRIPTION_LENGTH)
                    + "\n... [description truncated]";
        return d;
    }

    private static String bodyWith(String description, String diagnostics,
                                   String version, boolean truncated) {
        String diag = redact(diagnostics == null ? "" : diagnostics.trim());
        // Keep the code fence intact whatever the log contains.
        diag = diag.replace("```", "` ` `");
        StringBuilder sb = new StringBuilder();
        sb.append(cleanDescription(description));
        sb.append("\n\n---\nDiagnostics (auto-attached by Couch Commander ")
          .append(version == null ? "" : version.trim())
          .append(" -- device names and LAN IPs included; "
                  + "review before submitting):\n```\n");
        sb.append(diag);
        if (truncated) sb.append(TRUNCATED_MARKER);
        sb.append("\n```\n");
        return sb.toString();
    }

    /** Full report text for Copy / Share (never truncated). */
    public static String reportText(String description, String diagnostics,
                                    String version) {
        return titleFor(description, version) + "\n\n"
                + bodyWith(description, diagnostics, version, false);
    }

    /** Prefilled GitHub new-issue URL: title + body + bug label,
     *  diagnostics truncated (marked) so the URL fits the cap. */
    public static String issueUrl(String description, String diagnostics,
                                  String version) {
        String title = titleFor(description, version);
        String diag = diagnostics == null ? "" : diagnostics;
        String url = buildUrl(title,
                bodyWith(description, diag, version, false));
        if (url.length() <= MAX_URL_LENGTH) return url;
        // Binary-search the longest diagnostics prefix that fits.
        int lo = 0, hi = diag.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            String candidate = buildUrl(title, bodyWith(
                    description, diag.substring(0, mid), version, true));
            if (candidate.length() <= MAX_URL_LENGTH) lo = mid;
            else hi = mid - 1;
        }
        return buildUrl(title, bodyWith(
                description, diag.substring(0, lo), version, true));
    }

    private static String buildUrl(String title, String body) {
        return NEW_ISSUE_URL + "?title=" + urlEncode(title)
                + "&body=" + urlEncode(body) + "&labels=bug";
    }
}
