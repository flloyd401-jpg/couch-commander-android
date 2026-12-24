package com.tookus.irremote;

/**
 * Universal bulb sign-in (v7.34): ONE accounts screen for every
 * smart-bulb app, instead of sign-ins scattered per brand.
 *
 * Justin: "make a universal sign in for all of them maybe and I'll
 * try it out with HubSpace" + "I don't want it to be just EcoSmart,
 * I want it to be any of the smart bulb apps that there is."
 *
 * Honest routing, same as the v7.33 catalog -- a universal screen
 * does not make a cloud-only app sign-in-able here:
 *  - "signin": a real account sign-in this app performs itself.
 *    Hubspace (EcoSmart/Hampton Bay/Commercial Electric/Defiant)
 *    is the first/test one: email+password once to Hubspace's own
 *    sign-in, password never stored, encrypted refresh token only.
 *  - "apikey": paste-once developer key, stored encrypted (Govee).
 *  - "pair": no account at all, pair once on your Wi-Fi (Hue
 *    Bridge link button -- which also covers every Zigbee bulb
 *    paired to it -- Nanoleaf hold-power, Razer via PC Synapse).
 *  - "localkey": found locally with no sign-in; control needs the
 *    bulb's local key pasted once (Tuya/Smart Life + every
 *    white-label app built on it).
 *  - "local": no sign-in, no key -- answers on your Wi-Fi (WiZ,
 *    LIFX, Yeelight LAN, Kasa, Shelly, WLED, MagicHome, Elgato,
 *    Tasmota). Scan is the "sign-in".
 *  - "googlehome": cloud/hub-only apps with no local protocol and
 *    no public third-party sign-in (Sengled WiFi, Wyze, Cync,
 *    Tapo, SwitchBot, Meross, Sonoff stock, Dirigera, Aqara,
 *    Lutron, Hive, SmartThings, Thread, Hue Bluetooth,
 *    Broadlink). Listed here so the screen really is universal,
 *    labelled honestly: they show in the Google Home tab where
 *    they announce and are controlled in Google Home. Never a
 *    fake password box that goes nowhere.
 *
 * Pure catalog + status wording, unit tested in
 * tools/TestBulbAccounts.java. The screen itself lives in
 * MainActivity (showBulbAccounts) inside the Google Home section.
 */
public final class BulbAccountsProtocol {
    private BulbAccountsProtocol() {}

    // {id, name, kind, brands/apps covered, how it connects}
    public static final String[][] SERVICES = {
        {"hubspace", "Hubspace", "signin",
         "EcoSmart, Hampton Bay, Commercial Electric, Defiant",
         "Sign in once with your Hubspace email + password. "
         + "Afero bulbs have no local protocol, so control rides "
         + "the Hubspace cloud. Password is never stored."},
        {"govee", "Govee Home", "apikey",
         "Govee bulbs, strips and panels",
         "LAN Control needs no account at all. For cloud control "
         + "anywhere, paste your Govee developer API key once "
         + "(Govee Home > profile > Settings > Apply for API key)."},
        {"hue", "Philips Hue", "pair",
         "Hue bulbs + IKEA Tradfri, Innr, Sengled Zigbee, "
         + "Osram/Sylvania Smart+, Ledvance, Gledopto, tint, "
         + "Paulmann (any Zigbee bulb paired to the Bridge)",
         "No account: press the Bridge link button once and "
         + "pair. Every bulb on that Bridge then controls here."},
        {"nanoleaf", "Nanoleaf", "pair",
         "Nanoleaf Wi-Fi panels, shapes, lines and bulbs",
         "No account: hold the controller power button until "
         + "the LED flashes, then pair once. (Thread-only "
         + "Essentials are in the Google Home group below.)"},
        {"razer", "Razer Chroma", "pair",
         "Razer Aether lamps and Chroma gear",
         "No phone/cloud API: pairs through Razer Synapse on "
         + "your PC on the same Wi-Fi."},
        {"tuya", "Tuya / Smart Life", "localkey",
         "Smart Life, Merkury, Geeni, Feit Electric, Globe "
         + "Suite, Treatlife, Gosund, Teckin, Jinvoo, "
         + "AvatarControls, Nexxt, Brilliant, Atomi, Lumary, "
         + "Moes/Benexmart, Energizer Smart, Tzumi, Sylvania "
         + "Smart WiFi, Cree Connected WiFi",
         "Found on your Wi-Fi with no sign-in. Local control "
         + "needs each bulb's 16-character local key pasted "
         + "once (Tuya IoT Platform); no key, Google Home "
         + "still controls it."},
        {"local", "No-account local bulbs", "local",
         "WiZ, LIFX, Yeelight / Xiaomi (LAN Control on), "
         + "TP-Link Kasa, Shelly, WLED, MagicHome / MagicLight, "
         + "Elgato, Tasmota",
         "Nothing to sign in to -- these answer directly on "
         + "your Wi-Fi. Scan this Wi-Fi is the whole setup."},
        {"googlehome", "Cloud-only bulb apps", "googlehome",
         "Sengled WiFi, Wyze, Cync / GE C by GE, TP-Link Tapo, "
         + "SwitchBot, Meross, Sonoff / eWeLink (stock), IKEA "
         + "Dirigera, Aqara, Lutron Caseta, Hive, SmartThings, "
         + "Eve / Thread, Nanoleaf Essentials (Thread), Philips "
         + "Hue Bluetooth, Broadlink",
         "These apps offer no local protocol and no public "
         + "sign-in for other apps, so there is honestly "
         + "nothing to sign in to here. They appear in the "
         + "Google Home tab where they announce themselves "
         + "(Matter/HomeKit) and are controlled in Google Home."},
    };

    public static String[] service(String id) {
        if (id == null) return null;
        for (String[] row : SERVICES)
            if (row[0].equals(id)) return row;
        return null;
    }
    public static String kindOf(String id) {
        String[] row = service(id);
        return row == null ? "" : row[2];
    }
    /** Services this app can actually connect itself (everything
     *  except the honest Google-Home-only group). */
    public static boolean connectableHere(String id) {
        return !"googlehome".equals(kindOf(id))
                && service(id) != null;
    }
    /** Status pill wording for one service row. detail carries
     *  the account email / key count / bridge IP when known. */
    public static String statusLabel(String id, boolean connected,
                                     String detail) {
        String kind = kindOf(id);
        String d = detail == null ? "" : detail.trim();
        if (kind.equals("signin"))
            return connected
                    ? "Signed in" + (d.isEmpty() ? "" : " as " + d)
                    : "Not signed in";
        if (kind.equals("apikey"))
            return connected ? "API key saved" : "No API key yet";
        if (kind.equals("pair"))
            return connected
                    ? "Paired" + (d.isEmpty() ? "" : " • " + d)
                    : "Not paired yet";
        if (kind.equals("localkey"))
            return connected
                    ? d + " local key(s) saved"
                    : "No local keys yet";
        if (kind.equals("local"))
            return "No sign-in needed";
        if (kind.equals("googlehome"))
            return "Via Google Home";
        return "";
    }
    /** Primary action button wording for one service row. */
    public static String actionLabel(String id, boolean connected) {
        String kind = kindOf(id);
        if (kind.equals("signin"))
            return connected ? "Test & refresh bulbs" : "Sign in";
        if (kind.equals("apikey"))
            return connected ? "Test key" : "Paste API key";
        if (kind.equals("pair"))
            return connected ? "Pair / refresh" : "Pair";
        if (kind.equals("localkey"))
            return "Find bulbs & add keys";
        if (kind.equals("local"))
            return "Scan this Wi-Fi";
        if (kind.equals("googlehome"))
            return "Open Google Home app";
        return "";
    }
    /** How many of the connectable services are connected --
     *  the universal card's "x of y connected" summary. Flags are
     *  in SERVICES order; the googlehome group never counts. */
    public static int[] connectedSummary(boolean[] connected) {
        int done = 0, total = 0;
        for (int i = 0; i < SERVICES.length; i++) {
            if (!connectableHere(SERVICES[i][0])) continue;
            // "local" needs nothing, so it is not a connection
            // to complete either.
            if (kindOf(SERVICES[i][0]).equals("local")) continue;
            total++;
            if (connected != null && i < connected.length
                    && connected[i]) done++;
        }
        return new int[]{done, total};
    }
}
