import com.tookus.irremote.BackupProtocol;
import java.util.*;
public class TestPolish {
    static int fails=0;
    static void check(String n, boolean ok){ System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok) fails++; }
    public static void main(String[] a){
        check("isBackup true", BackupProtocol.isBackup("{\"couchCommanderBackup\":1,\"saved\":[]}"));
        check("isBackup false", !BackupProtocol.isBackup("{\"saved\":[]}"));
        check("isBackup null", !BackupProtocol.isBackup(null));
        String j="{\"saved\":[{\"name\":\"TV\",\"token\":\"secret123\",\"brand\":\"Samsung\"}],\"lights\":[{\"name\":\"L\",\"token\":\"abc\",}],\"govee_api_key\":\"KEY\"}";
        String out=BackupProtocol.stripSecrets(j);
        check("strip token", !out.contains("secret123") && !out.contains("\"token\""));
        check("strip api key", !out.contains("KEY"));
        check("strip keeps name", out.contains("TV") && out.contains("Samsung"));
        check("strip no dangling comma", !out.contains(",}") && !out.contains(",]"));
        List<String> l=new ArrayList<>(Arrays.asList("a","b","c"));
        check("move up", BackupProtocol.move(l,1,-1)==0 && l.get(0).equals("b"));
        check("move down", BackupProtocol.move(l,0,1)==1 && l.get(1).equals("b"));
        check("move top noop", BackupProtocol.move(l,0,-1)==-1);
        check("move bottom noop", BackupProtocol.move(l,2,1)==-1);
        check("dedupe case", BackupProtocol.dedupeKey("TV","Samsung","TV")
            .equals(BackupProtocol.dedupeKey("tv","samsung","tv")));
        System.out.println(fails==0?"ALL PASS":fails+" FAILURES");
        if(fails>0) System.exit(1);
    }
}
