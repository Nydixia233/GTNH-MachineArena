package cn.aivideo.machinearena;

/** Explicit trial selection for capture plans. Compiled only for a B/D build. */
public final class TrialAudit {
    public static void main(String[] args) {
        Machine a = Machine.byName(args[0]);
        Machine b = Machine.byName(args[1]);
        int seed = Integer.parseInt(args[2]);
        Duel duel = new Duel(a, b, seed, Rules.REWORK, TrialCourse.Mode.valueOf(args[3]));
        switch (args[4]) {
            case "frames":
                DecisionAudit.frames(duel, a, b, seed, false, Rules.REWORK, true);
                break;
            case "trace":
                while (duel.tick < -1) duel.step();
                DecisionAudit.trace(duel);
                break;
            case "contact":
                ContactEvents.trace(duel);
                break;
            default:
                throw new IllegalArgumentException(args[4]);
        }
    }
}
