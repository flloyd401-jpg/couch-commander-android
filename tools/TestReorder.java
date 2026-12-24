import com.tookus.irremote.ReorderProtocol;
import java.util.*;
public class TestReorder {
    static int fails=0;
    static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok) fails++; }
    public static void main(String[] a){
        // moveTo any distance
        List<String> l=new ArrayList<>(Arrays.asList("a","b","c","d","e"));
        check("moveTo down 0->3", ReorderProtocol.moveTo(l,0,3)==3 && l.equals(Arrays.asList("b","c","d","a","e")));
        check("moveTo up 4->1", ReorderProtocol.moveTo(l,4,1)==1 && l.equals(Arrays.asList("b","e","c","d","a")));
        check("moveTo same noop", ReorderProtocol.moveTo(l,2,2)==2 && l.equals(Arrays.asList("b","e","c","d","a")));
        check("moveTo to end", ReorderProtocol.moveTo(l,0,4)==4 && l.get(4).equals("b"));
        check("moveTo to start", ReorderProtocol.moveTo(l,4,0)==0 && l.get(0).equals("b"));
        check("moveTo bad from", ReorderProtocol.moveTo(l,-1,0)==-1);
        check("moveTo bad to", ReorderProtocol.moveTo(l,0,5)==-1);
        check("moveTo null", ReorderProtocol.moveTo(null,0,0)==-1);
        List<String> one=new ArrayList<>(Arrays.asList("x"));
        check("moveTo single", ReorderProtocol.moveTo(one,0,0)==0 && one.get(0).equals("x"));

        // targetIndex: centers at 50,150,250,350 (100px slots)
        float[] c={50,150,250,350};
        check("target stay", ReorderProtocol.targetIndex(c,1,150)==1);
        check("target slight down stay", ReorderProtocol.targetIndex(c,1,190)==1);
        check("target down one", ReorderProtocol.targetIndex(c,1,260)==2);
        check("target down to end", ReorderProtocol.targetIndex(c,0,999)==3);
        check("target up one", ReorderProtocol.targetIndex(c,2,140)==1);
        check("target up to start", ReorderProtocol.targetIndex(c,3,-50)==0);
        check("target exact center not passed", ReorderProtocol.targetIndex(c,0,150)==0);
        check("target just past center", ReorderProtocol.targetIndex(c,0,151)==1);
        check("target single", ReorderProtocol.targetIndex(new float[]{50},0,999)==0);
        check("target empty", ReorderProtocol.targetIndex(new float[0],0,0)==0);

        // offsetFor gap animation
        check("offset dragged itself", ReorderProtocol.offsetFor(1,1,3,100)==0);
        check("offset down-shift up", ReorderProtocol.offsetFor(2,1,3,100)==-100
                && ReorderProtocol.offsetFor(3,1,3,100)==-100);
        check("offset down unaffected", ReorderProtocol.offsetFor(0,1,3,100)==0
                && ReorderProtocol.offsetFor(4,1,3,100)==0);
        check("offset up-shift down", ReorderProtocol.offsetFor(1,3,1,100)==100
                && ReorderProtocol.offsetFor(2,3,1,100)==100);
        check("offset up unaffected", ReorderProtocol.offsetFor(0,3,1,100)==0
                && ReorderProtocol.offsetFor(4,3,1,100)==0);
        check("offset no move", ReorderProtocol.offsetFor(2,1,1,100)==0);

        // autoScrollStep: viewport 0..800, edge 80, max 20
        check("scroll middle", ReorderProtocol.autoScrollStep(400,0,800,80,20)==0);
        check("scroll near top", ReorderProtocol.autoScrollStep(40,0,800,80,20)==-10);
        check("scroll at top max", ReorderProtocol.autoScrollStep(0,0,800,80,20)==-20);
        check("scroll above top clamped", ReorderProtocol.autoScrollStep(-100,0,800,80,20)==-20);
        check("scroll near bottom", ReorderProtocol.autoScrollStep(760,0,800,80,20)==10);
        check("scroll at bottom max", ReorderProtocol.autoScrollStep(800,0,800,80,20)==20);
        check("scroll edge boundary", ReorderProtocol.autoScrollStep(80,0,800,80,20)==0
                && ReorderProtocol.autoScrollStep(720,0,800,80,20)==0);
        System.out.println(fails==0?"ALL PASS":fails+" FAILURES");
        if(fails>0) System.exit(1);
    }
}
