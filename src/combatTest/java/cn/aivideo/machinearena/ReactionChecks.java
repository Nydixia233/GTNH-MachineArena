package cn.aivideo.machinearena;

import java.util.List;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.CombatEvent.Type;
import static cn.aivideo.machinearena.Machine.*;

/** Boundary cases for the eight-machine trial, in addition to the standard replay checks. */
final class ReactionChecks {
    private ReactionChecks() {}

    static void run() {
        for (boolean reverse : new boolean[] { false, true }) {
            prism(reverse);
            sever(reverse, true);
            sever(reverse, false);
            intercept(reverse, BOLT, 0, true);
            intercept(reverse, BOLT, Projectile.RETURN, false);
            intercept(reverse, DISC_OUT, 0, true);
            intercept(reverse, DISC_OUT, 2, false);
            freeze(reverse, true);
            freeze(reverse, false);
            simultaneousDefense(reverse);
        }
        crossing();
        grid();
        hold(true);
        hold(false);
        delivery();
        movement();
        capacitor();
        escape();
        courseTrials();
    }

    private static void prism(boolean reverse) {
        Duel duel = new Duel(reverse ? LASER : HAMMER, reverse ? HAMMER : LASER, 467, Rules.REWORK);
        Duel.Fighter laser = reverse ? duel.left : duel.right;
        Duel.Fighter hammer = reverse ? duel.right : duel.left;
        laser.kit.start();
        laser.motion.path.touch = 0;
        laser.kit.stacks = 3;
        hammer.recover(20);
        laser.motion.pilot.observe(hammer, 10);
        laser.kit.fire(10, hammer);
        check(laser.kit.stacks == 3, "Spent a full prism on an idle hammer");
        hammer.casting = Duel.NORMAL;
        hammer.windup = 2;
        laser.motion.pilot.observe(hammer, 11);
        laser.kit.fire(11, hammer);
        check(laser.kit.stacks == 0 && laser.kit.clash.cue(11) == Clash.Cue.PRISM, "Missed the visible lift");
        check(hammer.kit.basicReach() == 5.6, "Lost ricochet reach");
        Duel ordinary = new Duel(HAMMER, ARC, 1, Rules.REWORK);
        check(ordinary.left.kit.basicReach() == 3.6 && HAMMER.kit.power == 28, "Ricochet leaked into the roster");
    }

    private static Projectile shot(AttackShape kind, int part, double x, double z, double dx, double dz) {
        Projectile p = new Projectile(0, part, x, z, dx, dz, 4);
        p.shape = kind;
        p.radius = 0.5;
        p.roll = 1;
        return p;
    }

    private static void locate(MotionState actor, double x) {
        actor.x = actor.prevX = x;
        actor.z = actor.prevZ = 0;
        actor.faceX = actor.prevFaceX = x == 0 ? 1 : -1;
        actor.faceZ = actor.prevFaceZ = 0;
    }

    private static void intercept(boolean reverse, AttackShape shape, int part, boolean expected) {
        Machine rival = shape == BOLT ? ARC : CENTRIFUGE;
        Duel d = new Duel(reverse ? rival : CENTRIFUGE, reverse ? CENTRIFUGE : rival, 3, Rules.REWORK);
        Duel.Fighter owner = reverse ? d.right : d.left;
        Duel.Fighter other = reverse ? d.left : d.right;
        locate(owner.motion, 0);
        locate(other.motion, 25);
        owner.kit.stacks = 2;
        Projectile disc = shot(DISC_BACK, 0, 5, 0, -1.25, 0);
        Projectile incoming = shot(shape, part, 5.5, 0, -1.5, 0);
        owner.shots.add(disc);
        other.shots.add(incoming);
        ReturnGuard.resolve(owner, other, 1);
        check(disc.intercepted == expected && incoming.intercepted == expected, "Interception filter");
        if (!expected) return;
        check(!disc.hit && !incoming.hit && incoming.contactTick < 0, "Interception counted as damage");
        int energy = owner.energy(), rivalEnergy = other.energy();
        other.kit.stacks = 2;
        if (shape == DISC_OUT) {
            check(other.shots.size() == 2 && other.shots.get(1).intercepted, "Stopped blade rearmed");
        }
        for (int tick = 1; tick <= 6; tick++) {
            check(owner.kit.resolve(tick, other) == 0 && other.kit.resolve(tick, owner) == 0, "Ghost hit");
        }
        check(owner.kit.stacks == 1 && owner.energy() == energy + 2, "Incorrect empty return");
        check(other.shots.size() == (shape == DISC_OUT ? 2 : 1), "Double recall");
        if (shape == DISC_OUT) {
            Projectile returnLeg = other.shots.get(1);
            int end = returnLeg.fired + (int) returnLeg.duration;
            for (int tick = 7; tick <= end + 1; tick++) other.kit.resolve(tick, owner);
            check(other.energy() == rivalEnergy + 2 && other.kit.stacks == 1, "Rival did not empty-collect once");
        }
        List<Projectile> decoded = Projectile.decode(Projectile.encode(owner.shots));
        check(decoded.get(0).intercepted && decoded.get(0).finished == 1, "Spent disc packet");
    }

    private static void crossing() {
        Duel duel = new Duel(CENTRIFUGE, ARC, 1, Rules.REWORK);
        Movement own = duel.left.motion, enemy = duel.right.motion;
        locate(own, 0);
        locate(enemy, 25);
        Projectile disc = shot(DISC_BACK, 0, 5, 0, -1.25, 0);
        Projectile late = shot(BOLT, 0, 4.89, -5, 0, 5);
        late.radius = 0.1;
        check(!Double.isFinite(ReturnGuard.contact(disc, late, own, enemy, 1)), "Asynchronous tracks crossed");
        Projectile prior = shot(BOLT, 0, 3, 0, 0, 0);
        check(!Double.isFinite(ReturnGuard.contact(disc, prior, own, enemy, 1)), "Casing contact must win");
        Projectile tie = shot(DISC_BACK, 0, 16.0 / 3, 0, -4.0 / 3, 0);
        Projectile arrives = shot(BOLT, 0, 4, 0, -1, 0);
        check(!Double.isFinite(ReturnGuard.contact(tie, arrives, own, enemy, 1)), "Casing lost an equal-time hit");
        arrives.travel = 0.99;
        check(Double.isFinite(ReturnGuard.contact(tie, arrives, own, enemy, 1)), "Early interception rejected");
    }

    private static void freeze(boolean reverse, boolean spend) {
        Duel duel = new Duel(reverse ? MIXER : CRYO, reverse ? CRYO : MIXER, 79, Rules.REWORK);
        Duel.Fighter cold = reverse ? duel.right : duel.left;
        Duel.Fighter mixer = reverse ? duel.left : duel.right;
        cold.kit.stacks = 7;
        mixer.kit.stacks = 4;
        cold.motion.pilot.observe(mixer, 40);
        mixer.kit.lockShaft(40);
        check(cold.motion.pilot.rival.lockUntil == 0 && mixer.kit.stacks == 4, "Read the new order");
        if (spend) cold.kit.armor(40);
        new AttackFactory(cold, duel.radius).field(ICE, 39, 60, 8, mixer.motion.x, mixer.motion.z);
        int damage = cold.kit.resolve(40, mixer);
        check(cold.kit.stacks == (spend ? 5 : 1), "Spent a new layer twice");
        check(mixer.events[mixer.events.length - 1].type == Type.LOCK, "Freeze spent the shatter guard");
        cold.kit.resolve(50, mixer);
        check((mixer.events[mixer.events.length - 1].type == Type.ABSORB) == !spend, "Wrong fracture");
        check(damage > 0 && mixer.kit.locked(55) && !mixer.kit.locked(56), "Lock duration");
    }

    // Run the real decision entry both ways. Each side can spend based on the last completed
    // tick, but neither can know the other is about to stop the pull or to spend its cold.
    private static void simultaneousDefense(boolean reverse) {
        Duel d = new Duel(reverse ? MIXER : CRYO, reverse ? CRYO : MIXER, 79, Rules.REWORK);
        Duel.Fighter cold = reverse ? d.right : d.left;
        Duel.Fighter mixer = reverse ? d.left : d.right;
        d.tick = 99;
        locate(mixer.motion, 0);
        locate(cold.motion, 8.5);
        cold.recover(20);
        mixer.recover(20);
        cold.motion.evadeIn = mixer.motion.evadeIn = 0;
        for (int i = 0; i < 80; i++) mixer.kit.advance(i, 0);
        cold.kit.stacks = 5;
        new AttackFactory(cold, d.radius).field(ICE, 89, 60, 5.3, 0, 0);
        cold.kit.resolve(90, mixer);
        AttackFactory tools = new AttackFactory(mixer, d.radius);
        tools.field(VORTEX, 91, 80, tools.reach(cold.motion, 7.6), 0, 0);
        d.step();
        check(mixer.kit.locked(100) && mixer.kit.stacks == 4, "Stabilizer spent the mixed charge");
        check(cold.kit.stacks == 1 && cold.events[0].type == Type.VENT, "Retreat lost the cold burst");
        check(cold.motion.kickX != 0, "Shaft lock disabled the vortex");
        check(cold.shots.stream().anyMatch(p -> p.shape == ICE && p.part == Projectile.RETURN), "No ice trail");
    }

    private static void sever(boolean reverse, boolean reel) {
        Duel d = new Duel(reverse ? CENTRIFUGE : WIRE, reverse ? WIRE : CENTRIFUGE, 156, Rules.REWORK);
        Duel.Fighter wire = reverse ? d.right : d.left;
        Duel.Fighter discs = reverse ? d.left : d.right;
        double sign = reverse ? -1 : 1;
        locate(wire.motion, 15 * sign);
        Projectile grid = new AttackFactory(wire, d.radius).field(GRID, 0, 160, 8.5, 0, 0);
        grid.variant = reverse ? 8192 : 0;
        Projectile outgoing = shot(DISC_OUT, 0, -6 * sign, 0, 4 * sign, 0);
        discs.shots.add(outgoing);
        CableCut.resolve(discs, wire, 1);
        check(grid.frayed(1) && grid.cutEdge < 0 && outgoing.spentCut, "First pass must fray one lead");
        Projectile copy = Projectile.decode(Projectile.encode(wire.shots)).get(0);
        check(copy.frayed(1) && copy.cableContact(1) == 0.5, "Lost cable wear on late join");
        discs.shots.add(shot(DISC_BACK, 0, -10 * sign, 0, 4 * sign, 0));
        discs.shots.add(shot(DISC_OUT, 1, -10 * sign, 0, 4 * sign, 0));
        Projectile intercepted = shot(DISC_OUT, 0, -10 * sign, 0, 4 * sign, 0);
        intercepted.intercepted = true;
        discs.shots.add(intercepted);
        CableCut.resolve(discs, wire, 2);
        check(grid.cutEdge < 0, "Ineligible blade severed the lead");
        if (reel) {
            wire.kit.maneuver.cut(grid, 0, 1);
            wire.kit.maneuver.commitCut(wire, 3);
        }
        discs.shots.add(shot(DISC_OUT, 0, -14 * sign, 1, 4 * sign, 0));
        CableCut.resolve(discs, wire, 3);
        copy = Projectile.decode(Projectile.encode(wire.shots)).get(0);
        check(copy.cutAt == 3 && copy.cutEdge == (reel ? 0 : 1), "Cut order changed");
        check(copy.anchor == (reel ? 1 : -1), "Enemy cut created a reel");
        check(discs.events.length == (reel ? 1 : 2), "Missing or duplicate cut signal");
        locate(discs.motion, -4.25 * sign);
        check(touchesGrid(copy, discs.motion) == reel, "Wrong lead remained live");
        locate(discs.motion, 8.5 * sign);
        check(touchesGrid(copy, discs.motion), "Remaining leads stopped conducting");
    }

    private static void hold(boolean attack) {
        Duel d = new Duel(WIRE, CENTRIFUGE, 156, Rules.REWORK);
        Duel.Fighter victim = d.right;
        Projectile grid = new AttackFactory(d.left, d.radius).field(GRID, 0, 160, 8.5, 0, 0);
        locate(victim.motion, 0);
        GridHold.catchTarget(grid, victim, 159);
        check(grid.holding() && victim.net == grid, "Late capture missed");
        for (int tick = 159; tick <= 179; tick++) {
            boolean pulse = GRID.sample(grid, d.left.motion, victim.motion, tick);
            check(pulse == ((tick - 159) % 10 == 0), "Pulse timing changed");
            if (tick <= 161) victim.kit.lastFired = tick;
            victim.lastHit = tick;
            victim.damage = tick == 159 ? 239 : 0;
            GridHold.settle(victim, d.left, tick);
        }
        Projectile saved = Projectile.decode(Projectile.encode(d.left.shots)).get(0);
        check(saved.holding() && saved.struggles == 2 && saved.loss == 239, "Lost escape progress");
        if (attack) victim.kit.lastFired = 180;
        else {
            victim.lastHit = 180;
            victim.damage = 1;
        }
        GridHold.settle(victim, d.left, 180);
        GridHold.catchTarget(grid, victim, 181);
        check(grid.finished == 180 && victim.net == null && !victim.motion.anchored, "Failed escape");
    }

    private static void grid() {
        Duel d = new Duel(WIRE, CENTRIFUGE, 156, Rules.REWORK);
        Duel.Fighter wire = d.left;
        Projectile grid = new AttackFactory(wire, d.radius).field(GRID, 0, 160, 8.5, 0, 0);
        Movement target = d.right.motion;
        target.x = (postX(grid, 0) + postX(grid, 1)) / 2;
        target.z = (postZ(grid, 0) + postZ(grid, 1)) / 2;
        wire.kit.maneuver.cut(grid, 0, 1);
        check(touchesGrid(grid, target), "Premature cut while rival is choosing");
        wire.kit.maneuver.commitCut(wire, 11);
        check(!touchesGrid(grid, target), "Broken edge still charged");
        Projectile copy = Projectile.decode(Projectile.encode(wire.shots)).get(0);
        check(copy.cutEdge == 0 && copy.anchor == 1 && copy.cutAt == 11, "Lost grid cut");
        target.x = postX(grid, 2);
        target.z = postZ(grid, 2);
        check(touchesGrid(grid, target), "Other two edges disabled");
    }

    private static void movement() {
        Duel.Fighter f = new Duel(CUTTER, ARC, 15, Rules.REWORK).left;
        f.kit.maneuver.start(f, 8, 2, 1.4, 0);
        f.kit.maneuver.drive(f.motion, 9);
        check(f.motion.vx == 0, "No warning");
        f.kit.maneuver.drive(f.motion, 15);
        check(f.motion.vx == 1.4 && f.kit.maneuver.active(15), "Cut too short");
        f.motion.kickZ = 0.2;
        f.kit.maneuver.stopIfDue(f.motion, 16, false);
        check(f.motion.vx == 0 && f.motion.kickZ == 0.2, "Velocity leaked or knockback lost");
        f.kit.maneuver.start(f, 17, 2, 1.4, 0);
        f.kit.maneuver.stopIfDue(f.motion, 18, true);
        check(!f.kit.maneuver.active(19), "Interrupted dash resumed");
    }

    private static void delivery() {
        Duel d = new Duel(WIRE, CENTRIFUGE, 156, Rules.REWORK);
        FighterFrame gold = new FighterFrame(), blue = new FighterFrame();
        d.tick = 3;
        gold.capture(d, d.left, 0, 0);
        blue.capture(d, d.right, 0, 0);
        String old = FighterFrame.encode(gold, blue);
        d.left.signal(Type.REEL, 3, 0, 1.25, -3);
        d.right.signal(Type.ARMOR, 3, 0);
        d.right.signal(Type.SHATTER, 3, 0);
        gold.capture(d, d.left, 0, 0);
        blue.capture(d, d.right, 0, 0);
        FighterFrame.decode(FighterFrame.encode(gold, blue), gold, blue);
        check(gold.events[0].x == 1.25 && blue.events.length == 2, "Missing simultaneous events");
        FighterFrame.decode(old, gold, blue);
        check(gold.events.length + blue.events.length == 0, "Old spectator left stale cues");
    }

    // These frame-exact recordings predate the eight shared motors. Keep the
    // original occupied hull, RNG and pilot for those specific timelines.
    private static Duel preview27(Machine first, Machine second, int seed) {
        return new Duel(first, second, seed, Rules.REWORK, Duel.damageRolls(seed, Rules.REWORK), false);
    }

    private static void capacitor() {
        Duel d = preview27(ARC, HAMMER, 475);
        // A stored reaction and a visible hammer wind-up must protect one release.
        Duel.Fighter furnace = d.left, hammer = d.right;
        furnace.hp -= 400;
        furnace.damage = 400;
        furnace.kit.receive(10, hammer, 0, 400);
        hammer.beginAttack(11, true);
        furnace.motion.pilot.observe(hammer, 12);
        furnace.beginAttack(12, true);
        furnace.kit.fire(12, hammer);
        new AttackFactory(hammer, d.radius).site(SLAM, furnace.motion, 12, 1, 8, 5.2, 0);
        int hit = hammer.kit.resolve(20, furnace);
        furnace.hp -= hit;
        furnace.damage = hit;
        furnace.kit.receive(20, hammer, 400, 400 + hit);
        check(hit > 0 && furnace.casting == Duel.SPECIAL && furnace.released == 0
            && furnace.events[furnace.events.length - 1].type == Type.RESIST, "Missing capacitor resistance");
        furnace.windup = 0;
        furnace.kit.fire(34, hammer);
        check(furnace.released == 1, "Protected cast did not release");
    }

    private static void escape() {
        Duel ice = preview27(CRYO, MIXER, 0);
        // The selected cast now spends its four layers at 1574.
        while (ice.tick < 1573 && ice.endedAt < 0) ice.step();
        int frost = ice.left.kit.stacks;
        while (ice.tick < 1574) ice.step();
        check(frost - ice.left.kit.stacks == 4 && ice.left.casting == Duel.NONE, "Slide did not spend frost");
        check(ice.left.recoveryLeft() >= ice.left.motion.dodge + CRYO.kit.interval - 1, "Free spray on slide");
        while (ice.tick < 1577 && ice.endedAt < 0) ice.step();
        double residualX = ice.left.motion.kickX * MotionState.DRAG;
        double residualZ = ice.left.motion.kickZ * MotionState.DRAG;
        int health = ice.left.hp;
        while (ice.tick < 1578) ice.step();
        int remaining = ice.left.motion.dodge;
        check(remaining >= VORTEX.period && ice.left.lastHit == 1578, "Ice spent without taking the pull");
        check(ice.left.hp < health && ice.left.motion.kickX == residualX
            && ice.left.motion.kickZ == residualZ, "Slide must take damage and absorb only the new pull");
        Projectile field = null;
        for (Projectile p : ice.right.shots) {
            if (p.shape == VORTEX && p.contactTick == 1578) field = p;
        }
        check(field != null, "No live vortex for exit check");
        while (ice.tick < 1586 && ice.endedAt < 0) ice.step();
        check(field.fired + field.duration >= ice.tick && !field.hit
            && distance(ice.left.motion, ice.right.motion.x, ice.right.motion.z) > field.radius,
            "Slide still exposed to next pulse");

        // The old 160 fixture now catches the centrifuge before its return flight.
        Duel captured = preview27(WIRE, CENTRIFUGE, 160);
        while (captured.tick < 405) captured.step();
        check(captured.right.net != null, "Missed the first grid contact");
        check(captured.right.net.caughtAt == 389, "Capture tick moved");
        Duel wire = new Duel(WIRE, CENTRIFUGE, 5, Rules.REWORK);
        while (wire.tick < 884 && wire.endedAt < 0) wire.step();
        int hp = wire.left.hp;
        check(wire.left.kit.maneuver.active(884), "Reel never started");
        // The live pilot reels before the return leg at 896. Another shot lands at 941.
        while (wire.tick < 896 && wire.endedAt < 0) wire.step();
        Projectile returning = null;
        for (Projectile p : wire.right.shots) {
            if (p.shape == DISC_BACK && p.fired == 896) returning = p;
        }
        check(returning != null && returning.duration == 11, "No return through the reel window");
        while (wire.tick < 940 && wire.endedAt < 0) wire.step();
        check(wire.left.hp == hp && !returning.hit, "Disc still struck through a predicted exit");
        wire.step();
        check(wire.left.hp < hp, "Reel should not grant immunity to the next disc");
    }

    private static void courseTrials() {
        check(!TrialCourse.supports(MIXER, CRYO) && !TrialCourse.supports(HAMMER, ARC),
            "Experimental routes exposed outside the two trial pairs");
        for (boolean reverse : new boolean[] { false, true }) {
            compareStart(HAMMER, LASER, 467, reverse);
            compareStart(CUTTER, ARC, 15, reverse);
        }

        // Replay the same warning with and without a committed boosted blade.
        Duel actual = lunge();
        Duel control = lunge();
        for (Projectile p : control.left.shots) {
            if (p.shape == SWEEP && p.finished < 0) p.variant /= 2;
        }
        actual.step();
        control.step();
        check(actual.left.motion.dodge > 0 && !actual.left.kit.maneuver.active(actual.tick)
                && actual.left.kit.stacks == 2, "Third blade lunge spent the same two marks again on a sidecut");
        check(control.left.kit.maneuver.active(control.tick) && control.left.kit.stacks == 0,
            "The same warning without the lunge should have spent both marks");
    }

    private static Duel lunge() {
        Duel d = new Duel(CUTTER, ARC, 83, Rules.REWORK, TrialCourse.Mode.EXCHANGE);
        while (d.tick < 286 && d.endedAt < 0) d.step();
        check(d.left.kit.stacks == 2 && d.left.motion.course.committedBlade(d.left), "Missing a loaded third blade");
        return d;
    }

    private static void compareStart(Machine melee, Machine ranged, int seed, boolean reverse) {
        Machine first = reverse ? ranged : melee;
        Machine second = reverse ? melee : ranged;
        Duel bounce = new Duel(first, second, seed, Rules.REWORK, TrialCourse.Mode.BOUNCE);
        Duel exchange = new Duel(first, second, seed, Rules.REWORK, TrialCourse.Mode.EXCHANGE);
        Duel mirror = new Duel(second, first, seed, Rules.REWORK, TrialCourse.Mode.BOUNCE);
        check(bounce.left.motion.ricochet == (melee == HAMMER), "Trial changed combat tuning");
        check(bounce.right.motion.ricochet == bounce.left.motion.ricochet, "Mismatched movement modes");
        for (int i = 0; i < 2; i++) {
            Movement a = (i == 0 ? bounce.left : bounce.right).motion;
            Movement b = (i == 0 ? exchange.left : exchange.right).motion;
            Movement c = (i == 0 ? mirror.right : mirror.left).motion;
            check(a.x == b.x && a.z == b.z && a.vx == b.vx && a.vz == b.vz,
                "Course changed the initial draw");
            check(a.x == -c.x && a.vx == -c.vx && a.z == c.z && a.vz == c.vz,
                "Launch depends on spawn side");
        }
        boolean separated = false;
        while (bounce.tick < 400) {
            bounce.step();
            exchange.step();
            separated |= Math.abs(bounce.left.motion.x - exchange.left.motion.x) > 0.01;
        }
        check(separated, "Trial modes produced identical routes");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
