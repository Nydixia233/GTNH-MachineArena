package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** Rework hit volumes. A pulse is one damage opportunity, independent of the number of visual strands. */
public enum AttackShape {
    LEGACY, MALLET, SLAM, SWEEP, ECHO, CROSS, DISC_OUT, DISC_BACK, BOLT, STORM,
    ELECTRIC(10), SPRAY(4), ICE(10), ROTOR, VORTEX(8), WHIP, GRID(10), BEAM, ETCH;

    private static final AttackShape[] SHAPES = values();
    public static final double TRIANGLE = 2 * Math.PI / 3;
    public final int period;

    AttackShape() { this(0); }
    AttackShape(int period) { this.period = period; }

    static AttackShape byId(int id) { return SHAPES[id]; }

    public boolean disc() { return this == DISC_OUT || this == DISC_BACK; }

    public boolean field() { return period > 0 && this != SPRAY; }

    public boolean locked() {
        return this == SLAM || this == STORM || this == ETCH;
    }

    public boolean protectsFilm(Projectile shot, int tick) {
        if (shot.part <= 0) return false;
        if (field()) return tick - shot.fired <= 5;
        if (disc()) return tick <= shot.fired + shot.duration;
        return shot.finished < 0 || shot.finished == tick;
    }

    /** One settled sample, possibly a miss. Outbound and returning discs pierce once per leg. */
    boolean sample(Projectile shot, MotionState source, MotionState target, int now) {
        if (shot.finished >= 0 || now <= shot.fired) return false;
        int age = now - shot.fired;
        double endX = shot.atX(shot.duration), endZ = shot.atZ(shot.duration);
        if (this == DISC_OUT || this == DISC_BACK || this == BOLT) {
            double fromX = shot.atX(age - 1), fromZ = shot.atZ(age - 1);
            double toX = shot.atX(age), toZ = shot.atZ(age);
            if (this == DISC_BACK) {
                // Both endpoints follow the owner's respective pose, never the victim.
                fromX = shot.x + (source.prevX - shot.x) * (age - 1) / shot.duration;
                fromZ = shot.z + (source.prevZ - shot.z) * (age - 1) / shot.duration;
                toX = shot.x + (source.x - shot.x) * age / shot.duration;
                toZ = shot.z + (source.z - shot.z) * age / shot.duration;
            }
            double fraction = sweep(target, fromX, fromZ, toX, toZ, shot.radius);
            shot.hit = fraction >= 0;
            if (!shot.hit && age < shot.duration) return false;
            if (shot.hit) {
                endX = fromX + (toX - fromX) * fraction;
                endZ = fromZ + (toZ - fromZ) * fraction;
                if (this == BOLT) shot.travel = age - 1 + fraction;
            }
        } else {
            if (period == 0 ? age < shot.duration : (age - 1) % period != 0) return false;
            switch (this) {
                case SLAM: case STORM: case MALLET: case ELECTRIC: case ICE:
                    shot.hit = distance(target, endX, endZ) <= shot.radius;
                    break;
                case ROTOR: case VORTEX:
                    endX = source.x;
                    endZ = source.z;
                    shot.hit = distance(target, endX, endZ) <= shot.radius;
                    break;
                case SPRAY: case SWEEP: case ECHO: case CROSS: case WHIP:
                    boolean follow = this == SPRAY;
                    double x = follow ? source.x : shot.x;
                    double z = follow ? source.z : shot.z;
                    shot.hit = sector(target, x, z, shot.dx, shot.dz, shot.radius, halfAngle());
                    endX = x;
                    endZ = z;
                    break;
                case GRID:
                    shot.hit = touchesGrid(shot, target);
                    break;
                case BEAM: case ETCH:
                    double fraction = line(target, shot.x, shot.z, endX, endZ, shot.radius);
                    shot.hit = fraction >= 0;
                    if (shot.hit) {
                        endX = shot.atX(shot.duration * fraction);
                        endZ = shot.atZ(shot.duration * fraction);
                    }
                    break;
                default: throw new AssertionError(this);
            }
        }
        if (shot.hit) {
            // Anchor decals to the struck casing even while the target moves or turns.
            double rx = endX - target.x, rz = endZ - target.z;
            shot.contactX = clamp(rz * target.faceX - rx * target.faceZ, target.kind.width * 0.5);
            shot.contactZ = clamp(rx * target.faceX + rz * target.faceZ, target.kind.depth * 0.5);
            shot.contactTick = now;
        }
        if (period == 0 || age + period > shot.duration) shot.finished = now;
        return true;
    }

    public double halfAngle() {
        if (this == SPRAY) return 0.33;
        if (this == WHIP) return 0.37;
        return this == CROSS ? 1.17 : 0.85;
    }

    private static double clamp(double value, double half) {
        return Math.max(-half, Math.min(half, value));
    }

    static double distance(Footprint body, double x, double z) {
        double dx = x - body.x, dz = z - body.z;
        double across = Math.abs(dx * body.faceZ - dz * body.faceX);
        double along = Math.abs(dx * body.faceX + dz * body.faceZ);
        return Math.sqrt(square(Math.max(0, across - body.kind.width * 0.5),
            Math.max(0, along - body.kind.depth * 0.5)));
    }

    // Test the nearest point of the box and both radial edges of the sector.
    static boolean sector(Footprint target, double x, double z, double dx, double dz,
                                  double radius, double halfAngle) {
        double rx = x - target.x, rz = z - target.z;
        double side = clamp(rx * target.faceZ - rz * target.faceX, target.kind.width * 0.5);
        double along = clamp(rx * target.faceX + rz * target.faceZ, target.kind.depth * 0.5);
        double vx = side * target.faceZ + along * target.faceX - rx;
        double vz = along * target.faceZ - side * target.faceX - rz;
        double length = Math.sqrt(square(vx, vz));
        if (length > radius) return false;
        double scale = 1 / Math.sqrt(square(dx, dz));
        double ux = dx * scale, uz = dz * scale;
        double cos = Math.cos(halfAngle), sin = Math.sin(halfAngle);
        if (vx * ux + vz * uz >= length * cos) return true;
        return line(target, x, z, x + radius * (ux * cos - uz * sin), z + radius * (uz * cos + ux * sin), 0) >= 0
            || line(target, x, z, x + radius * (ux * cos + uz * sin), z + radius * (uz * cos - ux * sin), 0) >= 0;
    }

    public static double postX(Projectile grid, int i) {
        return grid.x + grid.radius * Math.cos(grid.variant * 0.001 + i * TRIANGLE);
    }

    public static double postZ(Projectile grid, int i) {
        return grid.z + grid.radius * Math.sin(grid.variant * 0.001 + i * TRIANGLE);
    }

    static boolean touchesGrid(Projectile grid, Footprint target) {
        for (int i = 0; i < 3; i++) {
            if (grid.cutEdge == i) continue;
            if (line(target, postX(grid, i), postZ(grid, i),
                    postX(grid, i + 1), postZ(grid, i + 1), 0.5) >= 0) return true;
        }
        return false;
    }

    static double line(Footprint target, double x, double z, double u, double v, double pad) {
        x -= target.x;
        z -= target.z;
        u -= target.x;
        v -= target.z;
        return Projectile.enter(x * target.faceZ - z * target.faceX, x * target.faceX + z * target.faceZ,
            u * target.faceZ - v * target.faceX, u * target.faceX + v * target.faceZ,
            target.kind.width * 0.5 + pad, target.kind.depth * 0.5 + pad);
    }

    static double sweep(MotionState target, double x, double z, double u, double v, double pad) {
        x -= target.prevX;
        z -= target.prevZ;
        u -= target.x;
        v -= target.z;
        return Projectile.enter(x * target.prevFaceZ - z * target.prevFaceX, x * target.prevFaceX + z * target.prevFaceZ,
            u * target.faceZ - v * target.faceX, u * target.faceX + v * target.faceZ,
            target.kind.width * 0.5 + pad, target.kind.depth * 0.5 + pad);
    }
}
