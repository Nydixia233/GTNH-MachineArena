package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Movement.square;

/** Build both the server collision volume and the client's warning from the same locked coordinates. */
final class AttackFactory {
    private final Duel.Fighter owner;
    private final Movement body;
    private final double arena;

    AttackFactory(Duel.Fighter owner, double arena) {
        this.owner = owner;
        this.body = owner.motion;
        this.arena = arena;
    }

    private Projectile add(AttackShape shape, int tick, int part, int duration, double radius, int variant,
                           double x, double z, double endX, double endZ) {
        return register(create(shape, tick, part, duration, radius, variant, x, z, endX, endZ));
    }

    private static Projectile create(AttackShape shape, int tick, int part, int duration, double radius, int variant,
                                     double x, double z, double endX, double endZ) {
        Projectile shot = new Projectile(tick, part, x, z, (endX - x) / duration, (endZ - z) / duration, duration);
        shot.shape = shape;
        shot.radius = radius;
        shot.variant = variant;
        shot.roll = 1;
        return shot;
    }

    private Projectile register(Projectile shot) {
        owner.shots.add(shot);
        owner.shotRevision++;
        return shot;
    }

    // A wide, shallow machine has a large turning circle. Extend the visible tool across that
    // clearance, then measure its extra reach against the opponent's actual rotating casing.
    double reach(Movement target, double extra) {
        return reach(body, target, extra);
    }

    private static double reach(Footprint body, Footprint target, double extra) {
        return body.kind.bodyRadius + target.kind.bodyRadius + 0.55 - target.kind.depth * 0.5 + extra;
    }

    Projectile swing(AttackShape shape, Movement target, int tick, int part, int duration,
                     double extra, int variant) {
        double radius = reach(target, extra);
        return add(shape, tick, part, duration, radius, variant, body.x, body.z,
            body.x + body.faceX * radius, body.z + body.faceZ * radius);
    }

    Projectile mallet(Movement target, int tick, double extra, boolean loaded) {
        return register(mallet(body, target, tick, extra, loaded));
    }

    // The forecast projects both machines to release before it can fix the point of contact.
    static Projectile mallet(Footprint body, Footprint target, int tick, double extra, boolean loaded) {
        double extension = reach(body, target, extra) - 1.65;
        double contact = Math.sqrt(square(target.x - body.x, target.z - body.z)) - target.kind.depth * 0.5;
        double distance = Math.min(extension, contact + 0.7);
        return create(MALLET, tick, 0, 2, 1.65, loaded ? 1 : 0, body.x, body.z,
            body.x + body.faceX * distance, body.z + body.faceZ * distance);
    }

    Projectile site(AttackShape shape, Movement target, int tick, int part, int duration, double radius, double lead) {
        double x = target.x + (target.x - target.prevX) * lead;
        double z = target.z + (target.z - target.prevZ) * lead;
        double scale = Math.min(1, (arena - 0.25) / Math.max(1, Math.sqrt(square(x, z))));
        return add(shape, tick, part, duration, radius, 0, body.x, body.z, x * scale, z * scale);
    }

    void trail(int tick) {
        add(ICE, tick, Projectile.RETURN, 34, 1.7, 0, body.x, body.z, body.x, body.z);
    }

    Projectile field(AttackShape shape, int tick, int duration, double radius, double x, double z) {
        int angle = 0;
        if (shape == GRID) {
            double scale = Math.min(1, (arena - radius - 0.3) / Math.max(1, Math.sqrt(square(x, z))));
            x *= scale;
            z *= scale;
            angle = body.cruise == null ? (int) Math.round(Math.atan2(body.faceZ, body.faceX) * 1000)
                : gridHeading(body.faceX, body.faceZ);
        }
        return add(shape, tick, 1, duration, radius, angle, x, z, x, z);
    }

    Projectile ray(AttackShape shape, Movement target, int tick, int part, int duration, double width, double lead) {
        double x = body.x + body.faceX * body.kind.depth * 0.5;
        double z = body.z + body.faceZ * body.kind.depth * 0.5;
        double dx = target.x - x + (target.x - target.prevX) * lead;
        double dz = target.z - z + (target.z - target.prevZ) * lead;
        double length = Math.sqrt(square(dx, dz));
        double ux = length > 0 ? dx / length : body.faceX;
        double uz = length > 0 ? dz / length : body.faceZ;
        double range = rail(x, z, ux, uz);
        if (shape == BOLT) duration = Math.max(1, (int) Math.ceil(range / 1.62));
        return add(shape, tick, part, duration, width, 0, x, z, x + ux * range, z + uz * range);
    }

    Projectile disc(Movement target, int tick, int part, int lane) {
        double x = body.x + body.faceX * body.kind.depth * 0.5;
        double z = body.z + body.faceZ * body.kind.depth * 0.5;
        double distance = Math.sqrt(square(target.x - x, target.z - z));
        double lead = Math.min(5, distance * 0.34);
        double angle = Math.atan2(target.z - z + (target.z - target.prevZ) * lead,
            target.x - x + (target.x - target.prevX) * lead) + lane * 0.32;
        double ux = Math.cos(angle), uz = Math.sin(angle);
        double range = Math.min(rail(x, z, ux, uz), distance + target.kind.depth * 0.5 + 3.5);
        int duration = Math.max(1, (int) Math.ceil(range / 1.47));
        // Against a visible charging barrel, turn this ordinary disc before it enters the furnace.
        // It still has to intersect the actual round on the way back.
        Observation seen = body.pilot.rival;
        if (part == 0 && body.cruise != null && owner.kit.technique.ready(tick)
                && owner.bound == 0 && duration >= 5) {
            // Call back just beyond the near face when there is room for a return lane.
            int turn = Math.max(3, (int) Math.ceil((distance + 0.5) / 1.47));
            if (turn < duration) {
                duration = turn;
                range = turn * 1.47;
                owner.kit.technique.spend(tick, 68);
                owner.signal(CombatEvent.Type.RECALL, tick, 0);
            }
        } else if (part == 0 && body.cruise == null && target.kind == Machine.ARC && seen.casting == Duel.NORMAL
                && seen.basicAge >= body.kind.tactic.reaction && seen.windup > 0) {
            double open = distance - target.kind.depth * 0.5;
            // The first tick of the visible remainder elapses before this launch.
            double arrival = seen.windup - 1 + (open - 1.7) / 1.6;
            int outward = (int) Math.round((arrival + 1.1) / 1.86);
            if (outward >= 2 && outward * 1.47 < open - 0.9 && outward < duration) {
                duration = outward;
                range = outward * 1.47;
                owner.signal(CombatEvent.Type.RECALL, tick, 0);
            }
        }
        return add(DISC_OUT, tick, part, duration, part == 0 ? 0.83 : 1.23, lane, x, z,
            x + ux * range, z + uz * range);
    }

    void recall(Projectile outward, int tick) {
        double x = outward.atX(outward.duration), z = outward.atZ(outward.duration);
        double distance = Math.sqrt(square(body.x - x, body.z - z));
        int duration = recallDuration(distance);
        Projectile back = add(DISC_BACK, tick, outward.part, duration, outward.radius, outward.variant,
            x, z, body.x, body.z);
        back.roll = outward.roll;
        back.critical = outward.critical;
        if (outward.intercepted) {
            back.intercepted = true;
            back.finished = tick;
        }
    }

    static int recallDuration(double distance) {
        return Math.max(3, (int) Math.ceil(distance / 1.75));
    }

    private double rail(double x, double z, double ux, double uz) {
        double projection = x * ux + z * uz;
        return Math.sqrt(projection * projection + arena * arena - square(x, z)) - projection;
    }
}
