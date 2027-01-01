package cn.aivideo.machinearena;

/** Replay the same deterministic prefix without rendering or sleeping between steps. */
public final class ContactEvents {
    public static void main(String[] args) {
        Machine a = Machine.byName(args[0]);
        Machine b = Machine.byName(args[1]);
        Duel duel = new Duel(a, b, Integer.parseInt(args[2]), Rules.REWORK);
        trace(duel);
    }

    static void trace(Duel duel) {
        while (duel.endedAt < 0) {
            DecisionAudit.next(duel);
            Movement left = duel.left.motion;
            Movement right = duel.right.motion;
            ContactPath first = left.path;
            ContactPath second = right.path;
            if (first == null || second == null || first.touch < 0) continue;
            int k = first.touch;
            if (second.touch != k) throw new IllegalStateException("Mismatched contact at " + duel.tick);
            double distance = Math.hypot(first.x(k) - second.x(k), first.z(k) - second.z(k));
            double height = Math.abs(first.height(k) - second.height(k));
            System.out.println(duel.tick + " " + distance + " " + height);
        }
    }
}
