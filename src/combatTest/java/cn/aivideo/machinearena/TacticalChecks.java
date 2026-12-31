package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

/** Directed setups use the real combat clock, movement and hit resolution. */
final class TacticalChecks {
    static void run() {
        simultaneousObservation(true);
        simultaneousObservation(false);
        recognizeSpending(0);
        recognizeSpending(2);
        fullOnThisTick();
        check(Rework.estimatedDelay(84, Loadout.HAMMER) == 199
            && Rework.estimatedDelay(98, Loadout.HAMMER) == 19
            && Rework.estimatedDelay(100, Loadout.HAMMER) == 0, "Wrong estimate from the public gauge");
        defenseBeforeCharge();
        incomingBlow();
        overclockAtImpact(44, true);
        overclockAtImpact(45, false);
        pulseRace(3, Pilot.Order.LETHAL);
        pulseRace(4, Pilot.Order.BASIC);
        for (int guard : new int[] { 0, 4, 5, 9, 13, 14 }) {
            guardedRace(guard, 0, false);
            guardedRace(guard, 4, false);
            guardedRace(guard, 5, true);
        }
        guardedRace(15, 5, false);
        recoveryWindow(0.70, Pilot.Order.BASIC);
        recoveryWindow(-0.70, Pilot.Order.SPECIAL);
        extendedMallet(0.30, Pilot.Order.REPOSITION);
        extendedMallet(-0.30, Pilot.Order.BASIC);
        for (boolean gold : new boolean[] { false, true }) {
            anticipateSwing(gold);
            etchDeadline(gold, 2964);
            etchDeadline(gold, 2965);
            deadline(gold, 2964, 159, 0, Pilot.Order.BASIC);
            deadline(gold, 2964, 160, 0, Pilot.Order.SPECIAL);
            deadline(gold, 2964, 145, 14, Pilot.Order.BASIC);
            deadline(gold, 2964, 145, 15, Pilot.Order.SPECIAL);
            deadline(gold, 2964, 180, 0, Pilot.Order.SPECIAL);
            deadline(gold, 2965, 180, 0, Pilot.Order.BASIC);
            deadline(gold, 2987, 130, 0, Pilot.Order.BASIC);
            deadline(gold, 2988, 130, 0, Pilot.Order.TOO_LATE);
        }
        mobileFinish(2770, false, 1910, 11);
        mobileFinish(6254, false, 2050, 20);
        mobileFinish(7382, true, 1921, 1);
        mobileFinish(4682, true, 1951, 40);
        preemptiveWithdrawal();
        exitWithCooldown(false);
        exitWithCooldown(true);
        reflectedApproach();
        shiftAfterShot(false);
        shiftAfterShot(true);
        naturalShift(467, 243, false);
        naturalShift(28, 1213, true);
        interceptMirror();
        raceToInterrupt();
        rushDuringRecovery(15, true);
        rushDuringRecovery(16, false);
        releaseBoundary();
        basicInsteadOfInterrupt(0, 16, true);
        basicInsteadOfInterrupt(0, 17, false);
        basicInsteadOfInterrupt(1, 27, true);
        basicInsteadOfInterrupt(1, 28, false);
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

    private static void recognizeSpending(int recovery) {
        Duel d = pair(true, 9);
        full(d.left);
        full(d.right);
        d.right.recover(recovery);
        Pilot pilot = d.right.motion.pilot;
        d.step();
        check(d.left.castStart == 0 && d.right.castStart < 0, "Wrong starting order");
        if (recovery == 0) check(pilot.order == Pilot.Order.INTERRUPT_RISK, "Read same-tick spending");
        d.step();
        check(pilot.rival.energy == 0 && pilot.rival.lastFreeEnergy == 100 && pilot.laser.margin == -19
            && pilot.order == Pilot.Order.INTERRUPT_RISK, "A spent meter created a false opening");
        while (d.tick < 4 && pilot.order != Pilot.Order.LOCKED_ATTACK) d.step();
        check(pilot.order == Pilot.Order.LOCKED_ATTACK && d.right.castStart < 0, "Missed the visible hammer lift");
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

    private static void overclockAtImpact(int hp, boolean lethal) {
        Duel d = pair(true, 2);
        d.tick = 1202;
        full(d.right);
        d.right.hp = hp;
        Pilot pilot = d.right.motion.pilot;
        pilot.rival.casting = Duel.NORMAL;
        pilot.rival.basicAge = 8;
        new AttackFactory(d.left, d.radius).mallet(d.right.motion, 1202, HAMMER.kit.reach, false);
        d.step();
        check((pilot.defense.evaluated == 1203) == lethal, "Mallet danger used launch time instead of impact");
    }

    static Duel approach(int hazard, boolean spent, boolean charged, boolean mirror, boolean ready) {
        Duel d = pair(true, 14);
        Movement m = d.right.motion;
        while (charged && d.right.energy() < 98) d.right.kit.advance(0, 14);
        d.left.motion.pilot.mirrorFlank = m.pilot.mirrorFlank = mirror;
        if (ready) m.evadeIn = 0;
        if (hazard != 0) {
            m.z = hazard;
            new AttackFactory(d.left, d.radius).site(AttackShape.SLAM, m, -2, 1, 8, 5.2, 0);
            m.z = 0;
        }
        if (spent) m.pilot.rival.rushSeen = -20;
        return d;
    }

    private static LaserPlan exit(int hazardSide, boolean spent, boolean charged) {
        Duel d = approach(hazardSide * 4, spent, charged, false, false);
        d.step();
        return d.right.motion.pilot.laser;
    }

    private static void pulseRace(int ticksToMelee, Pilot.Order expected) {
        Duel d = pair(true, 2);
        full(d.right);
        d.right.hp = 10;
        d.left.stun = ticksToMelee + 1;
        d.step();
        // The mallet can land ten ticks after it starts. A pulse needs thirteen.
        check(d.right.motion.pilot.order == expected, "Counted a simultaneous reply as a safe first strike");
        check(d.right.energy() == Duel.MAX_EU, "Emergency choice spent the laser's charge");
    }

    private static void guardedRace(int guard, int recovery, boolean pulse) {
        Duel d = pair(true, 2);
        d.tick = 1906;
        full(d.right);
        d.right.hp = 72;
        d.left.hp = 50;
        d.left.motion.guard = guard;
        d.left.recover(recovery);
        d.step();
        if (recovery == 0) check(d.left.casting == Duel.NORMAL, "A guard does not block a basic attack");
        check(d.right.motion.pilot.order == (pulse ? Pilot.Order.BASIC : Pilot.Order.REPOSITION),
            "Counted a guard as extra time or ignored a guard at impact");
        if (!pulse) return;
        while (d.tick < 1920 && d.endedAt < 0) d.step();
        check(d.endedAt == 1920 && d.left.hp == 0 && d.right.hp == 72, "Pulse did not beat the reply");
    }

    private static void recoveryWindow(double closing, Pilot.Order expected) {
        Duel d = pair(true, 6.1);
        full(d.right);
        d.right.hp = 10;
        d.left.recover(17);
        d.right.motion.prevX = d.right.motion.x + closing;
        d.step();
        check(d.right.motion.pilot.order == expected, "Ignored approach during a long hammer recovery");
    }

    private static void extendedMallet(double outward, Pilot.Order expected) {
        Duel d = pair(true, 5.3);
        d.left.kit.stacks = 1;
        Movement laser = d.right.motion;
        laser.x -= outward;
        d.left.motion.pilot.observe(d.right, -1);
        laser.x += outward;
        d.step();
        Pilot pilot = d.left.motion.pilot;
        check(pilot.hammer.rest == 54 && pilot.order == expected, "Ignored closing speed on the opening rush");
        d.step();
        check(!pilot.hammer.waitForContact, "Kept delaying the swing after the first step");
    }

    // Identical observations until the predicted swing. On the next
    // tick vary only whether the hammer actually raised its mallet.
    private static void anticipateSwing(boolean goldHammer) {
        Pilot waiting = firstLift(goldHammer, false);
        Pilot raised = firstLift(goldHammer, true);
        check(waiting.order == Pilot.Order.BASIC && raised.order == waiting.order,
            "A new lift changed the pulse decision on its first visible tick");
        check(raised.laser.dx == waiting.laser.dx && raised.laser.dz == waiting.laser.dz
                && !raised.expectMallet && !waiting.expectMallet, "The pilot reacted to the first pose");
    }

    private static Pilot firstLift(boolean goldHammer, boolean swing) {
        Duel d = pair(goldHammer, 2);
        Duel.Fighter hammer = goldHammer ? d.left : d.right;
        Duel.Fighter laser = goldHammer ? d.right : d.left;
        full(laser);
        laser.hp = 40;
        hammer.hp = 500;
        Pilot p = laser.motion.pilot;
        // Holding through a previous recovery keeps this test away from
        // the initial reposition window. Keep both world poses fixed.
        for (int tick = 1884; tick <= 1900; tick++) {
            hammer.recover(Math.max(0, 1900 - tick));
            if (swing && tick == 1900) hammer.beginAttack(1899, false);
            p.observe(hammer, tick);
            p.laser.steer(laser, hammer, 2, tick, true, false, 0, 1);
        }
        p.commit(laser, hammer, 1900, false);
        return p;
    }

    private static void etchDeadline(boolean goldHammer, int tick) {
        Duel d = pair(goldHammer, 8);
        Duel.Fighter laser = goldHammer ? d.right : d.left;
        Duel.Fighter hammer = goldHammer ? d.left : d.right;
        d.tick = tick - 1;
        laser.hp = 100;
        hammer.hp = 260;
        hammer.stun = 40;
        hammer.motion.evadeIn = 60;
        full(laser);
        while (d.endedAt < 0) {
            d.step();
            if (tick == 2964 && d.tick == 2992) {
                check(!laser.shots.isEmpty() && laser.shots.get(0).fired == d.tick,
                    "The last etch did not lock eight ticks before the deadline");
            }
        }
        check(d.endedAt == Duel.LIMIT, "Unexpected finish before the last etch");
        if (tick == 2964) {
            check(laser.lastSpecial == Duel.LIMIT && hammer.hp == 0 && laser.result == Duel.WIN,
                "An etch that arrived at the deadline did not count");
        } else check(laser.castStart < 0 && hammer.hp > 0, "Charged after the last legal start");
    }

    private static void deadline(boolean goldHammer, int tick, int health, int guard, Pilot.Order expected) {
        Duel d = pair(goldHammer, 8);
        Duel.Fighter laser = goldHammer ? d.right : d.left;
        Duel.Fighter hammer = goldHammer ? d.left : d.right;
        d.tick = tick - 1;
        hammer.hp = health;
        hammer.recover(26);
        hammer.motion.guard = guard;
        laser.hp = 100;
        hammer.motion.evadeIn = laser.motion.evadeIn = 0;
        full(laser);
        d.step();
        check(laser.motion.pilot.order == expected, "Incorrect choice on the last attack cycle");
        while (d.endedAt < 0) d.step();
        check(d.endedAt == Duel.LIMIT, "Expected a decision on remaining health");
        if (expected == Pilot.Order.SPECIAL) check(laser.released > 0, "Lost the last legal charge");
        if (expected == Pilot.Order.TOO_LATE) check(hammer.hp == health, "Hit after the deadline");
        if (expected == Pilot.Order.BASIC) {
            check(hammer.lastHit == tick + DefensePlan.basicTime(Loadout.LASER), "Pulse resolved at the wrong time");
            if (health <= 159) check(laser.result == Duel.WIN, "Missed a lead on health");
        }
    }

    private static void mobileFinish(int seed, boolean goldHammer, int tick, int remaining) {
        Duel d = new Duel(goldHammer ? HAMMER : LASER, goldHammer ? LASER : HAMMER, seed, Rules.REWORK);
        Duel.Fighter laser = goldHammer ? d.right : d.left;
        Pilot pilot = laser.motion.pilot;
        while (d.tick < tick && d.endedAt < 0) d.step();
        boolean keepMoving = laser.hp <= Rework.malletDamage(LASER, pilot.rival.stacks, tick + pilot.rival.windup + 1);
        check(pilot.rival.basicAge == 1 && !pilot.expectMallet, "Reacted before recognizing the mallet");
        check(pilot.order == (keepMoving ? Pilot.Order.BASIC : Pilot.Order.SPECIAL),
            "Wrong trade between a mobile pulse and a full charge");
        while (d.endedAt < 0) d.step();
        check(laser.result == Duel.WIN && laser.hp == remaining, "Lost a viable finish");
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

    private static void exitWithCooldown(boolean ready) {
        Duel north = approach(5, false, true, false, ready);
        Duel south = approach(-5, false, true, true, ready);
        for (int tick = 0; tick <= 11; tick++) {
            north.step();
            south.step();
            compareReflection(north.left, south.left);
            compareReflection(north.right, south.right);
            Movement body = north.right.motion;
            if (tick == 0) {
                check(body.pilot.laser.dx > 0 && body.pilot.laser.dz < 0, "Expected an early rear exit");
            }
            if (tick == 1) check((body.dodge > 0) == ready, "Dodge ignored the initial cooldown");
            if (tick == 6) check(LASER.health - north.right.hp == (ready ? 0 : 137), "Wrong marked hit");
        }
        check(north.right.motion.dodge == 0, "Expected the sidestep to finish");
    }

    // Reflect the moving pair and the warning across the arena axis, retaining
    // sides, seed and draw order. Near the rim both pilots prefer the inside.
    private static Duel reflected(int sign) {
        Duel d = pair(true, 11);
        Movement a = d.left.motion, b = d.right.motion;
        a.pilot.mirrorFlank = b.pilot.mirrorFlank = sign < 0;
        a.z = 12 * sign;
        b.z = 11 * sign;
        double length = Math.hypot(b.x - a.x, b.z - a.z);
        a.faceX = (b.x - a.x) / length;
        a.faceZ = (b.z - a.z) / length;
        b.faceX = -a.faceX;
        b.faceZ = -a.faceZ;
        a.vx = 0.25;
        a.vz = -0.08 * sign;
        b.vx = 0.14;
        b.vz = -0.26 * sign;
        for (Movement m : new Movement[] { a, b }) {
            m.prevX = m.x - m.vx;
            m.prevZ = m.z - m.vz;
        }
        double previous = Math.hypot(b.prevX - a.prevX, b.prevZ - a.prevZ);
        a.prevFaceX = (b.prevX - a.prevX) / previous;
        a.prevFaceZ = (b.prevZ - a.prevZ) / previous;
        b.prevFaceX = -a.prevFaceX;
        b.prevFaceZ = -a.prevFaceZ;
        while (d.right.energy() < 98) d.right.kit.advance(0, 11);
        b.evadeIn = 0;
        b.z += sign * 2;
        new AttackFactory(d.left, d.radius).site(AttackShape.SLAM, b, -3, 1, 8, 5.2, 0);
        b.z -= sign * 2;
        return d;
    }

    private static void reflectedApproach() {
        Duel north = reflected(1), south = reflected(-1);
        for (int i = 0; i <= 20; i++) {
            north.step();
            south.step();
            check(north.tick == south.tick, "Reflection changed combat timing");
            compareReflection(north.left, south.left);
            compareReflection(north.right, south.right);
        }
        check(north.right.motion.evadeIn > 0 && north.right.motion.pilot.defense.evaluated >= 0,
            "Mirror missed the warning");
    }

    static void compareReflection(Duel.Fighter a, Duel.Fighter b) {
        Movement m = a.motion, n = b.motion;
        check(Math.abs(m.x - n.x) < 1e-6 && Math.abs(m.z + n.z) < 1e-6
            && Math.abs(m.faceX - n.faceX) < 1e-6 && Math.abs(m.faceZ + n.faceZ) < 1e-6
            && Math.abs(m.vx - n.vx) < 1e-6 && Math.abs(m.vz + n.vz) < 1e-6,
            "Reflection changed motion for " + a.kind);
        check(a.hp == b.hp && a.energy() == b.energy() && a.casting == b.casting && a.stun == b.stun
            && m.dodge == n.dodge && m.evadeIn == n.evadeIn, "Reflection changed the exchange");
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

    private static void naturalShift(int seed, int fire, boolean hit) {
        Duel live = new Duel(HAMMER, LASER, seed, Rules.REWORK);
        Duel control = new Duel(HAMMER, LASER, seed, Rules.REWORK);
        while (live.tick < fire && live.endedAt < 0) {
            live.step();
            control.step();
        }
        Movement a = live.right.motion, b = control.right.motion;
        check(live.right.castStart == fire - Loadout.LASER.windup && live.right.released == 1
            && live.right.kit.lastFired == fire && (live.right.lastSpecial == fire) == hit
            && a.x == b.x && a.z == b.z, "Wrong etch prefix");
        double x = a.x, z = a.z;
        // Forget only this launch after its hit or miss has settled.
        control.right.kit.lastFired = -1000;
        while (live.tick < fire + 17) {
            check(live.endedAt < 0 && control.endedAt < 0, "Incomplete movement window");
            live.step();
            control.step();
            check(live.tick == control.tick, "Shift control drifted");
            if (live.tick == fire) continue;
            check(a.pilot.laser.shifting == (live.tick <= fire + 16) && !b.pilot.laser.shifting,
                "Wrong post-etch review interval");
            if (live.tick == fire + 16) {
                check(Math.hypot(a.x - x, a.z - z) > 4 && Math.hypot(a.x - b.x, a.z - b.z) > 3,
                    "Post-shot steering did not change the exit");
            }
        }
    }

    private static HammerPlan flank(int direction, boolean intercept) {
        Duel d = pair(true, 4);
        Pilot pilot = d.left.motion.pilot;
        pilot.hammer.intercept = intercept;
        pilot.hammer.direct = !intercept;
        // Opposite lateral histories, identical final positions, rolls and attack state.
        for (int i = -4; i <= 0; i++) {
            d.right.motion.z = direction * 0.52 * i;
            pilot.observe(d.right, i + 4);
            pilot.hammer.steer(d.left, d.right, 4, i + 4, false, true, 0, 1);
        }
        check(d.right.motion.z == 0 && Math.abs(pilot.rival.vz - direction * 0.52) < 1e-6,
            "Different decision positions or wrong lateral history");
        Movement hammer = d.left.motion;
        hammer.accelerate(pilot.hammer.dx, pilot.hammer.dz, 0.21);
        MotionState.advance(hammer, d.right.motion);
        check(hammer.x > hammer.prevX, "Pursuit did not advance");
        if (intercept && direction != 0) check(Math.signum(hammer.z) == direction, "Moved away from the cut");
        if (!intercept) check(hammer.z == 0, "Straight pursuit moved sideways");
        return pilot.hammer;
    }

    private static void interceptMirror() {
        HammerPlan left = flank(-1, true), right = flank(1, true);
        check(left.cutAt == 4 && right.cutAt == 4 && left.dz < 0 && right.dz > 0
            && left.lead > 0 && left.lead == right.lead && left.targetZ < 0 && right.targetZ > 0
            && Math.abs(left.targetZ + right.targetZ) < 1e-6, "Intercept point ignored the lateral history");
        check(flank(0, true).lead == 0, "Cut without a lateral signal");
        for (int direction = -1; direction <= 1; direction++) {
            HammerPlan chase = flank(direction, false);
            check(chase.lead == 0 && chase.gain == 0 && chase.dx > 0 && chase.dz == 0,
                "Pursuit control still cut across");
        }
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

    private static void rushDuringRecovery(int recovery, boolean canInterrupt) {
        Duel d = exposed(4, 18, true, 0);
        d.left.recover(recovery);
        d.step();
        HammerPlan plan = d.left.motion.pilot.hammer;
        check(plan.eta == recovery - 1 && plan.advantage == 16 - recovery, "Wrong attack readiness");
        check(canInterrupt ? plan.rest == 54 : plan.late() && plan.rest == 0, "Wrong rush during recovery");
        while (d.tick < 36) d.step();
        if (canInterrupt) {
            check(d.left.castStart == 18 && d.right.interrupted == 35 && d.right.released == 0,
                "Lost a one-tick interrupt window");
        } else {
            check(d.right.released == 1 && d.right.interrupted < 0, "A tie prevented a release");
        }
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
        for (Duel d : new Duel[] { slow, empty }) {
            while (d.tick < 36) d.step();
            check(d.right.released == 1 && d.right.interrupted < 0 && d.left.castStart < 0,
                "Recovered an impossible interrupt");
        }
    }

    private static void basicInsteadOfInterrupt(int stacks, int hp, boolean finish) {
        Duel d = exposed(19, 2, true, 0);
        d.left.kit.stacks = stacks;
        d.right.hp = hp;
        d.step();
        check(d.left.motion.pilot.order == (finish ? Pilot.Order.FINISH : Pilot.Order.TOO_LATE),
            "Missed the loaded mallet threshold");
        if (!finish) return;
        while (d.tick < 27) d.step();
        d.left.shots.get(0).critical = false;
        while (d.tick < 29) d.step();
        check(d.endedAt == 29 && d.right.hp == 0 && d.right.released == 0, "Failed to beat the long charge");
    }

    private static void releaseBoundary() {
        Duel early = exposed(18, 4, true, 0);
        while (early.tick < 36) early.step();
        check(early.left.castStart == 18 && early.right.interrupted == 35, "Last legal interrupt tick");
        Duel far = exposed(18, 18, true, 0);
        far.step();
        check(far.left.motion.pilot.hammer.mode == HammerPlan.Mode.COVER && far.left.castStart < 0,
            "Tried to close a gap after the last legal start");
        while (far.tick < 36) far.step();
        check(far.right.released == 1 && far.right.interrupted < 0, "Out-of-range hammer denied a shot");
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
