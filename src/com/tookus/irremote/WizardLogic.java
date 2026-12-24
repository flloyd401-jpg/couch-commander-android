package com.tookus.irremote;

/**
 * Pure test-wizard state machine (no Android deps, unit-testable).
 *
 * Rules (Justin's feedback, Dec 23 2026):
 *  - Nothing is transmitted until the user presses the Send button.
 *  - YES  -> advance to the next test function, wait for Send press.
 *  - NO   -> advance to the next candidate code set, same test function,
 *            wait for Send press (do NOT auto-send, do NOT skip the function).
 *  - No candidate left with that function -> END state with options.
 */
public final class WizardLogic {
    public enum Action { SHOW_SEND, SHOW_YES_NO, CONFIRM_SAVE, END_NO_MORE }

    public static final class State {
        public final int candidate;   // index into candidate list
        public final int step;        // index into test-function steps
        public final boolean sent;    // current function already transmitted
        public final Action action;
        State(int candidate, int step, boolean sent, Action action) {
            this.candidate = candidate; this.step = step; this.sent = sent; this.action = action;
        }
        @Override public String toString() {
            return "State{cand=" + candidate + ",step=" + step + ",sent=" + sent + "," + action + "}";
        }
    }

    /** hasFn[candidate][step] = candidate code set has that test function. */
    private final boolean[][] hasFn;
    private final int stepCount;

    public WizardLogic(boolean[][] hasFn) {
        this.hasFn = hasFn;
        this.stepCount = hasFn.length == 0 ? 0 : hasFn[0].length;
    }

    /** First step >= step that candidate has, or stepCount if none. */
    private int firstStep(int cand, int step) {
        while (step < stepCount && !hasFn[cand][step]) step++;
        return step;
    }

    /** Initial state for a candidate: show Send button, transmit nothing. */
    public State start(int candidate) {
        if (candidate < 0 || candidate >= hasFn.length)
            return new State(candidate, 0, false, Action.END_NO_MORE);
        int step = firstStep(candidate, 0);
        if (step >= stepCount) return new State(candidate, step, false, Action.CONFIRM_SAVE);
        return new State(candidate, step, false, Action.SHOW_SEND);
    }

    /** User pressed Send (or Send again): now YES/NO may be shown. */
    public State onSend(State s) {
        return new State(s.candidate, s.step, true, Action.SHOW_YES_NO);
    }

    /** YES: function responded -> next test function on same candidate, wait for Send. */
    public State onYes(State s) {
        int step = firstStep(s.candidate, s.step + 1);
        if (step >= stepCount) return new State(s.candidate, step, false, Action.CONFIRM_SAVE);
        return new State(s.candidate, step, false, Action.SHOW_SEND);
    }

    /**
     * NO: function did not respond -> next candidate code set that has this
     * same function, wait for Send press. If none, END_NO_MORE.
     */
    public State onNo(State s) {
        for (int c = s.candidate + 1; c < hasFn.length; c++) {
            if (hasFn[c][s.step]) return new State(c, s.step, false, Action.SHOW_SEND);
        }
        return new State(s.candidate, s.step, false, Action.END_NO_MORE);
    }

    /** Manual "Next code set": restart testing from first function, wait for Send. */
    public State onNextCandidate(State s) {
        if (s.candidate + 1 >= hasFn.length)
            return new State(s.candidate, s.step, false, Action.END_NO_MORE);
        return start(s.candidate + 1);
    }
}
