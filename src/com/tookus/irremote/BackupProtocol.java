package com.tookus.irremote;

import java.util.List;
import java.util.regex.Pattern;

/** Pure helpers for backup export/import + list reordering (unit-tested).
 *  Backups never carry secrets: API keys, pairing tokens and the ADB
 *  identity stay on the phone (they're encrypted at rest and re-pairing
 *  is one prompt). */
public final class BackupProtocol {
    public static final String MARKER = "\"couchCommanderBackup\"";
    private static final Pattern SECRET_FIELD = Pattern.compile(
            "\"(token|apiKey|api_key|govee_api_key|adb_keypair|adb_priv|adb_pub"
            + "|hue_user_[^\"]*|razer_uri_[^\"]*|tv_[^\"]*)\"\\s*:\\s*\"[^\"]*\"\\s*,?");

    private BackupProtocol() {}

    public static boolean isBackup(String json) {
        return json != null && json.contains(MARKER) && json.contains("\"saved\"");
    }

    /** Remove secret string fields (tokens/keys) from a JSON document. */
    public static String stripSecrets(String json) {
        if (json == null) return "";
        String out = SECRET_FIELD.matcher(json).replaceAll("");
        // clean up a possible dangling comma before a closing brace/bracket
        out = out.replaceAll(",\\s*([}\\]])", "$1");
        return out;
    }

    /** Move item at idx by delta (-1/+1); returns new index or -1 if no-op. */
    public static int move(List<?> list, int idx, int delta) {
        int to = idx + delta;
        if (idx < 0 || idx >= list.size() || to < 0 || to >= list.size()) return -1;
        Object item = list.remove(idx);
        @SuppressWarnings("unchecked")
        List<Object> raw = (List<Object>) list;
        raw.add(to, item);
        return to;
    }

    /** Dedupe key for merge-import: same name+brand+type (or ip) = same device. */
    public static String dedupeKey(String name, String brand, String typeOrIp) {
        return (name + "|" + brand + "|" + typeOrIp).toLowerCase(java.util.Locale.US).trim();
    }
}
