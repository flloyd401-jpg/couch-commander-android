import com.tookus.irremote.LinkProtocol;
import java.util.*;
public class TestLink {
    static int fails=0;
    static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok) fails++; }
    public static void main(String[] a){
        // tokens: identity words survive, brands/types don't
        check("tokens livingroom split",
            LinkProtocol.tokens("Livingroom TV").contains("living")
            && LinkProtocol.tokens("Livingroom TV").contains("room")
            && !LinkProtocol.tokens("Livingroom TV").contains("tv"));
        check("tokens lucas", LinkProtocol.tokens("Lucas's TV").contains("lucas"));
        check("tokens null", LinkProtocol.tokens(null).isEmpty());

        // brand -> platform
        check("tcl roku", LinkProtocol.brandPlatforms("TCL","").contains("roku"));
        check("insignia fire", LinkProtocol.brandPlatforms("Insignia","").get(0).equals("firetv"));
        check("skyworth android", LinkProtocol.brandPlatforms("SkyWorth","").contains("androidtv"));
        check("samsung", LinkProtocol.brandPlatforms("Samsung","").equals(Arrays.asList("samsung")));
        check("polaroid", LinkProtocol.brandPlatforms("Polaroid","").contains("roku"));
        check("unknown brand empty", LinkProtocol.brandPlatforms("Dreo","").isEmpty());

        List<String> living = Arrays.asList("Living Room");
        List<String> none = new ArrayList<>();
        // Livingroom TCL (IR) vs Roku TV in Living Room: confident
        List<String> why = new ArrayList<>();
        int s1 = LinkProtocol.score("Livingroom TV","TCL","","TV",living,
            "Roku TV","Roku","roku",false,living,why);
        check("livingroom tcl<->roku confident "+s1, LinkProtocol.confident(s1));
        check("reasons present", !why.isEmpty());
        // Lucas's Insignia vs Fire TV named Lucas's TV: confident
        int s2 = LinkProtocol.score("Lucas's TV","Insignia","","TV",none,
            "Lucas's TV","Fire TV","firetv",false,none,null);
        check("lucas insignia<->fire confident "+s2, LinkProtocol.confident(s2));
        // SkyWorth IR vs Android TV same room
        int s3 = LinkProtocol.score("SkyWorth tv","SkyWorth","","TV",living,
            "Android TV","Android TV","androidtv",false,living,null);
        check("skyworth same-room strong "+s3, s3 >= 70);
        // Bedroom fan vs living room Roku: weak
        int s4 = LinkProtocol.score("Bedroom Fans","Dreo","","Fan",Arrays.asList("Bedroom"),
            "Roku TV","Roku","roku",false,living,null);
        check("fan vs roku weak "+s4, !LinkProtocol.confident(s4));
        // TV vs light penalized below TV vs TV
        int s5 = LinkProtocol.score("Livingroom TV","TCL","","TV",living,
            "Living Room Lights","Govee","",true,living,null);
        check("tv-light below tv-tv", s5 < s1);
        // Samsung IR vs Samsung smart same name
        int s6 = LinkProtocol.score("Samsung TV","Samsung","","TV",none,
            "Samsung TV","Samsung","samsung",false,none,null);
        check("samsung pair confident "+s6, LinkProtocol.confident(s6));
        System.out.println(fails==0?"ALL PASS":fails+" FAILURES");
        if(fails>0) System.exit(1);
    }
}
