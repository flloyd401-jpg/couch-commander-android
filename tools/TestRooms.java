import com.tookus.irremote.RoomsProtocol;
import java.util.*;
public class TestRooms {
    static int fails=0;
    static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok) fails++; }
    public static void main(String[] a){
        // icons: generic only, valid set + fallback
        check("icons valid", RoomsProtocol.isIcon("sofa") && RoomsProtocol.isIcon("game")
                && !RoomsProtocol.isIcon("lucas") && !RoomsProtocol.isIcon(null));
        check("validIcon fallback", RoomsProtocol.validIcon("bogus").equals("home")
                && RoomsProtocol.validIcon("bed").equals("bed"));
        check("suggest living", RoomsProtocol.suggestIcon("Living Room").equals("sofa"));
        check("suggest kitchen", RoomsProtocol.suggestIcon("Kitchen").equals("kitchen"));
        check("suggest bedroom", RoomsProtocol.suggestIcon("Bedroom").equals("bed"));
        check("suggest game", RoomsProtocol.suggestIcon("Game Room").equals("game"));
        check("suggest custom name home", RoomsProtocol.suggestIcon("The Cave").equals("home"));
        check("suggest null", RoomsProtocol.suggestIcon(null).equals("home"));
        check("no personal presets", !Arrays.toString(RoomsProtocol.SUGGESTED_NAMES)
                .toLowerCase().contains("lucas"));

        // member keys
        check("memberKey", RoomsProtocol.memberKey("dev","abc").equals("dev:abc")
                && RoomsProtocol.memberKey("light","x").equals("light:x"));
        check("isMemberKey", RoomsProtocol.isMemberKey("dev:1")
                && RoomsProtocol.isMemberKey("light:1")
                && !RoomsProtocol.isMemberKey("dev:") && !RoomsProtocol.isMemberKey("room:1")
                && !RoomsProtocol.isMemberKey(null));
        check("cleanMembers dedupe+drop bad",
                RoomsProtocol.cleanMembers(Arrays.asList("dev:1","dev:1","junk","light:2",null))
                .equals(Arrays.asList("dev:1","light:2")));
        check("cleanMembers null", RoomsProtocol.cleanMembers(null).isEmpty());
        check("prune deleted",
                RoomsProtocol.pruneMembers(Arrays.asList("dev:1","dev:gone","light:2"),
                        new HashSet<>(Arrays.asList("dev:1","light:2")))
                .equals(Arrays.asList("dev:1","light:2")));
        // multi-room: same member toggled into two rooms independently
        List<String> r1=RoomsProtocol.toggleMember(new ArrayList<>(),"dev:tv");
        List<String> r2=RoomsProtocol.toggleMember(new ArrayList<>(),"dev:tv");
        check("multi-room membership", r1.contains("dev:tv") && r2.contains("dev:tv"));
        check("toggle out", RoomsProtocol.toggleMember(r1,"dev:tv").isEmpty());
        check("toggle bad key noop",
                RoomsProtocol.toggleMember(r1,"junk").equals(r1));

        // visible indices preserve global order
        List<String> keys=Arrays.asList("dev:a","dev:b","dev:c","dev:d");
        check("visible order", RoomsProtocol.visibleIndices(keys,
                Arrays.asList("dev:d","dev:b")).equals(Arrays.asList(1,3)));
        check("visible empty room", RoomsProtocol.visibleIndices(keys,
                new ArrayList<>()).isEmpty());
        check("visible null safe", RoomsProtocol.visibleIndices(null,keys).isEmpty());

        // filtered reorder: visible slots permute, hidden keep positions
        List<String> g=new ArrayList<>(Arrays.asList("a","b","c","d","e"));
        // room shows b,d (indices 1,3); drag d above b
        check("reorder visible swap hidden fixed",
                RoomsProtocol.reorderVisibleSlots(g,Arrays.asList(1,3),1,0)
                .equals(Arrays.asList("a","d","c","b","e")));
        List<String> g2=new ArrayList<>(Arrays.asList("a","b","c","d","e","f"));
        // room shows a,c,e; drag a to bottom of room
        check("reorder visible to end",
                RoomsProtocol.reorderVisibleSlots(g2,Arrays.asList(0,2,4),0,2)
                .equals(Arrays.asList("c","b","e","d","a","f")));
        check("reorder visible noop",
                RoomsProtocol.reorderVisibleSlots(g2,Arrays.asList(0,2,4),1,1).equals(g2));
        check("reorder bad from", RoomsProtocol.reorderVisibleSlots(g2,Arrays.asList(0,2),5,0)==null);
        check("reorder bad index", RoomsProtocol.reorderVisibleSlots(g2,Arrays.asList(0,99),0,1)==null);
        check("reorder null", RoomsProtocol.reorderVisibleSlots(null,Arrays.asList(0),0,0)==null);
        check("reorder does not mutate input", g2.equals(Arrays.asList("a","b","c","d","e","f")));

        // names
        check("cleanName", RoomsProtocol.cleanName("  Game   Room ").equals("Game Room")
                && RoomsProtocol.cleanName(null).equals(""));
        check("nameTaken", RoomsProtocol.nameTaken("kitchen",
                Arrays.asList("Kitchen","Bedroom"),null));
        check("nameTaken except self", !RoomsProtocol.nameTaken("Kitchen",
                Arrays.asList("Kitchen"),"Kitchen"));
        check("nameTaken free custom", !RoomsProtocol.nameTaken("The Cave",
                Arrays.asList("Kitchen"),null));
        System.out.println(fails==0?"ALL PASS":fails+" FAILURES");
        if(fails>0) System.exit(1);
    }
}
