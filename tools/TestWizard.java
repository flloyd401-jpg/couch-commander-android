import com.tookus.irremote.WizardLogic;
import com.tookus.irremote.WizardLogic.Action;
import com.tookus.irremote.WizardLogic.State;

/** Wizard transition tests: no auto-send, NO -> next candidate same function. */
public class TestWizard {
    static int fails = 0;
    static void check(String name, boolean ok, State s) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + " -> " + s);
        if (!ok) fails++;
    }
    public static void main(String[] args) {
        // Fan: steps Power, Speed, Oscillate, Timer. 3 candidates, all have all fns.
        boolean[][] fan = {{true,true,true,true},{true,true,true,true},{true,true,true,true}};
        WizardLogic w = new WizardLogic(fan);
        State s = w.start(0);
        check("start waits for Send (no auto-send)", s.action == Action.SHOW_SEND && !s.sent && s.step == 0, s);
        s = w.onSend(s);
        check("after Send, YES/NO shown", s.action == Action.SHOW_YES_NO && s.sent, s);
        s = w.onYes(s); // Power worked -> Speed, wait for Send
        check("YES advances to Speed, waits", s.step == 1 && s.candidate == 0 && s.action == Action.SHOW_SEND && !s.sent, s);
        s = w.onSend(s);
        s = w.onNo(s); // Speed failed (Justin's bug) -> next candidate, same Speed, wait
        check("NO on Speed -> candidate 2, same Speed, no auto-send",
                s.candidate == 1 && s.step == 1 && s.action == Action.SHOW_SEND && !s.sent, s);
        s = w.onSend(s); s = w.onNo(s);
        check("NO again -> candidate 3 Speed", s.candidate == 2 && s.step == 1 && !s.sent, s);
        s = w.onSend(s); s = w.onNo(s);
        check("NO with none left -> END", s.action == Action.END_NO_MORE, s);

        // YES all the way -> confirm save
        s = w.start(0);
        for (int i = 0; i < 4; i++) { s = w.onSend(s); s = w.onYes(s); }
        check("YES x4 -> CONFIRM_SAVE", s.action == Action.CONFIRM_SAVE, s);

        // Candidate missing a function: NO skips to next candidate that has it
        boolean[][] tv = {{true,true,true,true,true},{true,false,true,true,true},{true,true,true,true,true}};
        WizardLogic t = new WizardLogic(tv);
        s = t.start(0); s = t.onSend(s); s = t.onYes(s); // Vol+
        s = t.onSend(s); s = t.onNo(s);
        check("NO Vol+ skips candidate lacking Vol+", s.candidate == 2 && s.step == 1 && !s.sent, s);

        // Start candidate missing Power-ish first step skips to first present
        boolean[][] sparse = {{false,true,false}};
        WizardLogic sp = new WizardLogic(sparse);
        s = sp.start(0);
        check("start skips missing steps", s.step == 1 && s.action == Action.SHOW_SEND, s);

        // Manual next candidate restarts at first function, waits for Send
        s = w.start(0); s = w.onSend(s); s = w.onYes(s); s = w.onNextCandidate(s);
        check("Next code set -> cand2 step0 wait", s.candidate == 1 && s.step == 0 && !s.sent, s);

        System.out.println(fails == 0 ? "ALL WIZARD TESTS PASS" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
