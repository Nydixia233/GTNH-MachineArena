package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Machine.*;
import static cn.aivideo.machinearena.DefensePlan.Move;

/** Directed warnings. Each branch advances the real duel, including its
 * recovery clocks and the first projectile launched after a defensive action. */
final class DefenseChecks {
    static void run() {
        slam(4, 3.9, Move.DASH, 0);
        slam(5, 3.9, Move.DASH, 124);
        slam(4, 0, Move.DASH, 201);
        slam(8, 0, Move.CONTINUE, 244);
        slam(4, 7, Move.WALK, 0);
        slam(4, 9, Move.CONTINUE, 0);
        for (int sign : new int[] { -1, 1 }) {
            counter(sign, 6, 28, true);
            counter(sign, 35, 28, false);
            counter(sign, 6, 3, false);
            layeredThreat(sign, false);
            layeredThreat(sign, true);
        }
        tooLate();
        reserve(91, false, true);
        reserve(92, false, false);
        reserve(100, false, false);
        reserve(100, true, true);
        incomingSpecial(false);
        incomingSpecial(true);
        lethalRoll(false, false);
        lethalRoll(true, false);
        lethalRoll(true, true);
        finishingBlow();
    }

    private static Duel setup(int seed, double gap, int tick) {
        Duel d = new Duel(HAMMER, LASER, seed, Rules.REWORK, () -> 0);
        d.tick = tick - 1;
        double half = (gap + HAMMER.bodyRadius + LASER.bodyRadius + 0.55) * 0.5;
        d.left.motion.x = d.left.motion.prevX = -half;
        d.right.motion.x = d.right.motion.prevX = half;
        d.left.motion.evadeIn = d.right.motion.evadeIn = 0;
        return d;
    }

    static Duel slamCase(int age, double offset) {
        Duel d = setup(81, 14, 100);
        Movement target = d.right.motion;
        target.z = offset;
        new AttackFactory(d.left, d.radius).site(SLAM, target, 100 - age, 1, 8, 5.2, 0);
        target.z = 0;
        return d;
    }

    private static void slam(int age, double offset, Move expected, int loss) {
        Duel d = slamCase(age, offset);
        d.step();
        DefensePlan plan = d.right.motion.pilot.defense;
        DefensePlan.Path path = plan.paths[plan.selected];
        check(path.move == expected && path.direct == loss, "Wrong defensive choice at " + age + "/" + offset);
        while (d.tick < 108 - age) d.step();
        check(d.right.hp == LASER.health - loss, "Projected and settled hammer losses differ");
        check((d.right.motion.evadeIn > 0) == (expected == Move.DASH), "Unexpected cooldown spend");
    }

    // Insert the same locked pulse with a mirrored offset. The neutral roll
    // makes any damage difference attributable to the route, not criticals.
    static Duel pulse(int sign, int recovery, int enemyRecovery, int energy) {
        return pulseAt(1400, sign, recovery, enemyRecovery, energy);
    }

    static Duel pulseAt(int tick, int sign, int recovery, int enemyRecovery, int energy) {
        Duel d = setup(0, 4, tick);
        d.right.motion.z = d.right.motion.prevZ = sign * 2;
        d.left.recover(recovery + 1);
        d.right.recover(enemyRecovery + 1);
        while (d.right.energy() < energy) d.right.kit.advance(0, 4);
        Projectile ray = new Projectile(tick - 2, 0, 20, sign * 2.2, -5, 0, 5);
        ray.shape = BEAM;
        ray.radius = 0.34;
        ray.roll = 1;
        d.right.shots.add(ray);
        return d;
    }

    private static void counter(int sign, int recovery, int enemyRecovery, boolean canPunish) {
        Duel d = pulse(sign, recovery, enemyRecovery, 0);
        d.step();
        DefensePlan plan = d.left.motion.pilot.defense;
        DefensePlan.Path selected = plan.paths[plan.selected];
        check(selected.move == Move.DASH, "Expected a clear sidestep");
        boolean alternative = false;
        for (int i = 0; i < plan.count; i++) {
            DefensePlan.Path p = plan.paths[i];
            if (p.move == Move.DASH && p.gap > HAMMER.kit.reach && p.direct == 0
                    && p.counter == 0 && Math.abs(p.risk - selected.risk) < 1e-6) alternative = true;
            if (!canPunish) check(p.counter == 0, "Impossible counter received credit");
        }
        check(alternative, "Missing equal-risk control");
        if (!canPunish) return;
        check(selected.z * sign < 0 && selected.counter > 0 && selected.strike == 19
            && selected.strike < selected.reply, "Missed the mirrored punish window");
        while (d.tick < 1409) d.step();
        check(d.left.motion.dodge == 0 && d.left.casting == Duel.NORMAL && d.left.windup == 8,
            "Counter started before landing or missed the opening");
        while (d.tick < 1419) d.step();
        check(d.left.lastStrike == 1419 && d.left.hp == HAMMER.health, "Counter failed to connect safely");
    }

    private static void reserve(int energy, boolean lethal, boolean dash) {
        Duel d = pulse(-1, 6, 28, energy);
        if (lethal) d.left.hp = 30;
        d.step();
        check((d.left.motion.dodge > 0) == dash, "Wrong reserve at " + energy + " EU");
        while (d.tick < 1403) d.step();
        check(d.left.hp > 0 && (d.left.hp == (lethal ? 30 : HAMMER.health)) == dash, "Wrong pulse result");
    }

    static DefensePlan control(Duel.Fighter actor, Duel.Fighter other, int tick, int route) {
        Pilot pilot = actor.motion.pilot;
        if (pilot.defense == null) pilot.defense = new DefensePlan(actor, other);
        DefensePlan plan = pilot.defense;
        plan.forceAt = tick;
        plan.forced = route;
        return plan;
    }

    static Duel layered(int sign, boolean grid, boolean second) {
        Duel d = pulse(sign, 6, 28, 0);
        if (second) {
            Projectile ray = new Projectile(1398, 0, 20, -4 * sign, -4, 0, 8);
            ray.shape = BEAM;
            ray.radius = 0.34;
            ray.roll = 1;
            d.right.shots.add(ray);
        }
        if (grid) new AttackFactory(d.right, d.radius).field(GRID, 1395, 28, 8.5, -14, -14 * sign);
        return d;
    }

    private static void layeredThreat(int sign, boolean forced) {
        Duel d = layered(sign, true, true);
        if (forced) control(d.left, d.right, 1400, sign < 0 ? 19 : 31);
        d.step();
        DefensePlan plan = d.left.motion.pilot.defense;
        DefensePlan.Path chosen = plan.paths[plan.selected];
        int forecast = chosen.direct + chosen.follow;
        check(chosen.restricted == forced && forecast == (forced ? 49 : 0), "Missed a second pulse or grid");
        while (d.tick < 1406) d.step();
        check(HAMMER.health - d.left.hp == forecast, "Layered damage differs from projected damage");
        check(forced ? d.left.bound == 12 && d.left.motion.dodge == 0 : d.left.bound == 0, "Wrong grid control");
    }

    private static void tooLate() {
        Duel d = pulseAt(Duel.LIMIT - 10, -1, 6, 28, 0);
        d.step();
        DefensePlan plan = d.left.motion.pilot.defense;
        for (int i = 0; i < plan.count; i++) check(plan.paths[i].counter == 0, "Credited post-match damage");
    }

    static Duel charging() {
        Duel d = pulse(-1, 6, 28, 100);
        d.right.beginAttack(1390, true);
        d.right.windup = 27;
        return d;
    }

    private static void incomingSpecial(boolean spend) {
        Duel d = charging();
        if (spend) control(d.left, d.right, 1400, 19);
        d.step();
        check((d.left.motion.dodge > 0) == spend, "Failed to keep a dodge for the etch");
        while (d.tick < 1426) d.step();
        check(HAMMER.health - d.left.hp == (spend ? 345 : 36), "Wrong pulse and etch trade");
    }

    static Duel critical(boolean highRoll) {
        Duel d = pulse(-1, 6, 28, 100);
        d.left.hp = Rework.amount(26, HAMMER.armor, 1403, true) + 1;
        if (highRoll) {
            d.right.shots.get(0).roll = 1.09;
            d.right.shots.get(0).critical = true;
        }
        return d;
    }

    private static void lethalRoll(boolean highRoll, boolean spent) {
        Duel d = critical(highRoll);
        if (spent) d.left.motion.evadeIn = 20;
        int hp = d.left.hp;
        d.step();
        DefensePlan plan = d.left.motion.pilot.defense;
        check(plan.paths[0].direct < hp && plan.paths[0].worst >= hp, "Missing possible lethal roll");
        check(spent || plan.selected == 19, "Read a hidden roll or failed to preserve life");
        while (d.tick < 1403) d.step();
        check(d.left.hp == (spent ? 0 : hp), "Wrong survival branch");
    }

    static Duel finisher() {
        Duel d = setup(81, 10, 100);
        d.left.hp = 1;
        d.left.motion.evadeIn = 20;
        while (d.right.energy() < Duel.MAX_EU) d.right.kit.advance(0, 10);
        return d;
    }

    private static void finishingBlow() {
        Duel d = finisher();
        d.step();
        check(d.right.motion.pilot.order == Pilot.Order.FINISH && d.right.casting == Duel.NORMAL,
            "Missed a lethal pulse");
        while (d.tick < 113) d.step();
        check(d.endedAt == 113 && d.right.energy() == Duel.MAX_EU, "Spent the charge or delayed the finish");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
