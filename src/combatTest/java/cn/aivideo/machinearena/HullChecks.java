package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

/** World-free checks of the same volume, time and orientation used by the spectator. */
final class HullChecks {
    private HullChecks() {}

    static void run() {
        for (Machine a : ROSTER) {
            for (Machine b : ROSTER) {
                headOn(a, b);
                if (a == HAMMER) elevated(b);
            }
        }
        projection();
        intermediatePose();
        rotatingEdge();
        for (boolean reverse : new boolean[] {false, true}) {
            stackedHammers(reverse);
            railPin(reverse);
        }
    }

    private static Movement place(Duel.Fighter fighter, double x, double z, double vx, double vz) {
        Movement m = fighter.motion;
        m.x = x;
        m.z = z;
        m.vx = vx;
        m.vz = vz;
        return m;
    }

    private static void headOn(Machine first, Machine second) {
        Duel d = new Duel(first, second, 15, Rules.REWORK);
        double contact = (first.depth + second.depth) * 0.5;
        Movement a = place(d.left, -contact * 0.5 - 0.5, 0, 1, 0);
        Movement b = place(d.right, contact * 0.5 + 0.5, 0, -1, 0);
        check(a.path != null && b.path != null, "Old envelope on a live rework pair");
        BodyContact.advance(a, b, 0, 0, true);
        int touch = a.path.touch;
        check(touch > 0 && b.path.touch == touch && close(a.path.time(touch), 0.5), "Wrong first contact");
        check(close(b.path.x(touch) - a.path.x(touch), contact), "Front blocks did not meet");
        check(a.vx < 0 && b.vx > 0 && close(b.x - a.x, contact + 1), "Lost the outgoing half-step");
    }

    private static void elevated(Machine other) {
        double base = (HAMMER.depth + other.depth) * 0.5;
        double above = other == HAMMER || other == LASER || other == CENTRIFUGE ? base - 1 : base;
        check(close(MachineHull.contact(HAMMER, other, 0.999), base), "Left the floor row too soon");
        check(close(MachineHull.contact(HAMMER, other, 1), above)
            && close(MachineHull.contact(other, HAMMER, -1.65), above), "Wrong elevated row");
    }

    private static void projection() {
        Footprint cutter = new Footprint(CUTTER);
        cutter.faceZ = 1;
        check(close(AttackShape.distance(cutter, 4, 1), 0.5), "Invisible cutter corner");
        check(AttackShape.distance(cutter, -4, 1) == 0, "Cutter controller side mirrored");
        check(AttackShape.line(cutter, 4, 2, 4, 1, 0.1) < 0, "Beam struck empty air");
        check(AttackShape.line(cutter, -4, 2, -4, 1, 0.1) >= 0, "Beam missed the frame");
        Footprint arc = new Footprint(ARC);
        arc.faceZ = 1;
        check(close(AttackShape.distance(arc, 2, 9), 0.5), "Filled the gap between the furnace uprights");
        check(AttackShape.distance(arc, 0, 9) == 0, "Missing front pillar");
        Footprint hammer = new Footprint(HAMMER);
        hammer.faceZ = 1;
        check(AttackShape.line(hammer, 2.4, 3.2, 2.4, 2.3, 0.4) < 0, "Square-padded projectile");
    }

    private static void intermediatePose() {
        Duel d = new Duel(CUTTER, ARC, 15, Rules.REWORK, TrialCourse.Mode.EXCHANGE);
        Movement a = place(d.left, -6, 0, 1, 0);
        Movement b = place(d.right, 6, 0, -1, 0);
        d.tick = 0;
        BodyContact.advance(a, b, 0, 0, true);
        check(AttackShape.sweep(a, -4, 0, -4, 0, 0.02) > 0, "Skipped an in-tick collision");
        FighterFrame gold = new FighterFrame(), blue = new FighterFrame();
        gold.capture(d, d.left, 0, 0);
        blue.capture(d, d.right, 0, 0);
        FighterFrame.decode(FighterFrame.encode(gold, blue), gold, blue);
        check(gold.path != null && blue.path != null, "Missing contact on a non-hydraulic pair");
        double t = gold.path.displayTime(0.5, 1);
        check(close(blue.path.sample(t, ContactPath.X) - gold.path.sample(t, ContactPath.X), 11),
            "Spectator missed the contact pose");
        BodyContact.settle(a, b);
        check(a.path.touch < 0 && b.path.touch < 0 && a.path.count == 2, "Replayed the final collision");
    }

    private static void rotatingEdge() {
        Duel d = new Duel(CUTTER, LASER, 42, Rules.REWORK);
        double angle = Math.atan2(-4.5, -1.5);
        double first = angle - 0.09, last = angle + 0.09;
        double x = d.radius - Math.hypot(4.5, 1.5) + 0.006;
        Movement a = place(d.left, x, 0, 0, 0);
        Movement b = place(d.right, x + 8 * Math.cos(first), 8 * Math.sin(first),
            8 * (Math.cos(last) - Math.cos(first)), 8 * (Math.sin(last) - Math.sin(first)));
        double edge = d.radius * d.radius;
        check(a.kind.hull.outerSquared(x, 0, Math.cos(first), Math.sin(first)) < edge
            && a.kind.hull.outerSquared(x, 0, Math.cos(last), Math.sin(last)) < edge,
            "Expected an intermediate corner strike, not an endpoint");
        double hit = ArenaRail.hit(a, b, 1);
        check(hit > 0 && hit < 0.5, "Rotation alone missed the rail");
        BodyContact.advance(a, b, 0, 0, false);
        check(a.x < x && ArenaRail.excess(a) < 1e-6 && b.x - b.prevX > 0.9,
            "A turning casing crossed the rail or pinned its opponent");
    }

    private static void railPin(boolean reverse) {
        Duel d = new Duel(reverse ? ARC : CUTTER, reverse ? CUTTER : ARC, 15, Rules.REWORK, TrialCourse.Mode.BOUNCE);
        int side = reverse ? -1 : 1;
        double x = side * (-Math.sqrt(d.radius * d.radius - 4.5 * 4.5) + 1.5);
        Movement cutter = place(reverse ? d.right : d.left, x, 0, side * CUTTER.speed, 0);
        Movement furnace = place(reverse ? d.left : d.right, x + side * 11, 0, side * ARC.speed, 0);
        BodyContact.advance(d.left.motion, d.right.motion, 0, 0, true);
        check((furnace.x - furnace.prevX) * side > 0.28, "Pin consumed the retreating furnace's step");
        check(Math.abs(cutter.z) > 0.4 && close(Math.hypot(cutter.vx, cutter.vz), CUTTER.speed),
            "No tangential exit between the furnace and the wall");
        check(ArenaRail.excess(cutter) < 1e-6 && cutter.path.count < 8, "Repeated zero-time rail contact");
    }

    private static void stackedHammers(boolean reverse) {
        Duel d = new Duel(HAMMER, HAMMER, 42, Rules.REWORK);
        Movement a = place(reverse ? d.right : d.left, -2.25, 0, 0, 0);
        Movement b = place(reverse ? d.left : d.right, 2.25, 0, 0, 0);
        a.height = 1.65;
        b.height = 0.65;
        double lower = 0.8686130687476369;
        if (reverse) BodyContact.advance(b, a, lower, 1.5, false);
        else BodyContact.advance(a, b, 1.5, lower, false);
        check(close(a.height - b.height, 1) && close(MachineHull.contact(a, b), 4), "Lost support to rounding");
        a.vx = -0.5;
        b.vx = 0.5;
        BodyContact.advance(a, b, 1.6, lower, false);
        check(a.height - b.height < 1 && b.x - a.x > 5 && !a.path.supported,
            "Did not resume falling on leaving the support");
    }

    private static boolean close(double a, double b) { return Math.abs(a - b) < 1e-7; }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
