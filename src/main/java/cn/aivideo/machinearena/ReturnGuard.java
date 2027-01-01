package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Movement.square;

/** A returning blade can meet a round before either weapon reaches a casing. */
final class ReturnGuard {
    private static final double EPS = 1e-9;
    private static final double REACH = 2;
    private static final int WINDOW = 4;

    private ReturnGuard() {}

    private static boolean round(Projectile p) {
        return p.part == Projectile.BASIC && p.finished < 0 && (p.shape == BOLT || p.shape == DISC_OUT);
    }

    // Estimate only the returning line visible now. This never changes the actual hit test.
    static boolean covered(Duel.Fighter self, Projectile incoming, int tick, int delay) {
        if (self.kind != Machine.CENTRIFUGE || !round(incoming)) return false;
        Movement body = self.motion;
        for (Projectile p : self.shots) {
            if (p.shape != DISC_BACK || p.finished >= 0 || p.part != 0) continue;
            int age = tick - p.fired + delay - 1;
            if (age <= p.duration - WINDOW || age > p.duration) continue;
            double dt = Math.max(0, delay - 1);
            double x = body.x + body.vx * dt, z = body.z + body.vz * dt;
            double weight = (age - 1) / p.duration;
            double dx = p.x + (x - p.x) * weight - incoming.atX(tick - incoming.fired + delay - 2);
            double dz = p.z + (z - p.z) * weight - incoming.atZ(tick - incoming.fired + delay - 2);
            if (square(dx, dz) <= square(p.radius + incoming.radius, 0)) return true;
        }
        return false;
    }

    static void resolve(Duel.Fighter owner, Duel.Fighter other, int tick) {
        if (owner.kind != Machine.CENTRIFUGE || (other.kind != Machine.ARC && other.kind != Machine.CENTRIFUGE)) return;
        // Select by contact time, not by insertion order. A spent plate can never block again.
        while (true) {
            Projectile blade = null, round = null;
            double first = Double.POSITIVE_INFINITY;
            for (Projectile disc : owner.shots) {
                int age = tick - disc.fired;
                if (disc.shape != DISC_BACK || disc.part != 0 || disc.finished >= 0 || age < 1
                        || age <= disc.duration - WINDOW || age > disc.duration) continue;
                for (Projectile shot : other.shots) {
                    if (!round(shot) || shot.fired >= tick || tick > shot.fired + shot.duration) continue;
                    double time = contact(disc, shot, owner.motion, other.motion, tick);
                    if (time < first) {
                        first = time;
                        blade = disc;
                        round = shot;
                    }
                }
            }
            if (blade == null) return;
            blade.finished = round.finished = tick;
            blade.evaded = round.evaded = false;
            blade.intercepted = round.intercepted = true;
            round.travel = tick - round.fired - 1 + first;
            owner.stats.resolve(blade);
            other.stats.resolve(round);
            owner.shotRevision++;
            other.shotRevision++;
            owner.signal(CombatEvent.Type.INTERCEPT, tick, 0, round.atX(round.travel), round.atZ(round.travel));
            if (round.shape == DISC_OUT) other.kit.recall(round, tick);
        }
    }

    static double contact(Projectile disc, Projectile shot, MotionState home, MotionState rival, int tick) {
        int age = tick - disc.fired;
        double bx = disc.x + (home.prevX - disc.x) * (age - 1) / disc.duration;
        double bz = disc.z + (home.prevZ - disc.z) * (age - 1) / disc.duration;
        double ex = disc.x + (home.x - disc.x) * age / disc.duration;
        double ez = disc.z + (home.z - disc.z) * age / disc.duration;
        int flight = tick - shot.fired;
        double x = shot.atX(flight - 1), z = shot.atZ(flight - 1);
        double u = shot.atX(flight), v = shot.atZ(flight);
        double radius = disc.radius + shot.radius;
        double hit = meet(bx - x, bz - z, ex - u, ez - v, radius);
        if (!Double.isFinite(hit)) return hit;
        // The blades may already overlap on entering the last two blocks of the shield zone.
        double w = disc.radius / radius;
        double ax = bx + (x - bx) * w - home.prevX, az = bz + (z - bz) * w - home.prevZ;
        double cx = ex + (u - ex) * w - home.x, cz = ez + (v - ez) * w - home.z;
        hit = Math.max(hit, nearHull(home, ax * home.prevFaceZ - az * home.prevFaceX,
            ax * home.prevFaceX + az * home.prevFaceZ, cx * home.faceZ - cz * home.faceX,
            cx * home.faceX + cz * home.faceZ));
        if (hit > 1 || square(bx - x + (ex - bx - u + x) * hit, bz - z + (ez - bz - v + z) * hit)
                > radius * radius + EPS) return Double.POSITIVE_INFINITY;
        double bodyHit = sweep(home, x, z, u, v, shot.radius);
        double counterHit = sweep(rival, bx, bz, ex, ez, disc.radius);
        if ((bodyHit >= 0 && bodyHit <= hit + EPS) || (counterHit >= 0 && counterHit <= hit + EPS)) {
            return Double.POSITIVE_INFINITY;
        }
        return hit;
    }

    private static double nearHull(MotionState body, double x, double z, double u, double v) {
        double w = body.kind.width * 0.5, d = body.kind.depth * 0.5;
        double across = Projectile.enter(x, z, u, v, w + REACH, d);
        double along = Projectile.enter(x, z, u, v, w, d + REACH);
        double first = Math.min(across < 0 ? Double.POSITIVE_INFINITY : across,
            along < 0 ? Double.POSITIVE_INFINITY : along);
        for (int i = -1; i <= 1; i += 2) {
            for (int j = -1; j <= 1; j += 2) {
                first = Math.min(first, meet(x - i * w, z - j * d, u - i * w, v - j * d, REACH));
            }
        }
        return first;
    }

    // Relative motion of two discs over the same tick. A visual crossing at two times is a miss.
    private static double meet(double x, double z, double u, double v, double radius) {
        double c = square(x, z) - radius * radius;
        if (c <= EPS) return 0;
        double dx = u - x, dz = v - z;
        double a = square(dx, dz), b = x * dx + z * dz;
        double determinant = b * b - a * c;
        if (a < EPS || b >= 0 || determinant < -EPS) return Double.POSITIVE_INFINITY;
        double t = c / (-b + Math.sqrt(Math.max(0, determinant)));
        return t <= 1 ? t : Double.POSITIVE_INFINITY;
    }
}
