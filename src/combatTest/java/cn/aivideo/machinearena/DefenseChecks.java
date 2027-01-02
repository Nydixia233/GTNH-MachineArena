package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Machine.*;
import static cn.aivideo.machinearena.DefensePlan.Move;

/** Directed warnings. Each branch advances the real duel, including its
 * recovery clocks and the first projectile launched after a defensive action. */
final class DefenseChecks {
    static void run() {
        slam(4, 0, Move.DASH, 201);
        slam(8, 0, Move.CONTINUE, 244);
        slam(4, 7, Move.WALK, 0);
        slam(4, 9, Move.CONTINUE, 0);
        for (int sign : new int[] { -1, 1 }) {
            slam(4, sign * 3.9, Move.DASH, 0);
            slam(5, sign * 3.9, Move.DASH, 124);
            counter(sign, 6, 28, true);
            counter(sign, 35, 28, false);
            counter(sign, 6, 3, false);
            layeredThreat(sign, false);
            layeredThreat(sign, true);
        }
        mirroredCounters(pulse(-1, 6, 28, 0), pulse(1, 6, 28, 0), 0, 1419);
        mirroredCounters(pulse(-1, 35, 28, 0), pulse(1, 35, 28, 0), 0, -1);
        mirroredCounters(pulse(-1, 6, 3, 0), pulse(1, 6, 3, 0), 34, -1);
        mirroredCounters(counterControl(-1, true), counterControl(1, true), 0, -1);
        mirroredCounters(counterControl(-1, false), counterControl(1, false), 0, 1416);
        guardCounter(0, 377, 381, 0, 34);
        guardCounter(3, 950, 957, 321, 33);
        guardCounter(9, 1861, 1868, 321, 85);
        spentMallet();
        tooLate();
        reserve(91, false, true);
        reserve(92, false, false);
        reserve(100, false, false);
        reserve(100, true, true);
        Duel cues = overlappingCues();
        cues.step();
        check(cues.left.motion.dodge == 0 && cues.left.motion.guard == 0, "Spent on a pulse over a charge");
        walkAndFire();
        reserveForEtch(false, false);
        reserveForEtch(true, false);
        reserveForEtch(false, true);
        lethalRoll(false, false);
        lethalRoll(true, false);
        lethalRoll(true, true);
        finishingBlow();
        finishingThreshold(12, 0, true);
        finishingThreshold(13, 0, false);
        finishingThreshold(17, 4, true);
        finishingThreshold(18, 4, false);
        finishingThreshold(17, 5, false);
        incomingHammer();
        raceAgainstSlam();
        grazingSlam(2355, 2021, 2028, 175, 0);
        grazingSlam(2446, 1005, 1011, 1337, 108);
        visibleLift(false);
        visibleLift(true);
        grazingCounter();
        lockedExit(405, true, 2039, 1, 23, 88);
        lockedExit(1214, true, 2057, 1, 29, 147);
        lockedExit(187, false, 2018, 1, 23, 215);
        lockedExit(603, false, 2001, 1, 34, 233);
        lockedExit(3670, false, 1937, 1, 23, 160);
        lockedExit(4604, false, 2010, 1, 23, 199);
        lockedExit(3402, false, 1500, 2, 25, 908);
        lockedExit(1810, false, 433, 2, 25, 1830);
        recoilRoom(false);
        recoilRoom(true);
        lastExchange(1335, 1950, 30, 20, 1986, 0);
        lastExchange(1009, 1940, 20, 28, 1976, 28);
        conditionalFinish(false);
        conditionalFinish(true);
    }

    private static Duel setup(int seed, double gap, int tick) {
        Duel d = DuelChecks.steering(HAMMER, LASER, seed, () -> 0);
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
        d.left.motion.pilot.mirrorFlank = d.right.motion.pilot.mirrorFlank = sign > 0;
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

    static Duel counterControl(int sign, boolean ignoreSelection) {
        Duel d = pulse(sign, 6, 28, 0);
        DefensePlan plan = new DefensePlan(d.left, d.right);
        d.left.motion.pilot.defense = plan;
        if (ignoreSelection) plan.ignoreCounterAt = 1400;
        else plan.flipWaitAt = 1400;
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
        if (!canPunish) {
            check(selected.counter == 0 && selected.z * sign <= 1e-6, "Favored an expired counter");
            return;
        }
        check(selected.z * sign < 0 && selected.counter > 0 && selected.strike == 19
            && selected.strike < selected.reply, "Missed the mirrored punish window");
        while (d.tick < 1409) d.step();
        check(d.left.motion.dodge == 0 && d.left.casting == Duel.NORMAL && d.left.windup == 8,
            "Counter started before landing or missed the opening");
        while (d.tick < 1419) d.step();
        check(d.left.lastStrike == 1419 && d.left.hp == HAMMER.health, "Counter failed to connect safely");
    }

    private static void mirroredCounters(Duel first, Duel mirror, int loss, int hit) {
        for (int tick = 1400; tick <= 1428; tick++) {
            advanceTo(first, tick);
            advanceTo(mirror, tick);
            TacticalChecks.compareReflection(first.left, mirror.left);
            TacticalChecks.compareReflection(first.right, mirror.right);
        }
        check(first.left.hp == HAMMER.health - loss, "Unexpected follow-up damage");
        if (hit < 0) {
            check(first.right.hp == LASER.health && first.left.casting == Duel.NONE, "Late counter connected");
        } else {
            check(first.left.lastStrike == hit && first.right.hp == LASER.health - 29, "Wrong counter timing");
        }
    }

    private static void guardCounter(int seed, int tick, int start, int incoming, int damage) {
        Duel d = DuelChecks.steering(HAMMER, LASER, seed);
        advanceTo(d, tick);
        DefensePlan plan = d.left.motion.pilot.defense;
        DefensePlan.Path path = plan.paths[plan.selected];
        int hp = d.left.hp;
        check(plan.evaluated == tick && path.move == Move.GUARD && path.counter > 0 && d.left.kit.stacks == 0,
            "Missing guard before the etch");
        check(path.guardStart == start - tick && path.beforeAttack == incoming && path.strike == start + 10 - tick,
            "Wrong order of guard, incoming damage and counter");
        advanceTo(d, start - 1);
        check(hp - d.left.hp == incoming && d.left.kit.stacks == (incoming == 0 ? 0 : 1),
            "Guessed a stack before taking damage");
        if (incoming > 0) {
            Movement a = d.left.motion, b = d.right.motion;
            double gap = Math.hypot(a.x - b.x, a.z - b.z) - HAMMER.bodyRadius - LASER.bodyRadius - 0.55;
            check(path.attackGap > HAMMER.kit.reach && gap > HAMMER.kit.reach
                    && gap <= d.left.kit.basicReach(), "Expected a newly extended mallet");
        }
        advanceTo(d, start);
        check(d.left.casting == Duel.NORMAL && d.left.windup == 8 && d.left.motion.guard > 0,
            "Missed a basic strike while guarding");
        int targetHp = d.right.hp;
        advanceTo(d, start + 10);
        check(d.left.lastStrike == start + 10 && targetHp - d.right.hp == damage, "Guard counter missed");
    }

    private static void spentMallet() {
        Duel d = DuelChecks.steering(HAMMER, LASER, 711);
        advanceTo(d, 1998);
        DefensePlan plan = d.left.motion.pilot.defense;
        DefensePlan.Path path = plan.paths[plan.selected];
        check(plan.evaluated == 1998 && path.move == Move.DASH && path.counter > 0 && path.spentStack,
            "Missed the incoming hit of an earlier mallet");
        check(path.gap > HAMMER.kit.reach && path.attackGap >= 0 && path.attackGap <= HAMMER.kit.reach
                && path.strike == 35, "Used the landing distance for a late recovery");
        advanceTo(d, 2023);
        check(d.left.kit.stacks == 0 && d.left.casting == Duel.NORMAL && d.right.hp == 42,
            "The earlier hit must consume its stack");
        advanceTo(d, 2033);
        check(d.left.lastStrike == 2033 && d.right.hp == 0, "Missed the follow-up after recovery");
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
        // The unforced route accepts a beam to avoid the snare. The forced route
        // takes the beam and three pulses within the forecast window.
        check(chosen.restricted == forced && forecast == (forced ? 114 : 36), "Missed a second pulse or grid");
        while (d.tick < 1420) d.step();
        check(HAMMER.health - d.left.hp == forecast, "Layered damage differs from projected damage");
        check(forced ? d.left.net != null && d.left.net.caughtAt == 1400 && d.left.motion.dodge == 0
            : d.left.net == null && d.left.bound == 0, "Wrong grid control");
    }

    private static void tooLate() {
        Duel d = pulseAt(Duel.LIMIT - 10, -1, 6, 28, 0);
        d.step();
        DefensePlan plan = d.left.motion.pilot.defense;
        for (int i = 0; i < plan.count; i++) check(plan.paths[i].counter == 0, "Credited post-match damage");
    }

    // Two synthetic public cues exercise the reserve threshold only. A single
    // laser cannot fire a pulse while charging. Use reserveForEtch for damage.
    static Duel overlappingCues() {
        Duel d = pulse(-1, 6, 28, 100);
        d.right.beginAttack(1390, true);
        d.right.windup = 27;
        return d;
    }

    private static void walkAndFire() {
        Duel d = DuelChecks.steering(LASER, HAMMER, 365);
        advanceTo(d, 1742);
        DefensePlan plan = d.left.motion.pilot.defense;
        DefensePlan.Path path = plan.paths[plan.selected];
        check(plan.evaluated == d.tick && path.move == Move.WALK && path.counter > 0,
            "Missing the walk out of the mallet");
        check(path.strike == 13 && d.left.casting == Duel.NORMAL && d.left.windup == 8,
            "Walking delayed an in-range pulse");
        int hp = d.left.hp;
        advanceTo(d, 1755);
        check(d.left.kit.lastFired == 1750 && d.left.lastStrike == 1755 && d.left.hp == hp,
            "Walking counter did not land on time");
    }

    private static void reserveForEtch(boolean spend, boolean denyAtLock) {
        Duel d = DuelChecks.steering(LASER, HAMMER, 885);
        Duel.Fighter hammer = d.right, laser = d.left;
        advanceTo(d, 280);
        check(laser.kit.lastFired == 279 && laser.energy() == 100 && laser.casting == Duel.NONE,
            "Expected a pulse before the charge");
        DefensePlan plan = control(hammer, laser, spend ? 281 : -1, 25);
        advanceTo(d, 281);
        check((hammer.motion.dodge > 0) == spend, "Unexpected pulse defense");
        advanceTo(d, 284);
        check(hammer.hp == (spend ? 2080 : 2079), "Wrong pulse cost");
        advanceTo(d, 333);
        check(laser.castStart == 305 && laser.windup == 8 && hammer.motion.evadeIn == (spend ? 18 : 0),
            "Unexpected charge or defense cooldown at lock");
        if (denyAtLock) plan.holdThrough = 341;
        advanceTo(d, 335);
        check((hammer.motion.dodge > 0) == (!spend && !denyAtLock), "Missed the etch defense window");
        int hp = hammer.hp;
        advanceTo(d, 341);
        check(laser.kit.lastFired == 341 && hp - hammer.hp == (spend || denyAtLock ? 414 : 0),
            "Wrong pulse and etch trade");
    }

    private static void advanceTo(Duel d, int tick) {
        while (d.tick < tick && d.endedAt < 0) d.step();
        check(d.tick == tick, "Duel ended before " + tick);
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

    private static void finishingThreshold(int hp, int age, boolean finish) {
        Duel d = finisher();
        d.left.hp = hp;
        d.left.motion.evadeIn = 0;
        if (age > 0) {
            d.left.beginAttack(100 - age, true);
            d.left.windup -= age - 1;
        } else {
            d.left.motion.guard = HAMMER.kit.guardTicks;
        }
        d.step();
        check((d.right.motion.pilot.order == Pilot.Order.FINISH) == finish, "Wrong pulse damage floor");
        if (!finish) return;
        while (d.tick < 108) d.step();
        Projectile pulse = d.right.shots.get(0);
        pulse.critical = false;
        pulse.roll = 0.90;
        while (d.tick < 112) d.step();
        check((d.left.motion.guard > 1) == (age == 0), "Wrong guard state before contact");
        d.step();
        check(d.endedAt == 113 && d.left.hp == 0, "Relied on a critical to finish");
    }

    private static void visibleLift(boolean hold) {
        Duel d = DuelChecks.steering(HAMMER, LASER, 130);
        while (d.tick < 2026 && d.endedAt < 0) d.step();
        check(d.right.hp == 10 && d.right.energy() == Duel.MAX_EU && d.left.windup == 5,
            "Recheck the visible mallet prefix");
        if (hold) control(d.right, d.left, -1, 0).holdThrough = 2033;
        int dodges = d.right.stats.dodges;
        d.step();
        check(d.right.motion.pilot.expectMallet && (d.right.motion.dodge > 0) != hold,
            "Expected an early legal escape before the mallet locked");
        while (d.tick < 2031 && d.endedAt < 0) d.step();
        Projectile mallet = d.left.shots.get(d.left.shots.size() - 1);
        check(mallet.shape == MALLET && mallet.fired == 2031 && mallet.evaded != hold,
            "Early escape did not track the actual release");
        while (d.tick < 2033 && d.endedAt < 0) d.step();
        check(mallet.hit == hold && (d.right.hp == 0) == hold, "Wrong mallet result");
        check(d.right.stats.dodges == dodges + (hold ? 0 : 1), "Wrong pre-emptive dodge credit");
    }

    private static void grazingCounter() {
        Duel d = DuelChecks.steering(LASER, HAMMER, 1848);
        // Preserve the earlier duel's prefix by delaying the guard follow-up once.
        control(d.right, d.left, -1, 0).flipWaitAt = 1955;
        while (d.tick < 2033 && d.endedAt < 0) d.step();
        check(d.left.hp == 152 && d.right.windup == 8, "Recheck the grazing slam prefix");
        d.step();
        DefensePlan plan = d.left.motion.pilot.defense;
        DefensePlan.Path selected = plan.paths[plan.selected];
        boolean riskier = false;
        for (int i = 0; i < plan.count; i++) {
            DefensePlan.Path p = plan.paths[i];
            if (p.counter > 0 && p.edgeRisk > selected.edgeRisk && p.direct == 0) riskier = true;
        }
        check(riskier && selected.move == Move.DASH, "Lost the choice between a wider exit and a counter");
        while (d.tick < 2041 && d.endedAt < 0) d.step();
        check(d.left.hp == 152 && d.left.stun == 0, "A marginal counter outweighed a clear landing");
    }

    private static void lockedExit(int seed, boolean goldHammer, int tick, int age, int exit, int hp) {
        Duel d = DuelChecks.steering(goldHammer ? HAMMER : LASER, goldHammer ? LASER : HAMMER, seed);
        Duel.Fighter laser = goldHammer ? d.right : d.left;
        advanceTo(d, tick);
        DefensePlan plan = laser.motion.pilot.defense;
        Projectile slam = plan.paths[0].first;
        check(plan.evaluated == tick && slam.shape == SLAM && slam.fired == tick - age && laser.hp == hp,
            "Recheck the visible marker before the escape in " + seed);
        check(plan.selected == exit && laser.motion.dodge > 0, "Wrong exit under a swinging hammer in " + seed);
        advanceTo(d, slam.fired + (int) slam.duration);
        check(!slam.hit && laser.hp == hp && laser.stun == 0, "Lost a reachable escape in " + seed);
    }

    private static void recoilRoom(boolean hold) {
        Duel d = DuelChecks.steering(HAMMER, LASER, 3641);
        advanceTo(d, 1440);
        if (hold) control(d.right, d.left, -1, 0).holdThrough = 1445;
        d.step();
        DefensePlan plan = d.right.motion.pilot.defense;
        check(plan.evaluated == 1441 && d.right.hp == 857, "Recheck the approach to the rail");
        for (int i = 0; i < plan.count; i++) {
            DefensePlan.Path path = plan.paths[i];
            check(path.stun == 16 && path.roomAt == LASER.kit.dashTicks, "Compared room before recoil");
        }
        check(plan.paths[1].room < 1.1 && (d.right.motion.dodge > 0) == !hold, "Overvalued walking into recoil");
        advanceTo(d, 1445);
        check(d.right.hp == (hold ? 613 : 651), "Missed a damage reduction near the rail");
        advanceTo(d, 1520);
        check(d.right.hp == (hold ? 534 : 572) && d.left.hp == 671, "Lost the benefit before dodge recovery");
    }

    private static void lastExchange(int seed, int tick, int exit, int afterSlam, int end, int remaining) {
        Duel d = DuelChecks.steering(HAMMER, LASER, seed);
        advanceTo(d, tick);
        DefensePlan plan = d.right.motion.pilot.defense;
        Projectile slam = plan.paths[0].first;
        check(plan.evaluated == tick && plan.selected == exit && slam.shape == SLAM,
            "Lost the last pulse opportunity in " + seed);
        advanceTo(d, slam.fired + (int) slam.duration);
        check(slam.hit && d.right.hp == afterSlam && d.right.stun == 16, "Changed landing in " + seed);
        while (d.endedAt < 0) d.step();
        check(d.endedAt == end && d.left.hp == 0 && d.right.hp == remaining, "Changed last exchange in " + seed);
    }

    private static void conditionalFinish(boolean forceCharge) {
        Duel d = DuelChecks.steering(LASER, HAMMER, 1725);
        advanceTo(d, 1906);
        check(d.left.hp == 72 && d.right.hp == 50 && d.left.energy() == Duel.MAX_EU,
            "Recheck the unguarded pulse race");
        Pilot pilot = d.left.motion.pilot;
        if (forceCharge) pilot.replayAttack = Pilot.Order.SPECIAL;
        d.step();
        check(pilot.order == (forceCharge ? Pilot.Order.SPECIAL : Pilot.Order.BASIC),
            "Wrong choice before a potentially lethal reply");
        while (d.endedAt < 0) d.step();
        check(d.right.hp == 0 && d.left.hp == (forceCharge ? 1 : 72) && d.endedAt == (forceCharge ? 1943 : 1920),
            "Wrong pulse or charge outcome");
    }

    private static void grazingSlam(int seed, int tick, int impact, int hp, int loss) {
        Duel d = DuelChecks.steering(LASER, HAMMER, seed);
        advanceTo(d, tick);
        DefensePlan plan = d.left.motion.pilot.defense;
        Projectile slam = plan.paths[0].first;
        check(d.left.hp == hp && plan.evaluated == tick && slam.shape == SLAM && d.left.motion.dodge > 0,
            "Recheck slam prefix " + seed);
        advanceTo(d, impact);
        double distance = AttackShape.distance(d.left.motion, slam.atX(slam.duration), slam.atZ(slam.duration));
        check(Math.abs(distance - slam.radius) < 0.005 && (distance <= slam.radius) == (loss > 0),
            "Lost the two sides of the slam boundary");
        check(hp - d.left.hp == loss && d.left.stun == (loss > 0 ? 16 : 0), "Wrong grazing hit");
    }

    private static void raceAgainstSlam() {
        for (boolean forceCharge : new boolean[] { false, true }) {
            Duel d = DuelChecks.steering(LASER, HAMMER, 684);
            advanceTo(d, 1882);
            check(d.right.hp == 18 && d.left.hp == 279 && d.left.energy() == Duel.MAX_EU,
                "Recheck the natural close-out prefix");
            Pilot pilot = d.left.motion.pilot;
            if (forceCharge) pilot.replayAttack = Pilot.Order.SPECIAL;
            advanceTo(d, 1883);
            check(d.right.windup == 16 && pilot.order == (forceCharge ? Pilot.Order.SPECIAL : Pilot.Order.FINISH),
                "Wrong choice against an incoming slam");
            while (d.endedAt < 0) d.step();
            check(forceCharge ? d.left.interrupted == 1899 && d.endedAt == 1926 && d.left.hp == 0
                : d.right.hp == 0 && d.endedAt == 1896, "Wrong result of the close-out race");
        }
    }

    private static void incomingHammer() {
        // The earlier 966 prefix had one delayed guard follow-up. Replay it
        // on both branches, then alter only the choice at 1885.
        for (boolean forceCharge : new boolean[] { false, true }) {
            Duel d = DuelChecks.steering(HAMMER, LASER, 966);
            control(d.left, d.right, -1, 0).flipWaitAt = 1204;
            while (d.tick < 1884 && d.endedAt < 0) d.step();
            check(d.left.hp == 22 && d.right.energy() == Duel.MAX_EU, "Recheck the close-out prefix");
            Pilot pilot = d.right.motion.pilot;
            if (forceCharge) pilot.replayAttack = Pilot.Order.SPECIAL;
            d.step();
            check(pilot.replayAttack == null, "One-tick replay choice persisted");
            check(pilot.order == (forceCharge ? Pilot.Order.SPECIAL : Pilot.Order.FINISH),
                "Missed the close-out decision");
            while (d.endedAt < 0) d.step();
            check(forceCharge ? d.right.interrupted == 1900 && d.right.hp == 0
                : d.left.hp == 0 && d.endedAt == 1898, "Wrong close-out outcome");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
