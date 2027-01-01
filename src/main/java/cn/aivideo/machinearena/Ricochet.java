package cn.aivideo.machinearena;

import java.util.SplittableRandom;

import static cn.aivideo.machinearena.Movement.square;

public final class Ricochet {
    // Change the wait after firing. The eight-tick wind-up and skill recovery use the original loadout.
    public static final int BASIC_INTERVAL = 21;

    public static boolean applies(Machine first, Machine second, Rules rules) {
        return rules == Rules.REWORK && (first == Machine.HAMMER && second == Machine.LASER
            || first == Machine.LASER && second == Machine.HAMMER);
    }

    public static double multiplier(int tick) {
        return 1.0 + Math.min(6.0, Math.max(0, tick - Duel.OVERCLOCK) / 20.0);
    }

    public static double scale(Loadout source, boolean basic) {
        if (source == Loadout.HAMMER) return basic ? 0.65 : 0.72;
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
        m.evadeIn = 0;
    }

    static void advance(Movement a, Movement b) {
        save(a);
        save(b);
        double remaining = 1;
        double contact = a.kind.bodyRadius + b.kind.bodyRadius + 0.55;
        for (int i = 0; remaining > 1e-12 && i < 20; i++) {
            double wallA = wall(a, remaining), wallB = wall(b, remaining);
            double hit = meeting(a, b, contact, remaining);
            double step = Math.min(remaining, Math.min(hit, Math.min(wallA, wallB)));
            a.x += step * a.vx;
            a.z += step * a.vz;
            b.x += step * b.vx;
            b.z += step * b.vz;
            remaining -= step;
            if (wallA == step) rail(a);
            if (wallB == step) rail(b);
            if (hit == step) {
                double dx = b.x - a.x, dz = b.z - a.z;
                if (a.vx * dx + a.vz * dz > 0) reflect(a, dx, dz);
                if (b.vx * dx + b.vz * dz < 0) reflect(b, dx, dz);
            }
        }
        if (remaining > 1e-12) throw new AssertionError(remaining);
        MotionState.faceAndSeparate(a,b);
    }

    private static void save(Movement m) {
        m.rememberPose();
        m.kickX = m.kickZ = 0;
    }

    private static double wall(Movement m, double remaining) {
        double r2 = m.limit * m.limit;
        if (square(m.x + m.vx * remaining, m.z + m.vz * remaining) < r2) return Double.POSITIVE_INFINITY;
        double v2 = square(m.vx,m.vz);
        double p = m.x*m.vx + m.z*m.vz;
        double delta = Math.max(0, r2 - square(m.x,m.z));
        return Math.min(remaining, (Math.sqrt(p*p + v2*delta) - p) / v2);
    }

    private static double meeting(Movement a, Movement b, double distance, double remaining) {
        double x = b.x - a.x, z = b.z - a.z;
        double d = Math.max(0, square(x,z) - distance*distance);
        double dx = b.vx - a.vx, dz = b.vz - a.vz;
        double p = x*dx + z*dz;
        if (p >= 0) return Double.POSITIVE_INFINITY;
        double disc = p*p - square(dx,dz)*d;
        if (disc <= 0) return Double.POSITIVE_INFINITY;
        return d / (Math.sqrt(disc) - p);
    }

    private static void rail(Movement m) {
        reflect(m,m.x,m.z);
        double speed=Math.hypot(m.vx,m.vz), cost=Math.cos(Math.toRadians(55)), sint=Math.sin(Math.toRadians(55));
        double nx=m.x/m.limit,nz=m.z/m.limit;
        if ((m.vx*nx+m.vz*nz) > -sint*speed) {
            double sign=m.vz*nx-m.vx*nz<0 ? -1 : 1;
            m.vx=speed*(-sint*nx - sign*cost*nz);
            m.vz=speed*(-sint*nz + sign*cost*nx);
        }
    }
    private static void reflect(Movement m, double nx, double nz) {
        double scale = 2 * (m.vx * nx + m.vz * nz) / square(nx,nz);
        m.vx -= scale * nx;
        m.vz -= scale * nz;
    }
}
