import com.tookus.irremote.HubspaceProtocol;

/** v7.32 EcoSmart/Hubspace: auth bodies, PKCE, Keycloak page
 *  scraping, token/account extraction, state payloads. */
public class TestHubspace {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    public static void main(String[] args) {
        // form encoding
        check("formEncode email",
                HubspaceProtocol.formEncode("a+b@example.com")
                        .equals("a%2Bb%40example.com"));
        check("formEncode space",
                HubspaceProtocol.formEncode("p w").equals("p%20w"));
        String pw = HubspaceProtocol.passwordGrantBody(
                "justin@example.com", "s3cret!");
        check("password grant",
                pw.contains("grant_type=password")
                        && pw.contains("client_id=hubspace_android")
                        && pw.contains("username=justin%40example.com")
                        && pw.contains("password=s3cret%21"));
        check("refresh grant",
                HubspaceProtocol.refreshGrantBody("rt.123")
                        .contains("grant_type=refresh_token"));
        check("code grant",
                HubspaceProtocol.codeGrantBody("CODE", "VER")
                        .contains("redirect_uri="
                                + "hubspace-app%3A%2F%2Floginredirect"));
        // PKCE: known RFC 7636 test vector
        check("pkce challenge vector",
                HubspaceProtocol.codeChallenge(
                        "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
                        .equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        String verifier = HubspaceProtocol.codeVerifier();
        check("verifier charset/length",
                verifier.length() >= 43
                        && verifier.matches("[A-Za-z0-9]+"));
        check("auth url",
                HubspaceProtocol.authPageUrl("CH")
                        .contains("code_challenge=CH")
                        && HubspaceProtocol.authPageUrl("CH")
                                .contains("code_challenge_method=S256"));
        // Keycloak login page scraping
        String page = "<form action=\"https://accounts."
                + "hubspaceconnect.com/auth/realms/thd/login-actions/"
                + "authenticate?session_code=SC123&amp;execution="
                + "EX456&amp;client_id=hubspace_android&amp;tab_id="
                + "TAB789\" method=\"post\">";
        String action = HubspaceProtocol.loginActionUrl(page);
        check("login action scraped",
                action.contains("session_code=SC123")
                        && action.contains("execution=EX456")
                        && action.contains("tab_id=TAB789"));
        check("login action empty page",
                HubspaceProtocol.loginActionUrl("<html>").isEmpty());
        check("code from redirect",
                HubspaceProtocol.codeFromLocation(
                        "hubspace-app://loginredirect?"
                                + "session_state=ss&code=AUTHCODE")
                        .equals("AUTHCODE"));
        check("otp page detected",
                HubspaceProtocol.looksLikeOtpPage(
                        "<label>One-time code</label>"));
        check("otp page negative",
                !HubspaceProtocol.looksLikeOtpPage(
                        "<label>Password</label>"));
        // token / account extraction
        String tokens = "{\"access_token\":\"AT\",\"id_token\":"
                + "\"IT\",\"refresh_token\":\"RT\",\"expires_in\":3600}";
        check("bearer prefers id_token",
                HubspaceProtocol.bearerToken(tokens).equals("IT"));
        check("bearer falls back",
                HubspaceProtocol.bearerToken(
                        "{\"access_token\":\"AT\"}").equals("AT"));
        check("refresh extracted",
                HubspaceProtocol.jsonString(tokens, "refresh_token")
                        .equals("RT"));
        check("account id",
                HubspaceProtocol.accountId("{\"accountAccess\":[{"
                        + "\"account\":{\"accountId\":\"acc-1\"}}]}")
                        .equals("acc-1"));
        check("auth error description",
                HubspaceProtocol.authError("{\"error\":"
                        + "\"invalid_grant\",\"error_description\":"
                        + "\"Invalid user credentials\"}", 400)
                        .equals("Invalid user credentials"));
        // state payloads
        String on = HubspaceProtocol.actionPayload("child-1",
                "power", 1, 0, 0, 123L, "light-power", "", "", "",
                null);
        check("power on payload",
                on.contains("\"metadeviceId\":\"child-1\"")
                        && on.contains("\"functionClass\":\"power\"")
                        && on.contains("\"functionInstance\":"
                                + "\"light-power\"")
                        && on.contains("\"value\":\"on\"")
                        && on.contains("\"lastUpdateTime\":123"));
        String off = HubspaceProtocol.actionPayload("child-1",
                "power", 0, 0, 0, 123L, "", "", "", "", null);
        check("power off null instance",
                off.contains("\"functionInstance\":null")
                        && off.contains("\"value\":\"off\""));
        String bri = HubspaceProtocol.actionPayload("c",
                "brightness", 40, 0, 0, 1L, "", "", "", "", null);
        check("brightness payload",
                bri.contains("\"functionClass\":\"brightness\"")
                        && bri.contains("\"value\":40")
                        && bri.contains("\"value\":\"on\""));
        String col = HubspaceProtocol.actionPayload("c", "color",
                255, 40, 40, 1L, "", "", "", "", "");
        check("color payload with mode",
                col.contains("\"functionClass\":\"color-mode\"")
                        && col.contains("\"value\":\"color\"")
                        && col.contains("\"color-rgb\":{\"r\":255,"
                                + "\"g\":40,\"b\":40}"));
        String colNoMode = HubspaceProtocol.actionPayload("c",
                "color", 300, -5, 128, 1L, "", "", "", "", null);
        check("color clamped, no mode",
                !colNoMode.contains("color-mode")
                        && colNoMode.contains("\"r\":255,\"g\":0,"
                                + "\"b\":128"));
        String kel = HubspaceProtocol.actionPayload("c", "kelvin",
                2700, 0, 0, 1L, "", "", "", "", "");
        check("kelvin payload",
                kel.contains("\"functionClass\":"
                        + "\"color-temperature\"")
                        && kel.contains("\"value\":2700")
                        && kel.contains("\"value\":\"white\""));
        check("urls",
                HubspaceProtocol.metadevicesUrl("acc")
                        .equals("https://semantics2.afero.net/v1/"
                                + "accounts/acc/metadevices"
                                + "?expansions=state")
                        && HubspaceProtocol.stateUrl("acc", "ch")
                                .endsWith("/metadevices/ch/state")
                        && HubspaceProtocol.meUrl()
                                .equals("https://api2.afero.net/v1"
                                        + "/users/me"));
        System.out.println(fails == 0 ? "ALL PASS"
                : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
