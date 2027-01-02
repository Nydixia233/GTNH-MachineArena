package cn.aivideo.machinearena;

import java.util.SplittableRandom;

import static cn.aivideo.machinearena.Machine.*;

/** Shared REWORK motor. The heading survives attacks; only a physical contact, an
 * explicit maneuver or a bounded turn can replace it. Facing belongs to BodyContact. */
final class Cruise {
    private static final int HOLD = 6;
    private static final int COAST = 3;
    private final Duel.Fighter self;
    private final Duel.Fighter enemy;
    private final Movement body;
    private final Observation seen;
    private final HydraulicDrive ram;
    private final RouteForecast route;
    private final double speed;
    private double hx, hz;
    private int turn, reviewAt, coastUntil;
    private int fullAt = -1;
    double dx, dz;

    static void install(Duel.Fighter left, Duel.Fighter right, long seed) {
        // Keep the 27 comparison headings for hammer/laser and cutter/arc. An
        // exchanged pair draws the same directions in its own spawn frame.
        SplittableRandom headings = new SplittableRandom(seed);
        boolean leftFirst = left.kind.kit.melee() == right.kind.kit.melee()
            ? left.kind.ordinal() <= right.kind.ordinal() : left.kind.kit.melee();
        double first = headings.nextDouble(), second = headings.nextDouble();
        left.motion.cruise = new Cruise(left, right, leftFirst ? first : second);
        right.motion.cruise = new Cruise(right, left, leftFirst ? second : first);
    }

    private Cruise(Duel.Fighter self, Duel.Fighter enemy, double fraction) {
        this.self = self;
        this.enemy = enemy;
        body = self.motion;
        seen = body.pilot.rival;
        speed = speed(body.kind);
        ram = body.kind == HAMMER ? new HydraulicDrive(self, enemy) : null;
        route = new RouteForecast(self, enemy, speed);
        double angle = fraction * 2 * Math.PI;
        hx = self.direction * StrictMath.cos(angle);
        hz = StrictMath.sin(angle);
        dx = body.vx = speed * hx;
        dz = body.vz = speed * hz;
        reviewAt = HOLD;
    }

    static double speed(Machine kind) {
        switch (kind) {
            case HAMMER: case LASER: return Ricochet.speed(kind);
            case CUTTER: return 0.55;
            case MIXER: return 0.45;
            case WIRE: return 0.39;
            case ARC: return 0.16;
            default: return kind.speed;
        }
    }

    static int degrees(Machine kind) {
        switch (kind) {
            case ARC: return 4;
            case WIRE: return 3;
            case HAMMER: return 2;
            case CUTTER: return 9;
            case CENTRIFUGE: return 7;
            default: return 5;
        }
    }

    void prepare(int tick, double clearance) {
        // A replay, a deflection or the last step of a paid move may have
        // changed the motor since the previous plan. Recoil is stored separately.
        double length = Math.sqrt(Movement.square(body.vx, body.vz));
        if (length > 1e-8) {
            hx = body.vx / length;
            hz = body.vz / length;
        }
        if (ram != null) ram.prepare(tick, clearance);
        if (self.energy() < Duel.MAX_EU) fullAt = -1;
        else if (fullAt < 0) fullAt = tick;
    }

    int techniqueCooldown(int tick) {
        return ram == null ? self.kit.technique.remaining(tick) : ram.cooldown(tick);
    }

    boolean canIntercept(int tick, double gap) {
        boolean exposed = seen.charging(body.kind.tactic.reaction);
        return exposed || seen.energy < 90 || gap > 12 || tick > Duel.OVERCLOCK;
    }

    // Called on the common observation before either player starts an attack.
    boolean opening(double gap) {
        if (body.hydraulicPhase != 0) return false;
        if (self.hp * 10 <= body.kind.health || seen.stun > 1) return true;
        double approach = (body.vx - seen.vx) * body.faceX + (body.vz - seen.vz) * body.faceZ;
        switch (body.kind) {
            case MIXER:
                return gap - approach * self.kind.kit.windup <= 6.8 && body.guard == 0;
            case CUTTER:
                return gap - approach * 8 <= self.kind.kit.reach(1);
            case HAMMER:
                return seen.charging(body.kind.tactic.reaction) || gap < 6 || approach > 0;
            case CRYO:
                return gap < 10 || approach > 0;
            default:
                return seen.dodge <= 2;
        }
    }

    Pilot.Order laserOpening(int tick) {
        if (!enemy.kind.kit.melee()) return Pilot.Order.SPECIAL;
        double gap = Math.hypot(body.x - enemy.motion.x, body.z - enemy.motion.z) - route.trim;
        double approach = (dx - seen.vx) * body.faceX + (dz - seen.vz) * body.faceZ;
        if (gap - Math.max(0, approach) * 12 < enemy.kind.kit.reach + 2.0 && seen.stun < 5
                && (fullAt < 0 || tick - fullAt < 36)) {
            return gap <= self.kit.basicReach() ? Pilot.Order.BASIC : Pilot.Order.REPOSITION;
        }
        return Pilot.Order.SPECIAL;
    }

    void steer(int tick, double gap) {
        boolean locked = body.guard > 0 || body.dodge > 0 || body.hydraulicPhase > 0
            || self.casting == Duel.SPECIAL || self.bound > 0;
        if (locked || tick < coastUntil) {
            turn = 0;
        } else if (tick >= reviewAt || needsReview(tick)) {
            turn = route.choose(tick, gap, hx, hz, turn);
            reviewAt = tick + HOLD;
        }
        double x = hx * route.cos(turn) - hz * route.sin(turn);
        hz = hx * route.sin(turn) + hz * route.cos(turn);
        hx = x;
        double pace = speed;
        if (body.kind == CUTTER && self.kit.boost > 0) pace *= 1.35;
        if (self.chill > 0) pace *= Pilot.CHILLED;
        if (self.bound > 0) pace *= 0.76;
        if (self.casting == Duel.SPECIAL && !body.ricochet) pace *= body.kind == LASER ? 0.18 : 0.44;
        dx = hx * pace;
        dz = hz * pace;
    }

    private boolean needsReview(int tick) {
        if (tick < HOLD) return false;
        if (seen.casting == Duel.SPECIAL && seen.castAge == self.kind.tactic.reaction) return true;
        if (self.kit.lastFired == tick - 1 && (body.kind == CENTRIFUGE || body.kind == LASER)) return true;
        for (Projectile p : enemy.shots) {
            if (p.part > 0 && !p.intercepted && tick - p.visibleAt() == self.kind.tactic.reaction) return true;
        }
        return false;
    }

    void finish(int tick) {
        if (ram != null) ram.finishTick();
        boolean bounce = body.path.deflected;
        boolean maneuver = self.kit.maneuver.active(tick);
        if (bounce || body.hydraulicPhase == 7 || body.dodge > 0 || maneuver) {
            turn = 0;
            reviewAt = tick + 1;
        }
        if (bounce) {
            coastUntil = tick + 1 + COAST;
            body.dodge = 0;
            if (maneuver) self.kit.maneuver.stopIfDue(body, tick, true);
        }
    }
}
