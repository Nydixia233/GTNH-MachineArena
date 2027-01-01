package cn.aivideo.machinearena;

import java.util.SplittableRandom;

import static cn.aivideo.machinearena.Movement.square;

public final class Ricochet {
    // Change the wait after firing. The eight-tick wind-up and skill recovery use the original loadout.
    public static final int BASIC_INTERVAL = 21;
    // The intercepting pair also scales damage. Other rework opponents use the original loadout.
    static final int HAMMER_POWER = 40;
    static final double HAMMER_REACH = 5.6;

    public static boolean applies(Machine first, Machine second, Rules rules) {
        return rules == Rules.REWORK && (first == Machine.HAMMER && second == Machine.LASER
            || first == Machine.LASER && second == Machine.HAMMER);
    }

    public static double multiplier(int tick) {
        // Preserve the full first minute. Reach the existing 7x ceiling after five seconds.
        double elapsed = Math.max(0, tick - Duel.OVERCLOCK);
        return 1.0 + Math.min(6.0, elapsed * 6.0 / (20.0 * 5.0));
    }

    public static double scale(Loadout source, boolean basic) {
        if (source == Loadout.HAMMER) return basic ? 0.525 : 0.72;
        return basic ? 0.58 : 0.65;
    }

    static double speed(Machine kind) {
        return kind.speed * 1.35;
    }

    static void launch(Duel.Fighter a, Duel.Fighter b, long seed) {
        SplittableRandom headings = new SplittableRandom(seed);
        start(a.kind == Machine.HAMMER ? a : b, headings.nextDouble());
        start(a.kind == Machine.LASER ? a : b, headings.nextDouble());
    }

    private static void start(Duel.Fighter fighter, double turn) {
        Movement m = fighter.motion;
        double angle = turn * 2 * Math.PI;
        m.vx = fighter.direction * speed(m.kind) * StrictMath.cos(angle);
        m.vz = speed(m.kind) * StrictMath.sin(angle);
        m.ricochet = true;
        fighter.kit.clash = new Clash(fighter);
        m.path = new ContactPath();
        m.evadeIn = 0;
    }

    // The pair continuously faces along its line of centres. Both front rows contain the
    // middle three blocks. Above the laser's one-block plinth its first occupied face
    // is one block farther back. The two missing front corners never lead this contact.
    static final double BASE = (Machine.HAMMER.depth + Machine.LASER.depth) * 0.5;
    static final double PLINTH = 1.0;
    static final double UPPER = BASE - 1.0;
    private static final double FALL = Machine.HAMMER.lift(Duel.SPECIAL, 1);
    private static final double EPS = 1e-10;
    private static final double SLIDE_NORMAL = 0.2;

    static void advance(Movement hammer, Movement laser, double targetLift) {
        boolean wasSupported = hammer.path.supported;
        begin(hammer);
        begin(laser);
        double start = hammer.height;
        double end = Math.max(targetLift, start - FALL);
        double from = 0;
        double elevation = start;
        if ((start < PLINTH) != (end < PLINTH)) {
            from = (PLINTH - start) / (end - start);
            travel(hammer, laser, 0, from, start, PLINTH, false);
            elevation = PLINTH;
            // A descending foot may touch the top of the plinth before the two front faces meet.
            boolean landing = end < PLINTH && square(hammer.x - laser.x, hammer.z - laser.z) < BASE * BASE;
            boolean touchdown = landing && !wasSupported;
            corner(hammer, laser, from, PLINTH, touchdown);
            if (touchdown) separate(hammer, laser, false, true);
            hammer.path.supported = landing;
        }
        hammer.height = travel(hammer, laser, from, 1, elevation, end, hammer.path.supported);
        MotionState.faceAndSeparate(hammer, laser, hammer.height < PLINTH ? BASE : UPPER);
        corner(hammer, laser, 1, hammer.height, false);
    }

    // The pair is stationary during the result screen. Finish any interrupted vertical motion.
    static void settle(Movement hammer, Movement laser) {
        begin(hammer);
        begin(laser);
        double distance2 = square(hammer.x - laser.x, hammer.z - laser.z);
        double rest = distance2 < BASE * BASE && hammer.height >= PLINTH ? PLINTH : 0;
        hammer.height = Math.max(rest, hammer.height - FALL);
        corner(hammer, laser, 1, hammer.height, false);
    }

    private static void begin(Movement m) {
        m.rememberPose();
        m.kickX = m.kickZ = 0;
        m.path.begin(m);
    }

    private static void corner(Movement a, Movement b, double time, double elevation, boolean contact) {
        a.path.add(time, a.x, a.z, elevation, contact);
        b.path.add(time, b.x, b.z, 0, contact);
    }

    // The cutter and furnace use their existing safety radii, not the hammer's two contact levels.
    static void advanceFlat(Movement a, Movement b, double clearance) {
        advanceWithImpulse(a);
        advanceWithImpulse(b);
        travel(a, b, 0, 1, 0, 0, false, clearance);
        MotionState.faceAndSeparate(a, b, clearance);
        corner(a, b, 1, 0, false);
        recoverDrive(a);
        recoverDrive(b);
    }

    private static void advanceWithImpulse(Movement m) {
        m.rememberPose();
        m.path.begin(m);
        m.vx += m.kickX;
        m.vz += m.kickZ;
    }

    private static void recoverDrive(Movement m) {
        if (m.path.deflected) {
            m.kickX = m.kickZ = 0;
        } else {
            m.vx -= m.kickX;
            m.vz -= m.kickZ;
            m.kickX *= MotionState.DRAG;
            m.kickZ *= MotionState.DRAG;
        }
    }

    // Resolve the earliest event, then spend the remaining fraction of this tick on the new course.
    private static double travel(Movement a, Movement b, double from, double to, double y0, double y1,
                                 boolean supported) {
        double contact = y0 < PLINTH || y1 < PLINTH && !supported ? BASE : UPPER;
        return travel(a, b, from, to, y0, y1, supported, contact);
    }

    private static double travel(Movement a, Movement b, double from, double to, double y0, double y1,
                                 boolean supported, double contact) {
        if (from >= to) return y0;
        boolean sliding = supported;
        double clock = from;
        boolean rising = y0 < PLINTH && y1 == PLINTH;
        double slope = (y1 - y0) / (to - from);
        double height = y0;
        for (int i = 0; clock < to && i < 20; i++) {
            double remaining = to - clock;
            double wallA = wall(a, remaining), wallB = wall(b, remaining);
            double hit = meeting(a, b, contact);
            // At the upward edge the two bases have already ceased to share a layer.
            if (rising && hit >= remaining - EPS) hit = Double.POSITIVE_INFINITY;
            double exit = supported ? clearPlinth(a, b) : Double.POSITIVE_INFINITY;
            double step = Math.min(remaining, Math.min(hit, Math.min(exit, Math.min(wallA, wallB))));
            a.x += step * a.vx;
            a.z += step * a.vz;
            b.x += step * b.vx;
            b.z += step * b.vz;
            clock = step == remaining ? to : Math.min(to, clock + step);
            if (!supported) height += step * slope;
            if (exit <= step) {
                // Both feet now clear. Resume the descent at its original vertical speed.
                supported = false;
                a.path.supported = false;
                contact = BASE;
            }
            boolean pair = hit <= step + EPS;
            if (!pair && wallA > step && wallB > step && exit > step) break;
            boolean repeated = a.path.touch >= 0;
            corner(a, b, clock, height, pair);
            if (wallA <= step + EPS) rail(a);
            if (wallB <= step + EPS) rail(b);
            if (pair || supported) separate(a, b, pair && repeated, supported);
        }
        if (to - clock > EPS) throw new AssertionError("Unresolved contact at " + clock);
        return sliding ? Math.max(y1, height) : y1;
    }

    private static double clearPlinth(Movement a, Movement b) {
        double x = b.x - a.x, z = b.z - a.z;
        double dx = b.vx - a.vx, dz = b.vz - a.vz;
        double speed2 = square(dx, dz);
        if (speed2 == 0) return Double.POSITIVE_INFINITY;
        double along = x * dx + z * dz;
        double inside = Math.max(0, BASE * BASE - square(x, z));
        return (Math.sqrt(along * along + speed2 * inside) - along) / speed2;
    }

    private static void separate(Movement a, Movement b, boolean trapped, boolean landing) {
        double dx = b.x - a.x, dz = b.z - a.z;
        if (a.vx * dx + a.vz * dz > 0) reflect(a, dx, dz);
        if (b.vx * dx + b.vz * dz < 0) reflect(b, dx, dz);
        if (landing) {
            // A vertical hit between parallel runners needs an outward component to slide off.
            leavePlinth(a, -dx, -dz);
            leavePlinth(b, dx, dz);
        }
        freeAtRail(a, b, trapped, landing);
        freeAtRail(b, a, trapped, landing);
    }

    private static void leavePlinth(Movement m, double dx, double dz) {
        double speed = Math.hypot(m.vx, m.vz);
        double distance = Math.hypot(dx, dz);
        double nx = dx / distance, nz = dz / distance;
        if (m.vx * nx + m.vz * nz >= SLIDE_NORMAL * speed) return;
        slide(m, nx, nz, SLIDE_NORMAL, nx * m.vz - nz * m.vx);
    }

    private static void slide(Movement m, double nx, double nz, double normal, double side) {
        double tangent = Math.copySign(Math.sqrt(1 - normal * normal), side);
        double speed = Math.hypot(m.vx, m.vz);
        m.vx = speed * (normal * nx - tangent * nz);
        m.vz = speed * (normal * nz + tangent * nx);
        m.path.deflected = true;
    }

    // A body pinned between its rival and the rail must leave both constraints at once.
    // Slide along the freer tangent, with a small inward component to clear the round rail.
    private static void freeAtRail(Movement pinned, Movement other, boolean trapped, boolean landing) {
        if (pinned.vx * pinned.x + pinned.vz * pinned.z < 0) return;
        double radius = Math.hypot(pinned.x, pinned.z);
        if (radius < pinned.limit - EPS && (!trapped || wall(pinned, 1) > 1)) return;
        double nx = pinned.x / radius, nz = pinned.z / radius;
        double dx = pinned.x - other.x, dz = pinned.z - other.z;
        double side = nx * dz - nz * dx;
        if (Math.abs(side) < EPS) side = nx * pinned.vz - nz * pinned.vx;
        if (Math.abs(side) < EPS) side = pinned.spawnSide;
        slide(pinned, nx, nz, -SLIDE_NORMAL, side);
        double distance = Math.hypot(dx, dz);
        double speed = Math.hypot(other.vx, other.vz);
        double minimum = landing ? SLIDE_NORMAL * speed : 0;
        if ((pinned.vx - other.vx) * dx + (pinned.vz - other.vz) * dz < minimum * distance) {
            double scale = speed / distance;
            other.vx = -dx * scale;
            other.vz = -dz * scale;
            other.path.deflected = true;
        }
    }

    private static double wall(Movement m, double remaining) {
        double r2 = m.limit * m.limit;
        if (square(m.x + m.vx * remaining, m.z + m.vz * remaining) < r2) return Double.POSITIVE_INFINITY;
        double speed2 = square(m.vx, m.vz);
        if (speed2 == 0) return Double.POSITIVE_INFINITY;
        double along = m.x * m.vx + m.z * m.vz;
        double inside = Math.max(0, r2 - square(m.x, m.z));
        return Math.min(remaining, (Math.sqrt(along * along + speed2 * inside) - along) / speed2);
    }

    private static double meeting(Movement a, Movement b, double distance) {
        double x = b.x - a.x, z = b.z - a.z;
        double outside = Math.max(0, square(x, z) - distance * distance);
        double dx = b.vx - a.vx, dz = b.vz - a.vz;
        double along = x * dx + z * dz;
        if (along >= 0) return Double.POSITIVE_INFINITY;
        double disc = along * along - square(dx, dz) * outside;
        if (disc <= 0) return Double.POSITIVE_INFINITY;
        return outside / (Math.sqrt(disc) - along);
    }

    private static void rail(Movement m) {
        reflect(m, m.x, m.z);
        double speed = Math.hypot(m.vx, m.vz);
        double nx = m.x / m.limit, nz = m.z / m.limit;
        double inward = Math.sin(Math.toRadians(55));
        if (m.vx * nx + m.vz * nz > -inward * speed) {
            double tangent = Math.copySign(Math.cos(Math.toRadians(55)), m.vz * nx - m.vx * nz);
            m.vx = speed * (-inward * nx - tangent * nz);
            m.vz = speed * (-inward * nz + tangent * nx);
        }
    }

    private static void reflect(Movement m, double nx, double nz) {
        m.path.deflected = true;
        double scale = 2 * (m.vx * nx + m.vz * nz) / square(nx, nz);
        m.vx -= scale * nx;
        m.vz -= scale * nz;
    }
}
