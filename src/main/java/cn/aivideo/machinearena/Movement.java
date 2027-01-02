package cn.aivideo.machinearena;

import java.util.function.DoubleSupplier;

/** Horizontal arena coordinates. Both pilots plan before either position is committed. */
final class Movement extends MotionState {
    final Pilot pilot;
    final DoubleSupplier random;
    final int spawnSide;
    private final Rules rules;
    boolean ricochet;
    TrialCourse course;
    Cruise cruise;
    int hydraulicPhase;
    int dodge, evadeIn, guard;

    private int turnIn, reaction;
    private double goalX, goalZ, spacing, flank;
    private double evadeX, evadeZ;

    Movement(Machine kind, int side, double radius, DoubleSupplier random, Rules rules) {
        super(kind, radius - kind.bodyRadius - 0.45);
        spawnSide = side;
        this.rules = rules;
        this.random = random;
        prevX = x = -side * limit * 0.68;
        prevFaceX = faceX = side;
        evadeIn = 8 + (int) (random.getAsDouble() * 63);
        if (rules == Rules.REWORK) path = new ContactPath();
        pilot = rules == Rules.REWORK ? new Pilot(this) : null;
    }

    private void chooseCourse() {
        // Pick a waypoint anywhere in the disc, with a new preferred range and strafing side.
        double a, b;
        do {
            a = 2 * random.getAsDouble() - 1;
            b = 2 * random.getAsDouble() - 1;
        } while (a * a + b * b > 1);
        goalX = a * limit;
        goalZ = b * limit;
        double roll = random.getAsDouble();
        Tactic tactic = kind.tactic;
        spacing = rules == Rules.CLASSIC ? kind.reach * (0.39 + 0.42 * roll)
            : kind.reach * (tactic.near + (tactic.far - tactic.near) * roll);
        flank = random.getAsDouble() < 0.5 ? -1 : 1;
        turnIn = 23 + (int) (random.getAsDouble() * 37);
        if (rules != Rules.CLASSIC) {
            reaction = tactic.reaction + (int) (random.getAsDouble() * (tactic == Tactic.GUARD ? 3 : 2));
            if (tactic == Tactic.GUARD) {
                goalX *= 0.77;
                goalZ *= 0.77;
            }
        }
    }

    void steer(Duel.Fighter self, Duel.Fighter enemy, double gap, int tick) {
        if (evadeIn > 0) evadeIn--;
        if (dodge > 0) dodge--;
        if (guard > 0) guard--;
        if (self.kit != null) self.kit.maneuver.stopIfDue(this, tick, self.stun > 0 || self.bound > 0);
        if (self.net != null) {
            dodge = 0;
            vx = vz = kickX = kickZ = 0;
            if (pilot.coordinated) pilot.commit(self, enemy, tick, false);
            return;
        }
        if (self.stun > 0) {
            dodge = 0;
            vx = vz = 0;
            return;
        }
        if (pilot != null) {
            if (cruise != null) self.kit.technique.choose(self, tick, gap);
            if (self.kit.maneuver.active(tick)) {
                self.kit.maneuver.drive(this, tick);
                return;
            }
            pilot.steer(self, enemy, gap, tick);
            return;
        }
        if (--turnIn <= 0 || square(goalX - x, goalZ - z) < 3) chooseCourse();
        if (evadeIn == 0 && self.bound == 0 && self.casting != Duel.SPECIAL) {
            for (Projectile shot : enemy.shots) {
                if (tick - shot.fired >= reaction && shot.threatens(this, tick)) {
                    sidestep(shot);
                    break;
                }
            }
        }

        double dx = goalX - x, dz = goalZ - z;
        double scale = 1 / Math.max(1, Math.sqrt(square(dx, dz)));
        double pursue = Math.max(-1.16, Math.min(1.7, (gap - spacing) * 0.16));
        double lateral = flank * 0.73;
        double stride = kind.speed;
        if (rules == Rules.TACTICAL) {
            Tactic tactic = kind.tactic;
            scale *= tactic.roam;
            lateral = flank * tactic.strafe;
            if (tactic == Tactic.PRESS && self.energy() >= 88) pursue += 0.21;
            if (tactic == Tactic.KITE && gap < 12) pursue -= 0.56;
            if (tactic == Tactic.FLANK && enemy.casting == Duel.SPECIAL) lateral *= 1.32;
            if (tactic == Tactic.GUARD && gap <= kind.reach * 0.8) pursue *= 0.88;
        }
        dx = dx * scale + pursue * faceX - lateral * faceZ;
        dz = dz * scale + pursue * faceZ + lateral * faceX;
        if (dodge > 0) {
            dx = evadeX;
            dz = evadeZ;
            stride = Math.max(stride * 2.08, kind.width * 0.075);
        } else if (self.casting == Duel.SPECIAL) {
            stride *= 0.44;
        }

        // Deflect the course before reaching the rail instead of losing speed against it.
        double distance = Math.sqrt(square(x, z));
        if (distance > limit - 4.5) {
            double inward = (distance - limit + 4.5) / 4.5;
            dx -= 2.4 * inward * x / distance;
            dz -= 2.4 * inward * z / distance;
        }
        if (self.chill > 0) stride *= 0.45;
        double factor = stride / Math.max(0.35, Math.sqrt(square(dx, dz)));
        double steering = dodge > 0 ? 0.44 : 0.20;
        accelerate(dx * factor, dz * factor, steering);
    }

    private void sidestep(Projectile shot) {
        shot.evaded = true;
        double side = (vz * shot.dx - vx * shot.dz) >= 0 ? 1 : -1;
        evadeX = -side * shot.dz;
        evadeZ = side * shot.dx;
        dodge = 11;
        evadeIn = 57 + (int) (random.getAsDouble() * 46);
        if (rules != Rules.CLASSIC && kind.tactic == Tactic.FLANK) evadeIn -= 6;
        turnIn = dodge;
    }

    void deflect(double force) {
        kickX -= faceZ * force;
        kickZ += faceX * force;
    }

    static double square(double x, double z) {
        return x * x + z * z;
    }
}
