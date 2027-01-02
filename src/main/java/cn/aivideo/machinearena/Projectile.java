package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

import java.util.ArrayList;
import java.util.List;

/** A server attack and its spectator snapshot. Coordinates are local to the arena floor. */
public final class Projectile {
    public static final int RETURN = -1;
    public static final int BASIC = 0;
    static final int FOCUSED = 1;
    static final int COUNTER = 2;

    public boolean focused() { return shape == AttackShape.BEAM && variant == FOCUSED; }
    public boolean counter() { return shape == AttackShape.MALLET && variant == COUNTER; }

    // The field's launch time stays at release. The warning is visible earlier.
    int visibleAt() {
        if (shape == AttackShape.GRID) return fired - Loadout.WIRE.windup;
        return shape == AttackShape.ICE ? fired + Math.min(0, variant) : fired;
    }

    public final int fired, part;
    public final double x, z, dx, dz, duration;
    public AttackShape shape = AttackShape.LEGACY;
    public double radius;
    public int variant, contactTick = -1;
    public int finished = -1;
    public boolean intercepted;
    public static final int BREAK_ATTACKS = 3, BREAK_LOSS = 240;
    public int caughtAt = -1, struggles, loss;

    public boolean holding() {
        return caughtAt >= 0 && finished < 0;
    }

    boolean spentCut;
    // One byte per lead: zero means intact, 1..255 locates the contact.
    private int frayedEdges;

    void markCable(int edge, double fraction) {
        int shift = 8 * edge;
        int location = 1 + (int) Math.round(254 * fraction);
        frayedEdges = (frayedEdges & ~(255 << shift)) | (location << shift);
    }

    public boolean frayed(int edge) {
        return ((frayedEdges >>> (8 * edge)) & 255) != 0;
    }

    public double cableContact(int edge) {
        int value = (frayedEdges >>> (8 * edge)) & 255;
        return value == 0 ? 0.5 : (value - 1) / 254.0;
    }

    public int cutEdge = -1, anchor = -1, cutAt = -1;
    public double travel;
    public boolean hit;
    public double contactX, contactZ;
    double roll;
    boolean critical;
    boolean evaded;
    private static final double GRAZE_MARGIN = 0.75;
    private boolean closePass;

    Projectile(int fired, int part, double x, double z, double dx, double dz, double duration) {
        this.fired = fired;
        this.part = part;
        this.x = x;
        this.z = z;
        this.dx = dx;
        this.dz = dz;
        this.duration = duration;
        this.travel = duration;
    }

    static Projectile launch(Movement from, Movement target, int tick, int part, double radius) {
        Machine kind = from.kind;
        boolean slam = part > 0 && kind.weapon == Weapon.HAMMER;
        double muzzle = slam ? 0 : kind.depth * 0.5;
        double x = from.x + from.faceX * muzzle;
        double z = from.z + from.faceZ * muzzle;
        double speed = part == RETURN ? 1.65 : part == BASIC ? kind.shotSpeed : kind.skill.shotSpeed;
        double distance = Math.sqrt(square(target.x - x, target.z - z));
        double flight = Math.max(0, distance - target.kind.depth * 0.5) / speed;
        if (slam) flight = Math.ceil(6 + distance / speed);
        double lead = Math.min(7, flight * (slam ? 0.47 : 0.46));
        double aimX = target.x + lead * (target.x - target.prevX);
        double aimZ = target.z + lead * (target.z - target.prevZ);
        double scale = Math.min(1, (radius - 0.3) / Math.max(1, Math.sqrt(square(aimX, aimZ))));
        double vx = aimX * scale - x, vz = aimZ * scale - z;
        if (slam) return new Projectile(tick, part, x, z, vx / flight, vz / flight, flight);

        double length = Math.sqrt(square(vx, vz));
        double ux = length > 0 ? vx / length : from.faceX;
        double uz = length > 0 ? vz / length : from.faceZ;
        double projection = x * ux + z * uz;
        double rail = Math.sqrt(projection * projection + radius * radius - square(x, z)) - projection;
        return new Projectile(tick, part, x, z, ux * speed, uz * speed, rail / speed);
    }

    public double atX(double age) {
        return x + dx * Math.min(travel, Math.max(0, age));
    }

    public double atZ(double age) {
        return z + dz * Math.min(travel, Math.max(0, age));
    }

    public boolean slam(Machine kind) {
        return part > 0 && kind.weapon == Weapon.HAMMER;
    }

    // A near pass is provisional until the projectile actually misses. A later intersection
    // of the same ray must count as damage, even if the pilot started a sidestep.
    boolean grazed() {
        return finished >= 0 && !hit && evaded && part > 0 && closePass;
    }

    boolean threatens(Movement body, int tick) {
        if (finished >= 0) return false;
        int age = tick - fired;
        double speedSq = square(dx, dz);
        if (speedSq < 0.0001) return false;
        double near = ((body.x - x) * dx + (body.z - z) * dz) / speedSq;
        near = Math.min(near, duration);
        if (near < age || near - age > 11 + body.kind.depth * 0.35) return false;
        double range = body.kind.bodyRadius + 1.2;
        return square(atX(near) - body.x, atZ(near) - body.z) <= range * range;
    }

    /** Resolve at most once. Connect successive relative positions in the rotating target's
     * local frame so a fast shot and a sidestepping machine cannot cross between checks. */
    boolean resolve(Machine shooter, Movement target, int now) {
        if (finished >= 0 || fired >= now) return false;
        int age = now - fired;
        if (slam(shooter)) {
            if (age < duration) return false;
            double rx = atX(age) - target.x, rz = atZ(age) - target.z;
            double across = Math.abs(rx * target.faceZ - rz * target.faceX);
            double forward = Math.abs(rx * target.faceX + rz * target.faceZ);
            double distanceSq = square(Math.max(0, across - target.kind.width * 0.5),
                Math.max(0, forward - target.kind.depth * 0.5));
            hit = distanceSq <= shooter.skill.radius * shooter.skill.radius;
            double margin = shooter.skill.radius + GRAZE_MARGIN;
            closePass = distanceSq <= margin * margin;
        } else {
            double fromX = atX(age - 1) - target.prevX;
            double fromZ = atZ(age - 1) - target.prevZ;
            double toX = atX(age) - target.x;
            double toZ = atZ(age) - target.z;
            double pad = part > 0 ? shooter.skill.radius : 0.36;
            double x0 = fromX * target.prevFaceZ - fromZ * target.prevFaceX;
            double z0 = fromX * target.prevFaceX + fromZ * target.prevFaceZ;
            double x1 = toX * target.faceZ - toZ * target.faceX;
            double z1 = toX * target.faceX + toZ * target.faceZ;
            double width = target.kind.width * 0.5 + pad, depth = target.kind.depth * 0.5 + pad;
            double fraction = enter(x0, z0, x1, z1, width, depth);
            hit = fraction >= 0;
            if (!hit && evaded && part > 0 && !closePass) {
                closePass = enter(x0, z0, x1, z1, width + GRAZE_MARGIN, depth + GRAZE_MARGIN) >= 0;
            }
            if (hit) travel = age - 1 + fraction * (Math.min(age, duration) - age + 1);
            else if (age < duration) return false;
        }
        if (hit) {
            double rx = atX(age) - target.x, rz = atZ(age) - target.z;
            contactX = rz * target.faceX - rx * target.faceZ;
            contactZ = rx * target.faceX + rz * target.faceZ;
        }
        finished = now;
        return true;
    }

    // Relative motion of two discs over the same tick. A visual crossing at two times is a miss.
    static double meet(double x, double z, double u, double v, double radius) {
        final double epsilon = 1e-9;
        double c = square(x, z) - radius * radius;
        if (c <= epsilon) return 0;
        double dx = u - x, dz = v - z;
        double a = square(dx, dz), b = x * dx + z * dz;
        double determinant = b * b - a * c;
        if (a < epsilon || b >= 0 || determinant < -epsilon) return Double.POSITIVE_INFINITY;
        double t = c / (-b + Math.sqrt(Math.max(0, determinant)));
        return t <= 1 ? t : Double.POSITIVE_INFINITY;
    }

    /** Entry fraction for a segment against a centred rectangle, or -1 for no contact. */
    static double enter(double x, double z, double u, double v, double halfWidth, double halfDepth) {
        double lo = 0, hi = 1;
        if (u == x) {
            if (Math.abs(x) > halfWidth) return -1;
        } else {
            double a = (-halfWidth - x) / (u - x), b = (halfWidth - x) / (u - x);
            lo = Math.max(lo, Math.min(a, b));
            hi = Math.min(hi, Math.max(a, b));
        }
        if (v == z) {
            if (Math.abs(z) > halfDepth) return -1;
        } else {
            double a = (-halfDepth - z) / (v - z), b = (halfDepth - z) / (v - z);
            lo = Math.max(lo, Math.min(a, b));
            hi = Math.min(hi, Math.max(a, b));
        }
        return hi < lo ? -1 : lo;
    }

    // Part of the paired frame. Late trackers get all recent launches and impacts.
    static String encode(List<Projectile> shots) {
        StringBuilder out = new StringBuilder();
        for (Projectile s : shots) {
            out.append(s.fired).append(',').append(s.part).append(',')
                .append((float) s.x).append(',').append((float) s.z).append(',')
                .append((float) s.dx).append(',').append((float) s.dz).append(',')
                .append((float) s.duration).append(',').append(s.finished).append(',')
                .append((float) s.travel).append(',').append(s.hit ? 1 : 0).append(',')
                .append((float) s.contactX).append(',').append((float) s.contactZ);
            if (s.shape != AttackShape.LEGACY) {
                out.append(',').append(s.shape.ordinal()).append(',').append((float) s.radius)
                    .append(',').append(s.variant).append(',').append(s.contactTick);
                if (s.intercepted || s.cutEdge >= 0 || s.frayedEdges != 0 || s.caughtAt >= 0) {
                    out.append(',').append(s.intercepted ? 1 : 0).append(',').append(s.cutEdge)
                        .append(',').append(s.anchor).append(',').append(s.cutAt);
                    if (s.frayedEdges != 0 || s.caughtAt >= 0) out.append(',').append(s.frayedEdges);
                    if (s.caughtAt >= 0) out.append(',').append(s.caughtAt).append(',').append(s.struggles)
                        .append(',').append(s.loss);
                }
            }
            out.append(';');
        }
        return out.toString();
    }

    static List<Projectile> decode(String data) {
        List<Projectile> result = new ArrayList<>();
        if (data.isEmpty()) return result;
        for (String row : data.split(";")) {
            String[] v = row.split(",");
            Projectile shot = new Projectile(Integer.parseInt(v[0]), Integer.parseInt(v[1]),
                Double.parseDouble(v[2]), Double.parseDouble(v[3]), Double.parseDouble(v[4]),
                Double.parseDouble(v[5]), Double.parseDouble(v[6]));
            shot.finished = Integer.parseInt(v[7]);
            shot.travel = Double.parseDouble(v[8]);
            shot.hit = v[9].equals("1");
            shot.contactX = Double.parseDouble(v[10]);
            shot.contactZ = Double.parseDouble(v[11]);
            if (v.length > 12) {
                shot.shape = AttackShape.byId(Integer.parseInt(v[12]));
                shot.radius = Double.parseDouble(v[13]);
                shot.variant = Integer.parseInt(v[14]);
                shot.contactTick = Integer.parseInt(v[15]);
            }
            if (v.length >= 20) {
                shot.intercepted = v[16].equals("1");
                shot.cutEdge = Integer.parseInt(v[17]);
                shot.anchor = Integer.parseInt(v[18]);
                shot.cutAt = Integer.parseInt(v[19]);
                if (v.length >= 21) shot.frayedEdges = Integer.parseInt(v[20]);
                if (v.length >= 24) {
                    shot.caughtAt = Integer.parseInt(v[21]);
                    shot.struggles = Integer.parseInt(v[22]);
                    shot.loss = Integer.parseInt(v[23]);
                }
            }
            result.add(shot);
        }
        return result;
    }
}
