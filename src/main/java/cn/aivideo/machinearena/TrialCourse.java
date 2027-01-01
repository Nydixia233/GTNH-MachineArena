package cn.aivideo.machinearena;

import java.util.SplittableRandom;

import static cn.aivideo.machinearena.Machine.*;

/** Opt-in B/D comparison. One course per fighter; attack rules and damage rolls stay with the duel. */
final class TrialCourse {
    enum Mode { BOUNCE, EXCHANGE }

    private static final int FORECAST = 12;
    private static final int TURN = 4;
    private static final int HOLD = 16;
    private final Mode mode;
    private final Movement body;
    private double speed;
    private double x, z;
    private double radians;
    private int remaining;
    private int turnAfter;
    private int chooseAt = -1;
    private int lastBounce = -100;
    private int noOpening;

    static boolean supports(Machine a, Machine b) {
        return Ricochet.applies(a, b, Rules.REWORK)
            || a == CUTTER && b == ARC || a == ARC && b == CUTTER;
    }

    static void install(Duel duel, long seed, Mode mode) {
        Duel.Fighter a = duel.left, b = duel.right;
        if (duel.rules != Rules.REWORK || !supports(a.kind, b.kind)) {
            throw new IllegalArgumentException("Course trials require hammer/laser or cutter/arc");
        }
        SplittableRandom headings = new SplittableRandom(seed);
        // Draw by role, not by side. Swapping sides mirrors the initial x component.
        boolean meleeLeft = a.kind == HAMMER || a.kind == CUTTER;
        attach(meleeLeft ? a : b, mode, headings.nextDouble());
        attach(meleeLeft ? b : a, mode, headings.nextDouble());
    }

    private static void attach(Duel.Fighter fighter, Mode mode, double turn) {
        Movement m = fighter.motion;
        if (!m.ricochet) {
            double angle = turn * 2 * Math.PI;
            m.vx = fighter.direction * m.kind.speed * StrictMath.cos(angle);
            m.vz = m.kind.speed * StrictMath.sin(angle);
        }
        m.course = new TrialCourse(m, mode);
    }

    private TrialCourse(Movement body, Mode mode) {
        this.mode = mode;
        this.body = body;
        speed = Math.hypot(body.vx, body.vz);
        x = body.vx;
        z = body.vz;
    }

    // Both positions and observations are still from the last completed tick.
    void steer(Duel.Fighter self, Duel.Fighter enemy, int tick) {
        boolean blocked = self.stun > 0 || self.bound > 0 || self.casting == Duel.SPECIAL
            || body.hydraulicPhase > 0 || body.guard > 0 || body.dodge > 0 || self.kit.maneuver.active(tick);
        boolean free = !blocked && tick >= turnAfter;
        noOpening = free && self.recoveryLeft() == 0 && self.casting == Duel.NONE && !self.canStart()
            ? noOpening + 1 : 0;
        if (blocked) {
            remaining = 0;
            chooseAt = -1;
        } else if (free && (mode == Mode.BOUNCE ? tick == chooseAt : exchange(self, enemy, tick))) {
            choose(self, enemy, tick);
        }
        if (remaining > 0) {
            double c = StrictMath.cos(radians), s = StrictMath.sin(radians);
            double oldX = x;
            x = c * x - s * z;
            z = s * oldX + c * z;
            remaining--;
        }
        if (body.ricochet && body.hydraulicPhase != 7) {
            body.vx = x;
            body.vz = z;
        }
    }

    private boolean exchange(Duel.Fighter self, Duel.Fighter enemy, int tick) {
        if (noOpening >= 60) {
            noOpening = 0;
            return true;
        }
        Observation seen = body.pilot.rival;
        int reaction = body.kind.tactic.reaction;
        if (enemy.kind == ARC) {
            // All three storm sites belong to one cast. Only the first telegraph opens a turn.
            for (Projectile p : enemy.shots) {
                if (p.shape == AttackShape.STORM && p.part == 1 && tick - p.fired == reaction) return true;
            }
        } else if (seen.casting == Duel.SPECIAL && seen.castAge == reaction) return true;
        if (body.kind == HAMMER && seen.casting == Duel.NORMAL && seen.basicAge == reaction) return true;
        return self.kit.lastFired == tick - 1;
    }

    private void choose(Duel.Fighter self, Duel.Fighter enemy, int tick) {
        double angle = Math.toRadians(mode == Mode.BOUNCE ? 20 : 24);
        double best = score(self, enemy, tick, x, z) + 0.12;
        double selected = 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            double c = StrictMath.cos(angle), s = StrictMath.sin(angle) * sign;
            double value = score(self, enemy, tick, x * c - z * s, z * c + x * s);
            if (value > best) {
                best = value;
                selected = angle * sign;
            }
        }
        if (selected == 0) return;
        remaining = Math.max(1, (int) Math.round(TURN / body.tuning.turn));
        radians = selected / remaining;
        turnAfter = tick + remaining + HOLD;
    }

    // A boosted third stroke is already using both feed marks for its lunge.
    boolean committedBlade(Duel.Fighter self) {
        for (Projectile p : self.shots) {
            if (p.shape == AttackShape.SWEEP && p.finished < 0 && Math.abs(p.variant) == 2) return true;
        }
        return false;
    }

    boolean canFinishCut(Duel.Fighter enemy, Projectile site, int delay, double sx, double sz) {
        MotionState blade = new MotionState(body.kind, body.limit);
        blade.reset(body, body.vx, body.vz);
        Observation seen = body.pilot.rival;
        double minDistance = MachineHull.contact(body, enemy.motion);
        int end = Maneuver.CUT_LEAD + Maneuver.TRAVEL;
        for (int n = 0; n < Math.max(delay, end); n++) {
            boolean travel = n >= Maneuver.CUT_LEAD && n < end;
            double stepX = n >= end ? x : travel ? sx / Maneuver.TRAVEL : 0;
            double stepZ = n >= end ? z : travel ? sz / Maneuver.TRAVEL : 0;
            blade.x += stepX + blade.kickX;
            blade.z += stepZ + blade.kickZ;
            blade.kickX *= MotionState.DRAG;
            blade.kickZ *= MotionState.DRAG;
            double rx = enemy.motion.x + (n + 1) * seen.vx - blade.x;
            double rz = enemy.motion.z + (n + 1) * seen.vz - blade.z;
            double distance = Math.hypot(rx, rz);
            if (distance < minDistance) return false;
            blade.faceX = rx / distance;
            blade.faceZ = rz / distance;
            if (ArenaRail.excess(blade) > 0) return false;
            if (n + 1 == delay && AttackShape.distance(blade, site.atX(site.duration),
                    site.atZ(site.duration)) <= site.radius) return false;
        }
        return true;
    }

    private double score(Duel.Fighter self, Duel.Fighter enemy, int tick, double dx, double dz) {
        Observation seen = body.pilot.rival;
        double px = body.x + FORECAST * dx, pz = body.z + FORECAST * dz;
        double radius = Math.hypot(px, pz);
        double ex = enemy.motion.x + FORECAST * seen.vx;
        double ez = enemy.motion.z + FORECAST * seen.vz;
        double distance = Math.hypot(px - ex, pz - ez);
        double safety = -2 * Math.max(0, radius - body.limit);
        switch (body.kind) {
            case HAMMER:
                return safety - distance;
            case LASER:
                return safety + Math.min(distance, 26) - 0.18 * radius;
            case ARC:
                return safety - radius;
            case CUTTER:
                double reach = body.kind.bodyRadius + enemy.kind.bodyRadius + 0.55 + self.kit.basicReach();
                double across = Math.abs(dx * body.faceZ - dz * body.faceX);
                double clearance = 0;
                for (Projectile p : enemy.shots) {
                    if (p.shape != AttackShape.STORM || p.finished >= 0 || p.fired >= tick) continue;
                    double time = p.fired + p.duration - tick + 1;
                    double margin = Math.hypot(body.x + dx * time - p.atX(p.duration),
                        body.z + dz * time - p.atZ(p.duration)) - p.radius - body.kind.bodyRadius;
                    clearance += Math.min(0, margin);
                }
                return safety - Math.abs(distance - reach) + 2 * across + 3 * clearance;
            default:
                throw new AssertionError(body.kind);
        }
    }

    void tune(double factor) {
        speed *= factor;
        x *= factor;
        z *= factor;
    }

    double vx() { return x; }
    double vz() { return z; }

    void finish(Duel.Fighter self, int tick) {
        boolean paid = self.kit.maneuver.active(tick) || body.dodge > 0 || body.hydraulicPhase != 0;
        if (paid || body.path.deflected || self.stun > 0) remaining = 0;
        if (body.path.deflected || body.hydraulicPhase == 7) {
            double length = Math.hypot(body.vx, body.vz);
            if (length > 1e-9) {
                x = speed * body.vx / length;
                z = speed * body.vz / length;
            }
        }
        if (!body.path.deflected) return;
        // Three free separation ticks. A sustained scrape cannot grant a series of adjustments.
        chooseAt = !paid && tick - lastBounce > TURN ? tick + 4 : -1;
        lastBounce = tick;
        if (self.kit.maneuver.active(tick)) self.kit.maneuver.stopIfDue(body, tick, true);
        body.dodge = 0;
    }
}
