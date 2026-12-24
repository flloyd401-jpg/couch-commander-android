package com.tookus.irremote;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * EcoSmart / Hubspace (Home Depot, powered by Afero) -- v7.32.
 *
 * Research verdict: there is NO local/offline control path for
 * Hubspace devices. Afero's model is strictly device -> hub ->
 * cloud (Wi-Fi bulbs are their own hub; BLE ones relay through the
 * phone app / a hub); every public integration (Home Assistant
 * aioafero, Homebridge) is cloud_polling for the same reason. No
 * LAN protocol, no Matter/Zigbee/Z-Wave on EcoSmart Hubspace
 * bulbs. So the honest integration is the same cloud API the
 * Hubspace app itself uses, with the user's own Hubspace sign-in
 * entered in-app (password never stored; only the OAuth refresh
 * token is kept, encrypted via the AndroidKeyStore secret store).
 *
 * API (reverse-engineered, community-documented):
 *  - Auth: Keycloak at accounts.hubspaceconnect.com, realm "thd",
 *    client_id hubspace_android. Password grant works for some
 *    accounts; the app itself uses authorization-code + PKCE
 *    (redirect hubspace-app://loginredirect), which we fall back
 *    to by driving the same login form.
 *  - GET  https://api2.afero.net/v1/users/me
 *         -> accountAccess[0].account.accountId
 *  - GET  https://semantics2.afero.net/v1/accounts/{id}/
 *         metadevices?expansions=state
 *         -> metadevice list; typeId metadevice.device leaves,
 *            description.device.deviceClass "light" = bulbs,
 *            friendlyName = "GameRoom 1" etc.
 *  - GET/PUT .../metadevices/{childId}/state
 *         {"metadeviceId":..., "values":[{"functionClass":"power",
 *          "functionInstance":..., "lastUpdateTime":ms,
 *          "value":"on"}]}
 *    functionClasses for bulbs: power (on/off), brightness
 *    (0-100), color-temperature (Kelvin), color-rgb
 *    ({"color-rgb":{"r":..,"g":..,"b":..}}), color-mode
 *    (white/color). functionInstance is per-device-profile
 *    (e.g. power may be instance "light-power"), read from
 *    description.functions[] -- never hard-coded.
 *
 * Pure string logic only (no org.json) so tools/TestHubspace.java
 * can exercise it on the desktop JVM.
 */
public final class HubspaceProtocol {
    private HubspaceProtocol() {}

    public static final String PACKAGE = "io.afero.partner.hubspace";
    public static final String AUTH_BASE =
            "https://accounts.hubspaceconnect.com/auth/realms/thd";
    public static final String TOKEN_URL =
            AUTH_BASE + "/protocol/openid-connect/token";
    public static final String AUTH_URL =
            AUTH_BASE + "/protocol/openid-connect/auth";
    public static final String API_BASE = "https://api2.afero.net/v1";
    public static final String SEMANTICS_BASE =
            "https://semantics2.afero.net/v1";
    public static final String CLIENT_ID = "hubspace_android";
    public static final String REDIRECT_URI =
            "hubspace-app://loginredirect";

    // ---------- form encoding ----------
    public static String formEncode(String s) {
        StringBuilder sb = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~')
                sb.append((char) c);
            else sb.append('%').append(String.format("%02X", c));
        }
        return sb.toString();
    }
    public static String passwordGrantBody(String user, String pass) {
        return "grant_type=password&client_id=" + CLIENT_ID
                + "&username=" + formEncode(user)
                + "&password=" + formEncode(pass)
                + "&scope=" + formEncode("openid offline_access");
    }
    public static String refreshGrantBody(String refreshToken) {
        return "grant_type=refresh_token&client_id=" + CLIENT_ID
                + "&refresh_token=" + formEncode(refreshToken)
                + "&scope=" + formEncode(
                        "openid email offline_access profile");
    }
    public static String codeGrantBody(String code, String verifier) {
        return "grant_type=authorization_code&client_id=" + CLIENT_ID
                + "&code=" + formEncode(code)
                + "&redirect_uri=" + formEncode(REDIRECT_URI)
                + "&code_verifier=" + formEncode(verifier);
    }
    public static String loginFormBody(String user, String pass) {
        return "username=" + formEncode(user)
                + "&password=" + formEncode(pass)
                + "&credentialId=";
    }

    // ---------- PKCE ----------
    public static String codeVerifier() {
        byte[] raw = new byte[40];
        new SecureRandom().nextBytes(raw);
        return base64Url(raw).replaceAll("[^A-Za-z0-9]", "");
    }
    public static String codeChallenge(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.UTF_8));
            return base64Url(digest);
        } catch (Exception e) { return ""; }
    }
    /** Base64url without padding (java.util.Base64 is API 26+;
     *  this app runs on Android 4.4). */
    static String base64Url(byte[] in) {
        final String alpha = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
                + "abcdefghijklmnopqrstuvwxyz0123456789-_";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < in.length; i += 3) {
            int b0 = in[i] & 0xFF;
            int b1 = i + 1 < in.length ? in[i + 1] & 0xFF : 0;
            int b2 = i + 2 < in.length ? in[i + 2] & 0xFF : 0;
            sb.append(alpha.charAt(b0 >>> 2));
            sb.append(alpha.charAt(((b0 & 3) << 4) | (b1 >>> 4)));
            if (i + 1 < in.length)
                sb.append(alpha.charAt(((b1 & 0xF) << 2) | (b2 >>> 6)));
            if (i + 2 < in.length)
                sb.append(alpha.charAt(b2 & 0x3F));
        }
        return sb.toString();
    }
    public static String authPageUrl(String challenge) {
        return AUTH_URL + "?response_type=code&client_id=" + CLIENT_ID
                + "&redirect_uri=" + formEncode(REDIRECT_URI)
                + "&code_challenge=" + formEncode(challenge)
                + "&code_challenge_method=S256"
                + "&scope=" + formEncode("openid offline_access");
    }

    // ---------- Keycloak login-page scraping ----------
    /** Pull a query param out of the login form action / page. */
    public static String pageParam(String html, String name) {
        if (html == null) return "";
        Matcher m = Pattern.compile(
                Pattern.quote(name) + "=([^&\"'\\s<>]+)")
                .matcher(html);
        return m.find() ? m.group(1) : "";
    }
    public static String loginActionUrl(String html) {
        String session = pageParam(html, "session_code");
        String execution = pageParam(html, "execution");
        String tab = pageParam(html, "tab_id");
        if (session.isEmpty() || execution.isEmpty()) return "";
        return AUTH_BASE + "/login-actions/authenticate"
                + "?session_code=" + session
                + "&execution=" + execution
                + "&client_id=" + CLIENT_ID
                + (tab.isEmpty() ? "" : "&tab_id=" + tab);
    }
    /** Authorization code out of the hubspace-app:// redirect. */
    public static String codeFromLocation(String location) {
        if (location == null) return "";
        Matcher m = Pattern.compile("[?&]code=([^&\\s]+)")
                .matcher(location);
        return m.find() ? m.group(1) : "";
    }
    public static boolean looksLikeOtpPage(String html) {
        if (html == null) return false;
        String h = html.toLowerCase(java.util.Locale.US);
        return h.contains("otp") || h.contains("one-time")
                || h.contains("authenticator")
                || h.contains("verification code");
    }

    // ---------- token / account JSON (string-level) ----------
    public static String jsonString(String json, String key) {
        if (json == null) return "";
        Matcher m = Pattern.compile("\"" + Pattern.quote(key)
                + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : "";
    }
    public static long jsonLong(String json, String key, long dflt) {
        if (json == null) return dflt;
        Matcher m = Pattern.compile("\"" + Pattern.quote(key)
                + "\"\\s*:\\s*(\\d+)").matcher(json);
        if (!m.find()) return dflt;
        try { return Long.parseLong(m.group(1)); }
        catch (Exception e) { return dflt; }
    }
    /** Access token: api2 accepts the id_token (what the app and
     *  community clients send); fall back to access_token. */
    public static String bearerToken(String tokenJson) {
        String id = jsonString(tokenJson, "id_token");
        return !id.isEmpty() ? id
                : jsonString(tokenJson, "access_token");
    }
    public static String accountId(String meJson) {
        return jsonString(meJson, "accountId");
    }

    // ---------- device state payloads ----------
    static String jsonEscape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
    static String valueEntry(String functionClass, String instance,
                             String rawValueJson, long nowMs) {
        return "{\"functionClass\":\"" + jsonEscape(functionClass)
                + "\",\"functionInstance\":"
                + (instance == null || instance.isEmpty()
                        ? "null"
                        : "\"" + jsonEscape(instance) + "\"")
                + ",\"lastUpdateTime\":" + nowMs
                + ",\"value\":" + rawValueJson + "}";
    }
    public static String statePayload(String childId, long nowMs,
                                      String... entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"metadeviceId\":\"").append(jsonEscape(childId))
          .append("\",\"values\":[");
        for (int i = 0; i < entries.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(entries[i]);
        }
        return sb.append("]}").toString();
    }
    /** One Couch Commander light action -> Hubspace state payload.
     *  instances: functionInstance per class as reported by the
     *  device profile ("" = none). Colour/white also flip
     *  color-mode when the bulb reports one. */
    public static String actionPayload(String childId, String action,
            int v1, int v2, int v3, long nowMs,
            String powerInst, String brightnessInst,
            String colorInst, String kelvinInst, String modeInst) {
        switch (action) {
            case "power":
                return statePayload(childId, nowMs, valueEntry(
                        "power", powerInst,
                        v1 == 1 ? "\"on\"" : "\"off\"", nowMs));
            case "brightness": {
                int pct = Math.max(1, Math.min(100, v1));
                return statePayload(childId, nowMs,
                        valueEntry("power", powerInst, "\"on\"", nowMs),
                        valueEntry("brightness", brightnessInst,
                                Integer.toString(pct), nowMs));
            }
            case "color": {
                String rgb = "{\"color-rgb\":{\"r\":"
                        + clamp255(v1) + ",\"g\":" + clamp255(v2)
                        + ",\"b\":" + clamp255(v3) + "}}";
                if (modeInst != null)
                    return statePayload(childId, nowMs,
                            valueEntry("power", powerInst, "\"on\"",
                                    nowMs),
                            valueEntry("color-mode", modeInst,
                                    "\"color\"", nowMs),
                            valueEntry("color-rgb", colorInst, rgb,
                                    nowMs));
                return statePayload(childId, nowMs,
                        valueEntry("power", powerInst, "\"on\"", nowMs),
                        valueEntry("color-rgb", colorInst, rgb, nowMs));
            }
            case "kelvin": {
                int k = Math.max(1000, Math.min(10000, v1));
                if (modeInst != null)
                    return statePayload(childId, nowMs,
                            valueEntry("power", powerInst, "\"on\"",
                                    nowMs),
                            valueEntry("color-mode", modeInst,
                                    "\"white\"", nowMs),
                            valueEntry("color-temperature", kelvinInst,
                                    Integer.toString(k), nowMs));
                return statePayload(childId, nowMs,
                        valueEntry("power", powerInst, "\"on\"", nowMs),
                        valueEntry("color-temperature", kelvinInst,
                                Integer.toString(k), nowMs));
            }
            default:
                return statePayload(childId, nowMs);
        }
    }
    static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }
    public static String metadevicesUrl(String accountId) {
        return SEMANTICS_BASE + "/accounts/" + accountId
                + "/metadevices?expansions=state";
    }
    public static String stateUrl(String accountId, String childId) {
        return SEMANTICS_BASE + "/accounts/" + accountId
                + "/metadevices/" + childId + "/state";
    }
    public static String meUrl() {
        return API_BASE + "/users/me";
    }
    /** Friendly sign-in failure from a Keycloak error body. */
    public static String authError(String body, int code) {
        String desc = jsonString(body, "error_description");
        if (!desc.isEmpty()) return desc;
        String err = jsonString(body, "error");
        if (!err.isEmpty()) return err;
        return "Hubspace sign-in failed (HTTP " + code + ")";
    }
}
