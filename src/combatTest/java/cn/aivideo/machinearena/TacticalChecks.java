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
        interceptMirror();
        raceToInterrupt();
        releaseBoundary();
        DefenseChecks.run();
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

    private static LaserPlan exit(int hazardSide, boolean spent, boolean charged) {
        Duel d = pair(true, 14);
        Movement m = d.right.motion;
        while (charged && d.right.energy() < 98) d.right.kit.advance(0, 14);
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
        LaserPlan free = exit(0, false, false);
        LaserPlan later = exit(0, true, false);
        check(free.contact < later.contact && free.mode == LaserPlan.Mode.WITHDRAW
            && later.mode == LaserPlan.Mode.FIRE, "Recent hammer surge did not change the warning");
        check(free.dx > 0 && Math.abs(free.dz) > 0.05, "Missed early diagonal retreat");
        LaserPlan left = exit(1, false, true), right = exit(-1, false, true);
        LaserPlan clear = exit(0, false, true);
        check(left.dz < 0 && right.dz > 0 && Math.abs(left.dz + right.dz) < 1e-6
            && Math.abs(left.dx - right.dx) < 1e-6, "Exits did not mirror");
        check(clear.dz * exit(clear.dz > 0 ? 1 : -1, false, true).dz < 0, "Forbidden exit still preferred");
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

    private static HammerPlan flank(int direction, boolean intercept) {
        Duel d = pair(true, 4);
        Pilot pilot = d.left.motion.pilot;
        pilot.hammer.intercept = intercept;
        // Opposite lateral histories, identical final positions, rolls and attack state.
        for (int i = -5; i <= 0; i++) {
            d.right.motion.z = direction * 0.52 * i;
            pilot.observe(d.right, i);
            pilot.hammer.steer(d.left, d.right.motion, 4, i + 5, false, true, 0, 1);
        }
        return pilot.hammer;
    }

    private static void interceptMirror() {
        HammerPlan left = flank(-1, true), right = flank(1, true), direct = flank(1, false);
        check(left.lead > 0 && left.lead == right.lead && left.targetZ < 0 && right.targetZ > 0
            && Math.abs(left.targetZ + right.targetZ) < 1e-6, "Intercept point ignored the lateral history");
        check(direct.lead == 0 && direct.gain == 0, "Pursuit control still cut across");
    }

    private static Duel exposed(int age, double gap, boolean ready, int rest) {
        Duel d = pair(true, gap);
        d.tick = age - 1;
        if (ready) full(d.left);
        d.left.motion.pilot.hammer.rest = rest;
        full(d.right);
        d.right.beginAttack(0, true);
        d.right.windup -= age - 1;
        return d;
    }

    private static void raceToInterrupt() {
        Duel fast = exposed(4, 18, true, 0);
        fast.step();
        HammerPlan plan = fast.left.motion.pilot.hammer;
        check(plan.mode == HammerPlan.Mode.PUNISH && plan.rest == 54 && fast.left.castStart < 0,
            "Should first enter the heavy strike circle");
        while (fast.tick < 36) fast.step();
        check(fast.left.castStart > 4 && fast.left.castStart <= 18 && fast.right.interrupted < 36
            && fast.right.interrupted == fast.left.castStart + 17, "Missed the focus after rushing");
        Duel slow = exposed(4, 18, true, 40);
        slow.step();
        check(slow.left.motion.pilot.hammer.late() && slow.left.motion.pilot.hammer.rest == 39,
            "A spent surge was reused");
        Duel empty = exposed(4, 6, false, 0);
        empty.step();
        check(empty.left.motion.pilot.hammer.late() && empty.left.castStart < 0, "Ignored charge shortage");
    }

    private static void releaseBoundary() {
        Duel early = exposed(18, 4, true, 0);
        while (early.tick < 36) early.step();
        check(early.left.castStart == 18 && early.right.interrupted == 35, "Last legal interrupt tick");
        Duel late = exposed(19, 4, true, 0);
        late.step();
        check(late.left.motion.pilot.order == Pilot.Order.TOO_LATE, "Tied volley counted as an interrupt");
        // Force that rejected order only to verify the actual simultaneous-release rule.
        late.left.beginAttack(19, true);
        while (late.tick < 36) late.step();
        check(late.left.released == 1 && late.right.released == 1 && late.right.interrupted < 0,
            "Same-tick launch removed the laser");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
