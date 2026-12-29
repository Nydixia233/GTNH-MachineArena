package cn.aivideo.machinearena;

import java.util.function.DoubleSupplier;

/** Horizontal arena coordinates. Both pilots plan before either position is committed. */
final class Movement {
    final Machine kind;
    final double limit;
    final DoubleSupplier random;
    double x, z, prevX, prevZ;
    double faceX, faceZ, prevFaceX, prevFaceZ;
    int dodge, evadeIn;

    private int turnIn;
    private double goalX, goalZ, spacing, flank;
    private double vx, vz, kickX, kickZ, evadeX, evadeZ;

    Movement(Machine kind, int side, double radius, DoubleSupplier random) {
        this.kind = kind;
        this.limit = radius - kind.bodyRadius - 0.45;
        this.random = random;
        prevX = x = -side * limit * 0.68;
        prevFaceX = faceX = side;
        evadeIn = 8 + (int) (random.getAsDouble() * 63);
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
        spacing = kind.reach * (0.39 + 0.42 * random.getAsDouble());
        flank = random.getAsDouble() < 0.5 ? -1 : 1;
        turnIn = 23 + (int) (random.getAsDouble() * 37);
    }

    void steer(Duel.Fighter self, Duel.Fighter enemy, double gap, int tick) {
        if (evadeIn > 0) evadeIn--;
        if (dodge > 0) dodge--;
        if (self.stun > 0) {
            dodge = 0;
            vx = vz = 0;
            return;
        }
        if (--turnIn <= 0 || square(goalX - x, goalZ - z) < 3) chooseCourse();
        if (evadeIn == 0 && self.casting != Duel.SPECIAL) {
            for (Projectile shot : enemy.shots) {
                if (shot.threatens(this, tick)) {
                    sidestep(shot);
                    break;
                }
            }
        }

        double dx = goalX - x, dz = goalZ - z;
        double scale = 1 / Math.max(1, Math.sqrt(square(dx, dz)));
        double pursue = Math.max(-1.16, Math.min(1.7, (gap - spacing) * 0.16));
        double lateral = flank * 0.73;
        dx = dx * scale + pursue * faceX - lateral * faceZ;
        dz = dz * scale + pursue * faceZ + lateral * faceX;
        double stride = kind.speed;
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
        vx += (dx * factor - vx) * steering;
        vz += (dz * factor - vz) * steering;
    }

    private void sidestep(Projectile shot) {
        double side = (vz * shot.dx - vx * shot.dz) >= 0 ? 1 : -1;
        evadeX = -side * shot.dz;
        evadeZ = side * shot.dx;
        dodge = 11;
        evadeIn = 57 + (int) (random.getAsDouble() * 46);
        turnIn = dodge;
    }

    void recoil(double force) {
        kickX = -faceX * force;
        kickZ = -faceZ * force;
    }

    private void move() {
        prevX = x;
        prevZ = z;
        prevFaceX = faceX;
        prevFaceZ = faceZ;
        x += vx + kickX;
        z += vz + kickZ;
        kickX *= 0.72;
        kickZ *= 0.72;
        double lengthSq = square(x, z);
        if (lengthSq > limit * limit) {
            double scale = limit / Math.sqrt(lengthSq);
            x *= scale;
            z *= scale;
        }
    }

    static void advance(Movement a, Movement b) {
        a.move();
        b.move();
        double dx = b.x - a.x, dz = b.z - a.z;
        double distance = Math.sqrt(square(dx, dz));
        double minimum = a.kind.bodyRadius + b.kind.bodyRadius + 0.55;
        a.faceX = distance > 0 ? dx / distance : a.prevFaceX;
        a.faceZ = distance > 0 ? dz / distance : a.prevFaceZ;
        b.faceX = -a.faceX;
        b.faceZ = -a.faceZ;
        if (distance >= minimum) return;

        // Separate along the line of centres. If a body is against the rail, translate
        // the pair together, keeping the separation exact even for differently sized bodies.
        double push = (minimum - distance) * 0.5;
        a.x -= push * a.faceX;
        a.z -= push * a.faceZ;
        b.x -= push * b.faceX;
        b.z -= push * b.faceZ;
        double midX = (a.x + b.x) * 0.5;
        double midZ = (a.z + b.z) * 0.5;
        double shrink = Math.max(a.inset(minimum * 0.5), b.inset(minimum * 0.5));
        a.x -= midX * shrink;
        a.z -= midZ * shrink;
        b.x -= midX * shrink;
        b.z -= midZ * shrink;
    }

    // Moving the midpoint to the origin leaves each body half a separation from the origin.
    private double inset(double half) {
        double length = Math.sqrt(square(x, z));
        return length <= limit ? 0 : (length - limit) / (length - half);
    }

    static double square(double x, double z) {
        return x * x + z * z;
    }
}
