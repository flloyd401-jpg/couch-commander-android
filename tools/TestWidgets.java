import com.tookus.irremote.WidgetProtocol;
import java.util.*;
public class TestWidgets {
    static int fails=0;
    static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok) fails++; }
    public static void main(String[] a){
        // kinds/themes validation
        check("validKind", WidgetProtocol.validKind("room").equals("room")
            && WidgetProtocol.validKind("favorites").equals("favorites")
            && WidgetProtocol.validKind("bogus").equals("device")
            && WidgetProtocol.validKind(null).equals("device"));
        check("validTheme", WidgetProtocol.validTheme("oled").equals("oled")
            && WidgetProtocol.validTheme("neon").equals("app")
            && WidgetProtocol.validTheme(null).equals("app"));

        // actions
        check("isAction", WidgetProtocol.isAction("volup") && WidgetProtocol.isAction("bright50")
            && !WidgetProtocol.isAction("power") && !WidgetProtocol.isAction(null));
        check("labels/glyphs aligned",
            WidgetProtocol.ACTIONS.length == WidgetProtocol.ACTION_LABELS.length
            && WidgetProtocol.ACTIONS.length == WidgetProtocol.ACTION_GLYPHS.length
            && WidgetProtocol.actionLabel("playpause").equals("Play/Pause"));
        check("cleanActions dedupe+cap+drop bad",
            WidgetProtocol.cleanActions(Arrays.asList("volup","volup","junk","mute","home","back","ok"))
                .equals(Arrays.asList("volup","mute","home","back")));
        check("cleanActions null", WidgetProtocol.cleanActions(null).isEmpty());
        check("default light actions",
            WidgetProtocol.defaultActions(true,false).contains("bright50"));
        check("default tv actions",
            WidgetProtocol.defaultActions(false,true).contains("volup")
            && !WidgetProtocol.defaultActions(false,false).contains("bright50"));

        // members cap/prune
        List<String> many = new ArrayList<>();
        for (int i=0;i<12;i++) many.add("dev:"+i);
        check("cleanMembers cap 8", WidgetProtocol.cleanMembers(many).size()==8);
        check("pruneMembers", WidgetProtocol.pruneMembers(
            Arrays.asList("dev:1","light:2","dev:3"),
            new HashSet<>(Arrays.asList("dev:1","dev:3")))
            .equals(Arrays.asList("dev:1","dev:3")));

        // tiers (responsive sizes)
        check("tier compact 2x1", WidgetProtocol.tier(170,60)==WidgetProtocol.TIER_COMPACT);
        check("tier standard 2x2", WidgetProtocol.tier(170,150)==WidgetProtocol.TIER_STANDARD);
        check("tier standard 4x2 short", WidgetProtocol.tier(320,130)==WidgetProtocol.TIER_STANDARD);
        check("tier large tall", WidgetProtocol.tier(170,260)==WidgetProtocol.TIER_LARGE);
        check("tier large wide+tall", WidgetProtocol.tier(320,180)==WidgetProtocol.TIER_LARGE);

        // tier robustness (MagicOS large-widget bug, v5.9 screenshot:
        // 4x3 widget showed name only). MIN_HEIGHT is landscape height,
        // MAX_HEIGHT portrait; unknown/zero must default STANDARD.
        check("tier unknown zero -> standard",
            WidgetProtocol.tier(0,0)==WidgetProtocol.TIER_STANDARD
            && WidgetProtocol.tier(320,0)==WidgetProtocol.TIER_STANDARD
            && WidgetProtocol.tierFromOptions(0,0,0,0)==WidgetProtocol.TIER_STANDARD);
        check("tierFromOptions tall portrait, small landscape height",
            WidgetProtocol.tierFromOptions(320,520,80,240)==WidgetProtocol.TIER_LARGE);
        check("tierFromOptions 4x2 portrait",
            WidgetProtocol.tierFromOptions(320,520,60,130)==WidgetProtocol.TIER_STANDARD);
        check("tierFromOptions truly small 2x1 -> compact",
            WidgetProtocol.tierFromOptions(170,320,40,60)==WidgetProtocol.TIER_COMPACT);
        check("tier default 4x2 -> standard (complete, not compact)",
            WidgetProtocol.tier(250,110)==WidgetProtocol.TIER_STANDARD
            && WidgetProtocol.tierFromOptions(320,520,110,130)==WidgetProtocol.TIER_STANDARD);
        check("tier lower large threshold",
            WidgetProtocol.tier(320,150)==WidgetProtocol.TIER_LARGE
            && WidgetProtocol.tier(170,100)==WidgetProtocol.TIER_STANDARD);

        // wide-but-short ~4x1 (Justin's v6.2 video): inline row with
        // power + Vol-/Vol+, NOT name-only. Compact only when BOTH
        // narrow and short (true 2x1).
        check("tier wide-short 4x1 -> inline",
            WidgetProtocol.tier(320,60)==WidgetProtocol.TIER_INLINE
            && WidgetProtocol.tier(250,40)==WidgetProtocol.TIER_INLINE
            && WidgetProtocol.tier(520,89)==WidgetProtocol.TIER_INLINE);
        check("tier narrow-short stays compact",
            WidgetProtocol.tier(170,60)==WidgetProtocol.TIER_COMPACT
            && WidgetProtocol.tier(249,60)==WidgetProtocol.TIER_COMPACT
            && WidgetProtocol.tier(320,39)==WidgetProtocol.TIER_COMPACT);
        check("tier wide at 90dp -> standard, not inline",
            WidgetProtocol.tier(320,90)==WidgetProtocol.TIER_STANDARD);
        check("tierFromOptions portrait 4x1 -> inline",
            WidgetProtocol.tierFromOptions(320,520,40,70)==WidgetProtocol.TIER_INLINE
            && WidgetProtocol.tierFromOptions(320,520,40,70,false)==WidgetProtocol.TIER_INLINE);
        check("tierFromOptions portrait 2x1 -> compact, landscape -> inline",
            WidgetProtocol.tierFromOptions(170,320,40,60)==WidgetProtocol.TIER_COMPACT
            && WidgetProtocol.tierFromOptions(170,320,40,60,true)==WidgetProtocol.TIER_INLINE);
        check("tierFromOptions landscape tall widget -> inline row",
            WidgetProtocol.tierFromOptions(320,520,80,240,true)==WidgetProtocol.TIER_INLINE);
        check("tierFromOptions zero fallbacks",
            WidgetProtocol.tierFromOptions(0,320,0,60)==WidgetProtocol.TIER_INLINE
            && WidgetProtocol.tierFromOptions(320,0,60,0)==WidgetProtocol.TIER_INLINE);

        // optimistic flip
        check("optimisticFlip", WidgetProtocol.optimisticFlip(true)==false
            && WidgetProtocol.optimisticFlip(false)==true);

        // config round-trip, incl. label with separators/unicode
        WidgetProtocol.Config c = new WidgetProtocol.Config();
        c.kind="device"; c.member="dev:abc-123";
        c.actions=Arrays.asList("voldown","volup","mute");
        c.label="Couch; TV = main, 100%"; c.theme="oled";
        WidgetProtocol.Config d = WidgetProtocol.decode(WidgetProtocol.encode(c),"device");
        check("roundtrip device", d.kind.equals("device") && d.member.equals("dev:abc-123")
            && d.actions.equals(c.actions) && d.label.equals(c.label)
            && d.theme.equals("oled") && d.configured());

        WidgetProtocol.Config r = new WidgetProtocol.Config();
        r.kind="room"; r.room="room-9"; r.label=""; r.theme="app";
        WidgetProtocol.Config rd = WidgetProtocol.decode(WidgetProtocol.encode(r),"room");
        check("roundtrip room", rd.kind.equals("room") && rd.room.equals("room-9") && rd.configured());

        WidgetProtocol.Config f = new WidgetProtocol.Config();
        f.kind="favorites"; f.members=Arrays.asList("dev:1","light:2"); f.label="Faves";
        WidgetProtocol.Config fd = WidgetProtocol.decode(WidgetProtocol.encode(f),"favorites");
        check("roundtrip favorites", fd.members.equals(f.members) && fd.configured());

        // unconfigured / garbage handling
        check("empty not configured",
            !WidgetProtocol.decode("","device").configured()
            && !WidgetProtocol.decode(null,"room").configured()
            && !WidgetProtocol.decode("kind=favorites;members=","favorites").configured());
        check("garbage member dropped",
            WidgetProtocol.decode("kind=device;member=junk","device").member.isEmpty());
        check("garbage string safe",
            WidgetProtocol.decode(";;;===;;kind","device") != null);
        check("fallback kind kept",
            WidgetProtocol.decode("","favorites").kind.equals("favorites"));
        check("label trimmed",
            WidgetProtocol.decode(WidgetProtocol.encode(labelCfg("  Hi  ")),"device")
                .label.equals("Hi"));

        // config intent construction (tap-to-set-up must reach picker)
        check("kindFromProviderClass",
            WidgetProtocol.kindFromProviderClass("com.tookus.irremote.RoomWidgetProvider").equals("room")
            && WidgetProtocol.kindFromProviderClass("com.tookus.irremote.FavoritesWidgetProvider").equals("favorites")
            && WidgetProtocol.kindFromProviderClass("com.tookus.irremote.DeviceWidgetProvider").equals("device")
            && WidgetProtocol.kindFromProviderClass(null).equals("device"));
        check("resolveKind extra wins",
            WidgetProtocol.resolveKind("room","com.tookus.irremote.DeviceWidgetProvider").equals("room"));
        check("resolveKind falls back to provider",
            WidgetProtocol.resolveKind(null,"com.tookus.irremote.FavoritesWidgetProvider").equals("favorites")
            && WidgetProtocol.resolveKind("bogus","com.tookus.irremote.RoomWidgetProvider").equals("room")
            && WidgetProtocol.resolveKind(null,null).equals("device"));
        check("configRequestCode unique per widget",
            WidgetProtocol.configRequestCode(5) != WidgetProtocol.configRequestCode(6)
            && WidgetProtocol.configRequestCode(5) == WidgetProtocol.configRequestCode(5));
        check("configDataUri unique per widget+kind",
            !WidgetProtocol.configDataUri(5,"device").equals(WidgetProtocol.configDataUri(6,"device"))
            && !WidgetProtocol.configDataUri(5,"device").equals(WidgetProtocol.configDataUri(5,"room"))
            && WidgetProtocol.configDataUri(5,"bogus").equals("ccwidget://config/5/device"));

        check("ensurePowerVolume guarantees vol-/vol+",
            WidgetProtocol.ensurePowerVolume(Arrays.asList("mute"),false)
                .equals(Arrays.asList("voldown","volup","mute"))
            && WidgetProtocol.ensurePowerVolume(
                    Arrays.asList("home","back","ok","input"),false)
                .equals(Arrays.asList("voldown","volup","home","back"))
            && WidgetProtocol.ensurePowerVolume(null,false)
                .equals(Arrays.asList("voldown","volup")));
        check("ensurePowerVolume leaves lights alone",
            WidgetProtocol.ensurePowerVolume(Arrays.asList("bright50"),true)
                .equals(Arrays.asList("bright50")));

        System.out.println(fails==0 ? "ALL PASS" : fails+" FAILURES");
        if (fails>0) System.exit(1);
    }
    static WidgetProtocol.Config labelCfg(String label){
        WidgetProtocol.Config c=new WidgetProtocol.Config();
        c.member="dev:1"; c.label=label; return c;
    }
}
