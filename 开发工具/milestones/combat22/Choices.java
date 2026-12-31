package cn.aivideo.machinearena;

import java.util.Locale;

/** Pair with DecisionAudit on (tick, side). The live game has no writer. */
public final class Choices {
    private static void report(int tick, Duel.Fighter self, Duel.Fighter enemy, int beforeHp, double gap) {
        Pilot pilot = self.motion.pilot;
        Observation rival = pilot.rival;
        LaserPlan laser = pilot.laser;
        HammerPlan hammer = pilot.hammer;
        boolean evaluated = laser != null && enemy.kind == Machine.HAMMER && rival.casting != Duel.SPECIAL
            && (pilot.order == Pilot.Order.SPECIAL || pilot.order == Pilot.Order.INTERRUPT_RISK
            || pilot.order == Pilot.Order.REPOSITION);
        System.out.printf(Locale.ROOT,
            "%d,%d,%s,%.5f,%d,%d,%d,%d,%d,%d,%s,%d,%d,%d,%d,%d,%d,%d,%.5f,%.5f,%s,%.3f,%.5f,%.5f,%d,%.5f,%s,%b,%d,%s,%d,%d,%d,%d,%d,%.4f,%.4f,%.4f,%b,%d%n",
            tick, self.direction, self.kind.key, gap, rival.casting, rival.castAge, rival.windup,
            rival.energy, rival.recovery, rival.guard, pilot.order, self.casting, self.recoveryLeft(),
            self.energy(), self.motion.dodge, self.motion.guard, beforeHp - self.hp, self.interrupted,
            self.motion.x, self.motion.z, laser == null ? "" : laser.mode, laser == null ? 0 : laser.contact,
            laser == null ? 0 : laser.dx, laser == null ? 0 : laser.dz, laser == null ? -1 : laser.changed,
            laser == null ? 0 : laser.score, evaluated ? Integer.toString(laser.margin) : "", laser != null && laser.shifting,
            self.kit.lastFired, hammer == null ? "" : hammer.mode, hammer == null ? -1 : hammer.noticed,
            hammer == null ? -1 : hammer.eta, hammer == null ? 0 : hammer.advantage,
            hammer == null ? -1 : hammer.cutAt, hammer == null ? 0 : hammer.lead,
            hammer == null ? 0 : hammer.targetX, hammer == null ? 0 : hammer.targetZ, hammer == null ? 0 : hammer.gain,
            hammer != null && hammer.reserve, hammer == null ? 0 : hammer.rest);
    }

    public static void main(String[] args) {
        Duel d = DecisionAudit.prefix(Machine.byName(args[0]), Machine.byName(args[1]), Integer.parseInt(args[2]), -1);
        if (args.length == 4 && args[3].equals("routes")) {
            Duel.Fighter laser = d.left.kind == Machine.LASER ? d.left : d.right;
            System.out.println("tick,side,x,z,range,exit,fire,center,flow,score");
            laser.motion.pilot.laser.review = (x, z, range, exit, fire, center, flow, score) ->
                System.out.printf(Locale.ROOT, "%d,%d,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f%n",
                    d.tick, laser.direction, x, z, range, exit, fire, center, flow, score);
            while (d.endedAt < 0) DecisionAudit.next(d);
            return;
        }
        System.out.println("tick,side,machine,gap,seenCast,age,windup,seenEU,seenRecovery,seenGuard,order,cast,"
            + "recovery,eu,dodge,guard,loss,interrupted,x,z,mode,contact,dx,dz,rerouted,score,margin,shift,fired,"
            + "hammer,noticed,eta,advantage,cutAt,lead,targetX,targetZ,gain,reserve,rest");
        while (d.endedAt < 0) {
            int left = d.left.hp, right = d.right.hp;
            double gap = DecisionAudit.gap(d);
            DecisionAudit.next(d);
            report(d.tick, d.left, d.right, left, gap);
            report(d.tick, d.right, d.left, right, gap);
        }
    }
}
