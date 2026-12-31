package cn.aivideo.machinearena;

import java.util.Locale;

/** Pair with DecisionAudit on (tick, side). The live game has no writer. */
public final class Choices {
    private static void report(int tick, Duel.Fighter self, int beforeHp, double gap) {
        Pilot pilot = self.motion.pilot;
        Observation rival = pilot.rival;
        System.out.printf(Locale.ROOT,
            "%d,%d,%s,%.5f,%d,%d,%d,%d,%d,%d,%s,%d,%d,%d,%d,%d,%d,%d,%.5f,%.5f%n",
            tick, self.direction, self.kind.key, gap, rival.casting, rival.castAge, rival.windup,
            rival.energy, rival.recovery, rival.guard, pilot.order, self.casting, self.recoveryLeft(),
            self.energy(), self.motion.dodge, self.motion.guard, beforeHp - self.hp, self.interrupted,
            self.motion.x, self.motion.z);
    }

    public static void main(String[] args) {
        Duel d = DecisionAudit.prefix(Machine.byName(args[0]), Machine.byName(args[1]), Integer.parseInt(args[2]), -1);
        System.out.println("tick,side,machine,gap,seenCast,age,windup,seenEU,seenRecovery,seenGuard,order,cast,"
            + "recovery,eu,dodge,guard,loss,interrupted,x,z");
        while (d.endedAt < 0) {
            int left = d.left.hp, right = d.right.hp;
            double gap = DecisionAudit.gap(d);
            DecisionAudit.next(d);
            report(d.tick, d.left, left, gap);
            report(d.tick, d.right, right, gap);
        }
    }
}
