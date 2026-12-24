import com.tookus.irremote.BulbAccountsProtocol;
import com.tookus.irremote.BulbProtocol;

/** v7.34 universal bulb sign-in: one accounts screen for every
 *  bulb app, Hubspace as the first/test real sign-in, honest
 *  routes for the rest (key/pair/local-key/local/Google Home). */
public class TestBulbAccounts {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    public static void main(String[] args) {
        // catalog shape: every service has all five fields
        boolean shape = true;
        for (String[] row : BulbAccountsProtocol.SERVICES)
            if (row.length != 5 || row[0].isEmpty()
                    || row[1].isEmpty() || row[2].isEmpty()
                    || row[3].isEmpty() || row[4].isEmpty())
                shape = false;
        check("services shape", shape);
        check("hubspace is the signin test",
                BulbAccountsProtocol.kindOf("hubspace")
                        .equals("signin"));
        check("hubspace covers ecosmart",
                BulbAccountsProtocol.service("hubspace")[3]
                        .contains("EcoSmart"));
        check("govee apikey",
                BulbAccountsProtocol.kindOf("govee")
                        .equals("apikey"));
        check("hue pair covers zigbee",
                BulbAccountsProtocol.kindOf("hue").equals("pair")
                && BulbAccountsProtocol.service("hue")[3]
                        .contains("Tradfri"));
        check("tuya localkey covers white-labels",
                BulbAccountsProtocol.kindOf("tuya")
                        .equals("localkey")
                && BulbAccountsProtocol.service("tuya")[3]
                        .contains("Merkury")
                && BulbAccountsProtocol.service("tuya")[3]
                        .contains("Geeni"));
        check("local needs nothing",
                BulbAccountsProtocol.kindOf("local")
                        .equals("local"));
        check("cloud-only honest googlehome",
                BulbAccountsProtocol.kindOf("googlehome")
                        .equals("googlehome")
                && !BulbAccountsProtocol
                        .connectableHere("googlehome"));
        check("unknown service",
                BulbAccountsProtocol.service("nope") == null
                && BulbAccountsProtocol.kindOf(null).isEmpty()
                && !BulbAccountsProtocol.connectableHere(null));

        // every v7.33 catalog brand is covered by some service:
        // its engine must map to a universal-accounts row.
        boolean covered = true;
        for (String[] row : BulbProtocol.CATALOG) {
            String engine = row[1];
            boolean ok;
            if (engine.equals("Hubspace"))
                ok = BulbAccountsProtocol.service("hubspace") != null;
            else if (engine.equals("Tuya"))
                ok = BulbAccountsProtocol.service("tuya") != null;
            else if (engine.equals("GoogleHome"))
                ok = BulbAccountsProtocol
                        .service("googlehome") != null;
            else if (engine.equals("Govee"))
                ok = BulbAccountsProtocol.service("govee") != null;
            else if (engine.equals("Philips Hue"))
                ok = BulbAccountsProtocol.service("hue") != null;
            else if (engine.equals("Nanoleaf"))
                ok = BulbAccountsProtocol
                        .service("nanoleaf") != null;
            else if (engine.equals("Razer Chroma"))
                ok = BulbAccountsProtocol.service("razer") != null;
            else // WiZ/LIFX/Yeelight/Kasa/Shelly/WLED/MagicHome/
                 // Elgato/Tasmota: no-account local group
                ok = BulbAccountsProtocol.service("local") != null;
            if (!ok) covered = false;
        }
        check("every catalog brand covered", covered);

        // status + action wording
        check("hubspace signed in as",
                BulbAccountsProtocol.statusLabel("hubspace", true,
                        "justin@example.com")
                        .equals("Signed in as justin@example.com"));
        check("hubspace not signed in",
                BulbAccountsProtocol.statusLabel("hubspace", false,
                        "").equals("Not signed in"));
        check("hubspace action test",
                BulbAccountsProtocol.actionLabel("hubspace", true)
                        .equals("Test & refresh bulbs"));
        check("hubspace action sign in",
                BulbAccountsProtocol.actionLabel("hubspace", false)
                        .equals("Sign in"));
        check("govee key saved",
                BulbAccountsProtocol.statusLabel("govee", true, "")
                        .equals("API key saved"));
        check("hue paired detail",
                BulbAccountsProtocol.statusLabel("hue", true,
                        "192.168.1.20")
                        .equals("Paired • 192.168.1.20"));
        check("tuya key count",
                BulbAccountsProtocol.statusLabel("tuya", true, "3")
                        .equals("3 local key(s) saved"));
        check("local status",
                BulbAccountsProtocol.statusLabel("local", false, "")
                        .equals("No sign-in needed"));
        check("googlehome status",
                BulbAccountsProtocol.statusLabel("googlehome",
                        false, "").equals("Via Google Home"));

        // summary: signin+apikey+3 pair+localkey = 6 connectable,
        // local + googlehome never count
        int[] none = BulbAccountsProtocol.connectedSummary(null);
        check("summary total", none[0] == 0 && none[1] == 6);
        boolean[] flags = new boolean[
                BulbAccountsProtocol.SERVICES.length];
        flags[0] = true; // hubspace signed in (Justin's test)
        int[] one = BulbAccountsProtocol.connectedSummary(flags);
        check("summary hubspace only", one[0] == 1 && one[1] == 6);
        boolean[] all = new boolean[
                BulbAccountsProtocol.SERVICES.length];
        java.util.Arrays.fill(all, true);
        int[] full = BulbAccountsProtocol.connectedSummary(all);
        check("summary all", full[0] == 6 && full[1] == 6);

        System.out.println(fails == 0 ? "ALL PASS"
                : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
