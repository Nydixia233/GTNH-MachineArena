package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

/** Directed setups use the real combat clock, movement and hit resolution. */
final class TacticalChecks {
    static void run() {
        simultaneousObservation(true);
        simultaneousObservation(false);
        fullOnThisTick();
        defenseBeforeCharge();
        incomingBlow();
        preemptiveWithdrawal();
        shiftAfterShot(false);
        shiftAfterShot(true);
    }

    private static Duel pair(boolean goldHammer, double gap) {
        Duel d = new Duel(goldHammer ? HAMMER : LASER, goldHammer ? LASER : HAMMER, 81, Rules.REWORK, () -> 0);
        d.tick = -1;
        double half = (gap + HAMMER.bodyRadius + LASER.bodyRadius + 0.55) * 0.5;
        d.left.motion.x = d.left.motion.prevX = -half;
        d.right.motion.x = d.right.motion.prevX = half;
        return d;
    }

    private static void full(Duel.Fighter fighter) {
        for (int i = 0; i < 1300 && fighter.energy() < 100; i++) fighter.kit.advance(i, 0);
        check(fighter.energy() == 100, "Unable to set up a charged fighter");
    }

    private static void simultaneousObservation(boolean goldHammer) {
        Duel d = pair(goldHammer, 16);
        Duel.Fighter laser = goldHammer ? d.right : d.left;
        Duel.Fighter hammer = goldHammer ? d.left : d.right;
        full(laser);
        d.step();
        Observation seen = hammer.motion.pilot.rival;
        check(laser.castStart == 0 && seen.casting == Duel.NONE && seen.energy == 100, "Read same-tick order");
        d.step();
        check(seen.windup == 36 && seen.energy == 0 && seen.castAge == 1, "Wrong observation clock");
        check(!seen.charging(2) && laser.windup == 35, "No reaction delay or double advancement");
        while (d.tick < 36) d.step();
        check(laser.released == 1 && laser.casting == Duel.NONE, "Safe long shot did not fire");
    }

    private static void fullOnThisTick() {
        Duel d = pair(true, 9);
        Duel.Fighter hammer = d.left;
        int increments = (100 - hammer.energy()) * 400;
        for (int i = HAMMER.kit.natural; i < increments; i += HAMMER.kit.natural) hammer.kit.advance(i, 9);
        check(hammer.energy() == 99, "Expected final charge increment");
        d.step();
        check(hammer.castStart == 0, "Used basic reach for a newly charged hammer");
    }

    private static void defenseBeforeCharge() {
        Duel d = pair(true, 11);
        full(d.right);
        d.right.motion.dodge = LASER.kit.dashTicks;
        for (int i = 1; i < LASER.kit.dashTicks; i++) {
            d.step();
            check(d.right.castStart < 0 && d.right.energy() == 100, "Patience forced a cast during a dash");
        }
        d.step();
        check(d.right.castStart == 9 && d.right.motion.dodge == 0, "Lost the first legal opening");
    }

    private static void incomingBlow() {
        Duel d = pair(true, 2);
        full(d.right);
        d.right.hp = 34;
        new AttackFactory(d.left, d.radius).mallet(d.right.motion, -1, HAMMER.kit.reach, false);
        d.step();
        check(d.right.castStart < 0, "Started charging into a lethal attack");
        d = pair(true, 3);
        full(d.right);
        new AttackFactory(d.left, d.radius).site(AttackShape.SLAM, d.right.motion, -4, 1, 8, 5.2, 0);
        d.right.motion.evadeIn = 0;
        d.step();
        check(d.right.castStart < 0 && d.right.energy() == 100, "Ignored an existing hammer warning");
    }

    private static LaserPlan exit(int hazardSide, boolean spent) {
        Duel d = pair(true, 14);
        Movement m = d.right.motion;
        if (hazardSide != 0) {
            m.z = hazardSide * 4;
            new AttackFactory(d.left, d.radius).site(AttackShape.SLAM, m, -2, 1, 8, 5.2, 0);
            m.z = 0;
        }
        if (spent) m.pilot.rival.rushSeen = -20;
        d.step();
        return m.pilot.laser;
    }

    private static void preemptiveWithdrawal() {
        LaserPlan free = exit(0, false);
        LaserPlan later = exit(0, true);
        check(free.contact < later.contact && free.mode == LaserPlan.Mode.WITHDRAW
            && later.mode == LaserPlan.Mode.FIRE, "Recent hammer surge did not change the warning");
        check(free.dx > 0 && Math.abs(free.dz) > 0.05, "Missed early diagonal retreat");
        LaserPlan left = exit(1, false), right = exit(-1, false);
        check(left.dz < 0 && right.dz > 0 && Math.abs(left.dz + right.dz) < 1e-6
            && Math.abs(left.dx - right.dx) < 1e-6, "Exits did not mirror");
        check(free.dz * exit(free.dz > 0 ? 1 : -1, false).dz < 0, "Forbidden exit still preferred");
    }

    private static void shiftAfterShot(boolean miss) {
        Duel d = pair(true, 11);
        d.left.motion.evadeIn = 40;
        while (d.tick < 8) d.step();
        check(d.right.kit.lastFired == 8 && d.right.lastStrike < 0, "Pulse recorded on contact instead of launch");
        if (miss) d.left.motion.z += 10;
        d.step();
        check(d.right.motion.pilot.laser.shifting, "No immediate post-shot movement");
        while (d.tick < 13) d.step();
        check((d.right.lastStrike == 13) != miss && d.right.motion.pilot.laser.shifting, "Wrong pulse outcome");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
