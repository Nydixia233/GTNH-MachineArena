package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

import java.util.ArrayList;
import java.util.List;

import cn.aivideo.machinearena.Machine.Skill;

/** A shot never changes course. The server sends its launch and final contact, not a homing target. */
public final class Projectile {
    public static final int RETURN = -1;
    public static final int BASIC = 0;
    public final int fired, part;
    public final double x, z, dx, dz, duration;
    public int finished = -1;
    public double travel;
    public boolean hit;
    public double contactX, contactZ;
    double roll;
    boolean critical;

    private Projectile(int fired, int part, double x, double z, double dx, double dz, double duration) {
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
        boolean slam = part > 0 && kind.skill == Skill.SLAM;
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
        return part > 0 && kind.skill == Skill.SLAM;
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
        } else {
            double fromX = atX(age - 1) - target.prevX;
            double fromZ = atZ(age - 1) - target.prevZ;
            double toX = atX(age) - target.x;
            double toZ = atZ(age) - target.z;
            double pad = part > 0 ? shooter.skill.radius : 0.36;
            double fraction = enter(
                fromX * target.prevFaceZ - fromZ * target.prevFaceX,
                fromX * target.prevFaceX + fromZ * target.prevFaceZ,
                toX * target.faceZ - toZ * target.faceX,
                toX * target.faceX + toZ * target.faceZ,
                target.kind.width * 0.5 + pad, target.kind.depth * 0.5 + pad);
            hit = fraction >= 0;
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

    // One vanilla String watcher holds only recent launches/impacts. Late trackers receive the
    // same snapshot as current spectators, with no extra entities, packets or client simulation.
    static String encode(List<Projectile> shots) {
        StringBuilder out = new StringBuilder();
        for (Projectile s : shots) {
            out.append(s.fired).append(',').append(s.part).append(',')
                .append((float) s.x).append(',').append((float) s.z).append(',')
                .append((float) s.dx).append(',').append((float) s.dz).append(',')
                .append((float) s.duration).append(',').append(s.finished).append(',')
                .append((float) s.travel).append(',').append(s.hit ? 1 : 0).append(',')
                .append((float) s.contactX).append(',').append((float) s.contactZ).append(';');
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
            result.add(shot);
        }
        return result;
    }
}
