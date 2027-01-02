package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** Rework hit volumes. A pulse is one damage opportunity, independent of the number of visual strands. */
public enum AttackShape {
    LEGACY, MALLET, SLAM, SWEEP, ECHO, CROSS, DISC_OUT, DISC_BACK, BOLT, STORM,
    ELECTRIC(10), SPRAY(4), ICE(10), ROTOR, VORTEX(8), WHIP, GRID(10), BEAM, ETCH;

    private static final AttackShape[] SHAPES = values();
    public static final double TRIANGLE = 2 * Math.PI / 3;
    // Recorded angles use -3142..3142 milliradians. Keep them readable and
    // place reversed axes in a disjoint range of the existing variant field.
    private static final int REVERSED_GRID = 8192;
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
        double impactTime = 1;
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
                impactTime = fraction;
                endX = fromX + (toX - fromX) * fraction;
                endZ = fromZ + (toZ - fromZ) * fraction;
                if (this == BOLT) shot.travel = age - 1 + fraction;
            }
        } else {
            if (this == GRID && !shot.holding() && age >= shot.duration) {
                shot.finished = now;
                shot.hit = false;
                return true;
            }
            if (shot.holding()) {
                if ((now - shot.caughtAt) % period != 0) return false;
            } else if (period == 0 ? age < shot.duration : (age - 1) % period != 0) return false;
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
                    shot.hit = shot.holding() || touchesGrid(shot, target);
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
            double x = target.x, z = target.z;
            double fx = target.faceX, fz = target.faceZ;
            ContactPath path = target.path;
            if (impactTime < 1 && path != null && path.count >= 2 && path.rival != null) {
                x = path.sample(impactTime, ContactPath.X);
                z = path.sample(impactTime, ContactPath.Z);
                double dx = path.rival.sample(impactTime, ContactPath.X) - x;
                double dz = path.rival.sample(impactTime, ContactPath.Z) - z;
                double distance = Math.sqrt(square(dx, dz));
                fx = dx / distance;
                fz = dz / distance;
            }
            double side = (endZ - z) * fx - (endX - x) * fz;
            double along = (endX - x) * fx + (endZ - z) * fz;
            MachineHull.Strip strip = closest(target, side, along);
            shot.contactX = strip.closestX(side);
            shot.contactZ = strip.closestZ(along);
            shot.contactTick = now;
        }
        if (period == 0 || (this != GRID && age + period > shot.duration)) shot.finished = now;
        return true;
    }

    public double halfAngle() {
        if (this == SPRAY) return 0.33;
        if (this == WHIP) return 0.37;
        return this == CROSS ? 1.17 : 0.85;
    }

    private static MachineHull.Strip closest(Footprint body, double x, double z) {
        MachineHull.Strip result = null;
        double best = Double.POSITIVE_INFINITY;
        for (MachineHull.Strip strip : body.strips) {
            double distance = square(x - strip.closestX(x), z - strip.closestZ(z));
            if (distance < best) {
                best = distance;
                result = strip;
            }
        }
        return result;
    }

    // Existing attacks are arena-plane effects. Project only the occupied block columns.
    static double distance(Footprint body, double x, double z) {
        double dx = x - body.x, dz = z - body.z;
        double side = dz * body.faceX - dx * body.faceZ;
        double along = dx * body.faceX + dz * body.faceZ;
        MachineHull.Strip strip = closest(body, side, along);
        return Math.sqrt(square(side - strip.closestX(side), along - strip.closestZ(along)));
    }

    static boolean sector(Footprint target, double x, double z, double dx, double dz,
                          double radius, double halfAngle) {
        double rx = x - target.x, rz = z - target.z;
        double side = rz * target.faceX - rx * target.faceZ;
        double along = rx * target.faceX + rz * target.faceZ;
        double scale = 1 / Math.sqrt(square(dx, dz));
        double ux = dx * scale, uz = dz * scale;
        double cos = Math.cos(halfAngle), sin = Math.sin(halfAngle);
        double lateral = uz * target.faceX - ux * target.faceZ;
        double forward = ux * target.faceX + uz * target.faceZ;
        for (MachineHull.Strip strip : target.strips) {
            double u = strip.closestX(side) - side, v = strip.closestZ(along) - along;
            double length2 = square(u, v);
            if (length2 <= radius * radius && u * lateral + v * forward >= Math.sqrt(length2) * cos) return true;
        }
        return line(target, x, z, x + radius * (ux * cos - uz * sin), z + radius * (uz * cos + ux * sin), 0) >= 0
            || line(target, x, z, x + radius * (ux * cos + uz * sin), z + radius * (uz * cos - ux * sin), 0) >= 0;
    }

    // Round one common axis. Rounding two opposite headings independently
    // puts the posts at slightly different distances from a passing casing.
    static int gridHeading(double fx, double fz) {
        boolean reverse = fx < 0 || fx == 0 && fz < 0;
        double angle = reverse ? StrictMath.atan2(-fz, -fx) : StrictMath.atan2(fz, fx);
        return (int) Math.round(angle * 1000) + (reverse ? REVERSED_GRID : 0);
    }

    static double gridX(Projectile grid, int i) {
        if (grid.variant > REVERSED_GRID / 2) {
            return -StrictMath.cos((grid.variant - REVERSED_GRID) * 0.001 + i * TRIANGLE);
        }
        return StrictMath.cos(grid.variant * 0.001 + i * TRIANGLE);
    }

    static double gridZ(Projectile grid, int i) {
        if (grid.variant > REVERSED_GRID / 2) {
            return -StrictMath.sin((grid.variant - REVERSED_GRID) * 0.001 + i * TRIANGLE);
        }
        return StrictMath.sin(grid.variant * 0.001 + i * TRIANGLE);
    }

    public static double postX(Projectile grid, int i) {
        return grid.x + grid.radius * gridX(grid, i);
    }

    public static double postZ(Projectile grid, int i) {
        return grid.z + grid.radius * gridZ(grid, i);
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
        return localHit(target.strips, z * target.faceX - x * target.faceZ, x * target.faceX + z * target.faceZ,
            v * target.faceX - u * target.faceZ, u * target.faceX + v * target.faceZ, pad);
    }

    // Round padding belongs to the projectile. Intersect the actual strip, including its rounded corners.
    private static double localHit(MachineHull.Strip[] strips, double x, double z, double u, double v, double pad) {
        double first = Double.POSITIVE_INFINITY;
        for (MachineHull.Strip strip : strips) {
            double hit = strip.entry(x, z, u, v, pad);
            if (hit >= 0) first = Math.min(first, hit);
        }
        return Double.isFinite(first) ? first : -1;
    }

    static double sweep(MotionState target, double x, double z, double u, double v, double pad) {
        ContactPath path = target.path;
        if (path == null || path.count < 2 || path.rival == null) {
            x -= target.prevX;
            z -= target.prevZ;
            u -= target.x;
            v -= target.z;
            return localHit(target.strips, z * target.prevFaceX - x * target.prevFaceZ,
                x * target.prevFaceX + z * target.prevFaceZ,
                v * target.faceX - u * target.faceZ, u * target.faceX + v * target.faceZ, pad);
        }
        // Split at every change of velocity. The line of centres also rotates within each leg.
        for (int i = 1; i < path.count; i++) {
            double t = path.time(i - 1), end = path.time(i);
            double ax = path.x(i - 1), az = path.z(i - 1);
            double bx = path.x(i), bz = path.z(i);
            double fromX = x + t * (u - x) - ax, fromZ = z + t * (v - z) - az;
            double toX = x + end * (u - x) - bx, toZ = z + end * (v - z) - bz;
            double bounds = target.kind.hull.radius + pad;
            if (Math.min(fromX, toX) > bounds || Math.max(fromX, toX) < -bounds
                    || Math.min(fromZ, toZ) > bounds || Math.max(fromZ, toZ) < -bounds) continue;
            double hit = rotatingHit(target.strips, fromX, fromZ, toX, toZ,
                path.rival.x(i - 1) - ax, path.rival.z(i - 1) - az,
                path.rival.x(i) - bx, path.rival.z(i) - bz, pad);
            if (hit >= 0) return t + hit * (end - t);
        }
        return -1;
    }

    private static double rotatingHit(MachineHull.Strip[] strips, double x, double z, double u, double v,
                                      double ax, double az, double bx, double bz, double pad) {
        double start = Math.sqrt(square(ax, az)), end = Math.sqrt(square(bx, bz));
        double lateral = (z * ax - x * az) / start, forward = (x * ax + z * az) / start;
        double lastX = (v * bx - u * bz) / end, lastZ = (u * bx + v * bz) / end;
        double mx = (ax + bx) * 0.5, mz = (az + bz) * 0.5;
        double midX = (x + u) * 0.5, midZ = (z + v) * 0.5;
        double length = Math.sqrt(square(mx, mz));
        double offsetX = (midZ * mx - midX * mz) / length - (lateral + lastX) * 0.5;
        double offsetZ = (midX * mx + midZ * mz) / length - (forward + lastZ) * 0.5;
        if (square(offsetX, offsetZ) <= 1e-8) return localHit(strips, lateral, forward, lastX, lastZ, pad);
        double first = rotatingHit(strips, x, z, midX, midZ, ax, az, mx, mz, pad);
        if (first >= 0) return first * 0.5;
        double second = rotatingHit(strips, midX, midZ, u, v, mx, mz, bx, bz, pad);
        return second < 0 ? -1 : (1 + second) * 0.5;
    }
}
