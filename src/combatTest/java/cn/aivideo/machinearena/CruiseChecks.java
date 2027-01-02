package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

/** Ordinary rework entry points; the archived course trials have their own fixtures. */
final class CruiseChecks {
    private CruiseChecks() {}

    static void run() {
        for (Machine kind : ROSTER) {
            for (Machine rival : ROSTER) {
                Duel d = new Duel(kind, rival, 467, Rules.REWORK);
                check(d.left.motion.cruise != null && d.right.motion.cruise != null, "Missing shared motor");
                check(d.left.motion.course == null, "Trial leaked into an ordinary fight");
                checkStart(d.left);
                checkStart(d.right);
                if (kind != rival) {
                    Duel mirror = new Duel(rival, kind, 467, Rules.REWORK);
                    check(d.left.motion.vx == -mirror.right.motion.vx && d.left.motion.vz == mirror.right.motion.vz,
                        "Spawn slot changed the opening course");
                }
            }
        }
        check(new Duel(CUTTER, ARC, 15, Rules.REWORK, TrialCourse.Mode.EXCHANGE).left.motion.cruise == null,
            "Two controllers on a trial");
        check(new Duel(CUTTER, ARC, 15, Rules.TACTICAL).left.motion.cruise == null, "Historical pilot changed");
        field(CRYO, MIXER, AttackShape.ICE);
        field(WIRE, CENTRIFUGE, AttackShape.GRID);
        gridRotation();
        mirroredIntercept(1);
        mirroredIntercept(-1);
        bladeWindow();
        hammerPin();
    }

    private static void checkStart(Duel.Fighter fighter) {
        Movement m = fighter.motion;
        check(Math.abs(Math.hypot(m.vx, m.vz) - Cruise.speed(fighter.kind)) < 1e-8, "Wrong launch speed");
    }

    private static void field(Machine caster, Machine target, AttackShape shape) {
        Duel d = new Duel(caster, target, 1, Rules.REWORK);
        Duel.Fighter f = d.left;
        f.beginAttack(10, true);
        f.motion.pilot.observe(d.right, 10);
        f.kit.fire(10, d.right);
        Projectile p = f.shots.get(0);
        check(p.shape == shape && p.visibleAt() == 10 && p.fired == 10 + caster.kit.windup,
            "Field did not expose a full warning");
        Projectile decoded = Projectile.decode(Projectile.encode(f.shots)).get(0);
        check(p.visibleAt() == decoded.visibleAt() && p.variant == decoded.variant, "Lost warning in replay");
        for (int tick = 10; tick <= p.fired; tick++) {
            check(!shape.sample(p, f.motion, d.right.motion, tick), "Damage during windup");
        }
        double x = p.x, z = p.z;
        d.right.motion.z += 4;
        f.windup = 0;
        check(f.kit.fire(p.fired, d.right) && f.shots.size() == 1 && x == p.x && z == p.z,
            "Telegraph moved or doubled at release");
        check(shape.sample(p, f.motion, d.right.motion, p.fired + 1), "First pulse missing");
        Duel interrupt = new Duel(HAMMER, caster, 42, Rules.REWORK);
        Duel.Fighter victim = interrupt.right;
        victim.beginAttack(12, true);
        victim.kit.fire(12, interrupt.left);
        new AttackFactory(interrupt.left, interrupt.radius).site(AttackShape.SLAM, victim.motion, 12, 1, 8, 5.2, 0);
        int loss = interrupt.left.kit.resolve(20, victim);
        victim.kit.receive(20, interrupt.left, 0, loss);
        check(victim.shots.isEmpty() && victim.interrupted == 20, "Cancelled field survived its cast");
    }

    private static void hammerPin() {
        Duel d = new Duel(LASER, HAMMER, 467, Rules.REWORK);
        while (d.tick < 189) d.step();
        check(d.left.stun == 30, "Clean slam did not open a follow-up");
        int hits = d.right.stats.basicHits;
        while (d.tick < 215) {
            d.step();
            check(d.left.stun > 0, "A release or near miss ended the stun");
        }
        d.step();
        check(d.right.stats.basicHits == hits + 1 && d.left.stun == 0, "Follow-up did not release its target");

        Footprint target = new Footprint(LASER);
        Projectile slam = new Projectile(10, 1, 0, 0, 0, 0, 8);
        target.x = 2.4;
        check(Rework.slamStun(slam, target, false, true) == 30, "Center boundary");
        check(Rework.slamStun(slam, target, true, true) == 8, "Guarded center");
        check(Rework.slamStun(slam, target, false, false) == 16, "Archived steering");
        target.x = Math.nextUp(target.x);
        check(Rework.slamStun(slam, target, false, true) == 16, "Grazing contact received a pin");
    }

    private static void gridRotation() {
        Duel duel = new Duel(WIRE, WIRE, 156, Rules.REWORK);
        Movement left = duel.left.motion, right = duel.right.motion;
        AttackFactory first = new AttackFactory(duel.left, duel.radius);
        AttackFactory second = new AttackFactory(duel.right, duel.radius);
        for (int step = 0; step < 32; step++) {
            double angle = step * Math.PI / 32;
            left.faceX = step == 16 ? 0 : StrictMath.cos(angle);
            left.faceZ = StrictMath.sin(angle);
            right.faceX = -left.faceX;
            right.faceZ = -left.faceZ;
            Projectile a = first.field(AttackShape.GRID, 20, 160, 8.5, 3, 5);
            Projectile b = second.field(AttackShape.GRID, 20, 160, 8.5, -3, -5);
            for (int i = 0; i < 3; i++) {
                check(AttackShape.postX(a, i) == -AttackShape.postX(b, i)
                    && AttackShape.postZ(a, i) == -AttackShape.postZ(b, i), "Rotated grid shifted a post");
            }
        }
        Projectile saved = Projectile.decode(Projectile.encode(duel.left.shots)).get(31);
        check(saved.variant == duel.left.shots.get(31).variant, "Reversed heading lost in replay");
        for (int heading : new int[]{-3142, -1571, 0, 1571, 3142}) {
            saved.variant = heading;
            check(AttackShape.gridX(saved, 0) == StrictMath.cos(heading * 0.001)
                && AttackShape.gridZ(saved, 0) == StrictMath.sin(heading * 0.001), "Legacy grid rotated");
        }
    }

    private static void mirroredIntercept(int side) {
        Duel d = new Duel(HAMMER, WIRE, 343, Rules.REWORK);
        Duel.Fighter hammer = d.left;
        hammer.recover(0);
        hammer.motion.evadeIn = 0;
        d.tick = 97;
        hammer.motion.vx = Cruise.speed(HAMMER);
        hammer.motion.vz = 0;
        d.right.motion.vz = side * 0.39;
        d.right.motion.vx = 0;
        d.right.recover(20);
        for (int t = 98; t <= 106; t++) {
            d.step();
            if (t >= 100 && t < 106) check(hammer.motion.hydraulicPhase == t - 99, "Lost dash warning");
        }
        check(hammer.motion.hydraulicPhase == 7 && side * hammer.motion.vz > 0,
            "Intercept did not follow observed lateral motion");
        check(hammer.kit.clash == null && !hammer.motion.ricochet, "Dash copied pair power or shield");
    }

    private static void bladeWindow() {
        Duel d = new Duel(CUTTER, ARC, 15, Rules.REWORK);
        int contacts = 0;
        while (d.tick < 1199 && d.endedAt < 0) {
            int before = d.tick;
            d.step();
            if (d.tick == before || d.tick < 0) continue;
            if (d.left.motion.path.touch >= 0) contacts++;
            if (d.left.kit.maneuver.active(d.tick)) {
                check(!TrialCourse.committedBlade(d.left), "Double spending the third blade");
            }
        }
        check(d.left.stats.basicHits > 35 && d.left.stats.casts > 0, "Cutter lost the overdrive window");
        check(contacts > 0 && d.right.stats.partHits > 0, "Missing hull contact or furnace response");
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
