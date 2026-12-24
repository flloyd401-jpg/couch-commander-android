import com.tookus.irremote.GoveeProtocol;
import com.tookus.irremote.ThemeProtocol;
import java.util.List;

/** Theme + Govee cloud-scene tests. */
public class TestThemes {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    public static void main(String[] args) {
        List<ThemeProtocol.Theme> b = ThemeProtocol.builtins();
        check("builtins >= 12", b.size() >= 12);
        check("christmas exists", b.stream().anyMatch(t -> t.name.equals("Christmas")));

        ThemeProtocol.Theme flow = new ThemeProtocol.Theme("F", "flow", 0xFF0000, 0x0000FF);
        int[] f0 = ThemeProtocol.frame(flow, 20, 0);
        int[] f5 = ThemeProtocol.frame(flow, 20, 25);
        check("flow frame len 20", f0.length == 20);
        check("flow animates", f0[0] != f5[0]);
        check("flow first red-ish", ((f0[0] >> 16) & 255) > 200);

        ThemeProtocol.Theme stat = new ThemeProtocol.Theme("S", "static", 0xFF0000, 0x0000FF);
        int[] s0 = ThemeProtocol.frame(stat, 3, 0);
        check("static ends", s0[0] == 0xFF0000 && s0[2] == 0x0000FF);
        check("static mid purple", ((s0[1] >> 16) & 255) > 100 && (s0[1] & 255) > 100);
        check("static no anim", ThemeProtocol.frame(stat, 3, 99)[1] == s0[1]);

        for (String anim : new String[]{"chase", "pulse", "twinkle", "alternate"}) {
            ThemeProtocol.Theme t = new ThemeProtocol.Theme("T", anim, 0xFF0000, 0x00FF00, 0x0000FF);
            int[] a = ThemeProtocol.frame(t, 20, 0), c = ThemeProtocol.frame(t, 20, 13);
            boolean diff = false;
            for (int i = 0; i < 20; i++) if (a[i] != c[i]) diff = true;
            check(anim + " animates", diff);
        }
        check("resample identity", ThemeProtocol.resample(new int[]{1, 2, 3}, 3)[2] == 3);
        check("resample up ends", ThemeProtocol.resample(new int[]{0xFF0000, 0x0000FF}, 20)[19] == 0x0000FF);

        // share codes round-trip
        ThemeProtocol.Theme mine = new ThemeProtocol.Theme("Justin's Game Room", "flow",
                0x30FF60, 0x8020FF, 0x102040);
        String code = ThemeProtocol.encode(mine);
        check("code prefix", code.startsWith("CC-THEME1:"));
        ThemeProtocol.Theme back = ThemeProtocol.decode("hey try this " + code + " ok");
        check("code roundtrip name", back != null && back.name.equals("Justin's Game Room"));
        check("code roundtrip anim/colors", back != null && back.anim.equals("flow")
                && back.palette.length == 3 && back.palette[1] == 0x8020FF);
        check("bad code null", ThemeProtocol.decode("CC-THEME1:!!!") == null
                && ThemeProtocol.decode("hello") == null && ThemeProtocol.decode(null) == null);

        // Govee cloud scenes
        String dyn = "{\"code\":200,\"payload\":{\"sku\":\"H619A\",\"device\":\"AA:BB\","
                + "\"capabilities\":[{\"type\":\"devices.capabilities.dynamic_scene\","
                + "\"instance\":\"lightScene\",\"parameters\":{\"dataType\":\"STRUCT\","
                + "\"options\":[{\"name\":\"Sunrise\",\"value\":{\"id\":123,\"paramId\":456}},"
                + "{\"name\":\"Aurora\",\"value\":{\"id\":789,\"paramId\":101}}]}}]}}";
        List<GoveeProtocol.CloudScene> scenes = GoveeProtocol.parseCloudScenes(dyn, false);
        check("dyn scenes parsed", scenes.size() == 2
                && scenes.get(0).name.equals("Sunrise")
                && scenes.get(0).instance.equals("lightScene")
                && scenes.get(0).valueJson.contains("\"paramId\":456"));
        String diy = "{\"payload\":{\"capabilities\":[{\"instance\":\"diyScene\","
                + "\"parameters\":{\"options\":[{\"name\":\"My Christmas\",\"value\":4242}]}}]}}";
        List<GoveeProtocol.CloudScene> diys = GoveeProtocol.parseCloudScenes(diy, true);
        check("diy scenes parsed", diys.size() == 1 && diys.get(0).valueJson.equals("4242")
                && diys.get(0).instance.equals("diyScene"));
        String ctrl = GoveeProtocol.cloudSceneControl("H619A", "AA:BB", scenes.get(0), "1");
        check("scene control body", ctrl.contains("dynamic_scene")
                && ctrl.contains("\"instance\":\"lightScene\"")
                && ctrl.contains("\"value\":{\"id\":123,\"paramId\":456}"));
        String ctrlDiy = GoveeProtocol.cloudSceneControl("H619A", "AA:BB", diys.get(0), "1");
        check("diy control body", ctrlDiy.contains("\"instance\":\"diyScene\"")
                && ctrlDiy.contains("\"value\":4242"));
        check("scenes request", GoveeProtocol.cloudScenesRequest("H619A", "AA:BB", "9")
                .contains("\"sku\":\"H619A\""));
        check("empty scenes", GoveeProtocol.parseCloudScenes("{}", false).isEmpty());

        // keepalive: Govee razer mode reverts ~60s after frames stop, so
        // every cadence must land well inside that window
        check("christmas animated", ThemeProtocol.isAnimated(
                b.stream().filter(t -> t.name.equals("Christmas")).findFirst().get()));
        check("static not animated", !ThemeProtocol.isAnimated(stat)
                && !ThemeProtocol.isAnimated(null));
        check("static keepalive < revert window",
                ThemeProtocol.keepAliveIntervalMs(false, false) == 10000
                && ThemeProtocol.keepAliveIntervalMs(false, false) < 60000);
        check("animated frame cadence",
                ThemeProtocol.keepAliveIntervalMs(true, false) == 140);
        check("cloud frame cadence",
                ThemeProtocol.keepAliveIntervalMs(true, true) == 1500);
        check("razer re-enable < revert window",
                ThemeProtocol.RAZER_REENABLE_MS < 60000);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
