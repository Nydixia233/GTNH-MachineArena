package cn.aivideo.machinearena;

import java.util.ArrayList;
import java.util.List;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Movement.square;

/** Evaluate only announced attacks. Each test path uses the server's integrator
 * and sample rules on local poses and copies of the warning geometry. */
final class ThreatForecast {
    static final int HORIZON = 12;
    private static final int FOLLOW = 24;
    private static final int MAX_RECOVERY = 30;
    static final double EDGE_COST = 30;
    private final MotionState actor, source;
    private final Movement body, other;
    private final Observation seen;
    private final List<Pulse> pulses = new ArrayList<>();
    private int count, steps, marks;
    private boolean jumping, mallet;
    private int cutTicks;
    private double cutX, cutZ, driveX, driveZ, retreatSide;
    private Projectile outgoing;

    private static final class Pulse {
        Projectile live, model;

        void read(Projectile shot) {
            if (live == shot && model.cutEdge == shot.cutEdge) return;
            live = shot;
            model = new Projectile(shot.fired, shot.part, shot.x, shot.z, shot.dx, shot.dz, shot.duration);
            model.shape = shot.shape;
            model.radius = shot.radius;
            model.variant = shot.variant;
            model.cutEdge = shot.cutEdge;
        }
    }

    ThreatForecast(Movement body, Movement other) {
        this.body = body;
        this.other = other;
        seen = body.pilot.rival;
        actor = new MotionState(body.kind, body.limit);
        source = new MotionState(other.kind, other.limit);
    }

    boolean read(Duel.Fighter self, Duel.Fighter enemy, int tick, int reaction) {
        count = 0;
        steps = HORIZON;
        for (int i = 0; i < enemy.shots.size(); i++) {
            Projectile p = enemy.shots.get(i);
            int age = tick - p.fired;
            if (p.finished >= 0 || age < 1 || age > p.duration) continue;
            boolean desperate = p.part == 0 && seen.basicAge >= reaction
                && self.kit.threatenedByBasic(enemy.kind, p, tick, seen.stacks);
            int delay = reaction;
            if (p.shape == SLAM && seen.charging(reaction) && self.hp <= Math.round(self.kind.health * 0.12)) {
                // The visible lift gives time to brace. If the core would be lethal,
                // commit on the first visible marker, never on a predicted lock point.
                delay = 1;
            }
            if (p.shape == ETCH && seen.charging(reaction)) {
                int burn = Rework.amount(Rework.etchPower(self.kind, seen.stacks, other.cruise != null), 0, tick, false);
                delay = burn >= self.hp ? 2 : Math.max(2, reaction - 1);
            }
            if (age < delay && !desperate) continue;
            if (count == pulses.size()) pulses.add(new Pulse());
            pulses.get(count++).read(p);
            steps = Math.max(steps, Math.min(FOLLOW, (int) p.duration - age + 1));
        }
        jumping = count > 0 && other.kind == Machine.HAMMER && seen.casting == Duel.SPECIAL && seen.windup <= 8;
        outgoing = null;
        if (jumping) {
            projectLeap();
            for (Projectile p : self.shots) {
                if (p.shape == BEAM && p.finished < 0) outgoing = p;
            }
        }
        if (count > 0 && self.kind == Machine.HAMMER) {
            for (Projectile p : self.shots) {
                if (p.shape == MALLET && p.finished < 0) outgoing = p;
            }
        }
        // At full charge a short step may keep the pilot alive long enough to fire.
        // The opponent can still steer. Only project an aim over the last five ticks.
        mallet = count == 0 && body.pilot.expectMallet && seen.windup <= 5;
        return count > 0 || mallet;
    }

    private void projectLeap() {
        // Use last tick's visible displacement. The other pilot may already
        // have submitted a velocity for this tick.
        // The lock tick sets the impulse after movement. Only later
        // displacements already contain a decaying part of the leap.
        boolean tookOff = seen.windup < 8;
        double x = other.x - other.prevX;
        double z = other.z - other.prevZ;
        if (tookOff) {
            x -= other.kickX / MotionState.DRAG;
            z -= other.kickZ / MotionState.DRAG;
        }
        // At contact the integrator splits the overlap equally. Our
        // observed displacement minus our own drive recovers that push.
        double contact = MachineHull.contact(body, other);
        boolean touching = square(body.x - other.x, body.z - other.z) <= contact * contact + 1e-6;
        if (touching) {
            x += body.x - body.prevX - body.vx - body.kickX / MotionState.DRAG;
            z += body.z - body.prevZ - body.vz - body.kickZ / MotionState.DRAG;
        }
        double speed = Math.sqrt(square(x, z));
        double limit = other.kind.speed * 1.99 * 0.44;
        double scale = limit / Math.max(limit, speed);
        driveX = x * scale;
        driveZ = z * scale;

        // A backing hammer can still drift sideways while the impulse
        // pushes the bodies together. This changes which corner clears.
        double closing = driveX * other.faceX + driveZ * other.faceZ;
        retreatSide = tookOff && touching && closing < 0 ? driveZ * other.faceX - driveX * other.faceZ : 0;
    }

    private void predictCut(DefensePlan.Path path) {
        cutTicks = 0;
        double closing = driveX * other.faceX + driveZ * other.faceZ;
        double crossing = driveZ * other.faceX - driveX * other.faceZ;
        double lateral = body.vz * other.faceX - body.vx * other.faceZ;
        if (seen.windup != 8 || Math.abs(lateral) <= 0.12) return;
        actor.reset(body, body.vx, body.vz);
        source.reset(other, driveX, driveZ);
        double before = gap();
        if (before <= 1e-6) return;

        // An advancing cut can turn into close pressure. Test whether this
        // particular exit delays contact. For a retreat infer intent only
        // from the visible course, before adding our proposed dodge.
        if (closing > 0) actor.accelerate(path.x, path.z, path.steering);
        MotionState.advance(actor, source);
        boolean contactNext = gap() <= 1e-6;
        // A retreat twice as fast as the lateral drive is poor evidence
        // of a committed cut, even if the impulse will cause contact.
        if (contactNext && -closing > 2 * Math.abs(crossing)) return;
        if (contactNext && closing > 0) {
            cutTicks = 2; // Half of the four-tick steering review interval.
            cutX = driveX;
            cutZ = driveZ;
        } else if (before > 1.6) {
            cutTicks = seen.windup;
            double x = body.x + body.vx * HORIZON - other.x;
            double z = body.z + body.vz * HORIZON - other.z;
            double scale = other.kind.speed * 0.44 / Math.max(0.01, Math.sqrt(square(x, z)));
            cutX = x * scale;
            cutZ = z * scale;
        }
    }

    void evaluate(Duel.Fighter self, int tick, DefensePlan.Path path, double dx, double dz, int recovery) {
        if (jumping) predictCut(path);
        actor.reset(body, body.vx, body.vz);
        source.reset(other, jumping ? driveX : seen.vx, jumping ? driveZ : seen.vz);
        for (int i = 0; i < count; i++) {
            Projectile model = pulses.get(i).model;
            model.finished = model.caughtAt = -1;
        }
        marks = seen.stacks;
        Projectile pending = null;
        int stunned = 0, chillUntil = 0;
        boolean snared = false;
        boolean dashCancelled = false;
        // A guard permits a basic strike before it drops. When recovery lasts
        // longer, test range at actual readiness within the forecast horizon.
        boolean guard = path.move == DefensePlan.Move.GUARD;
        int start = Math.max(path.duration, recovery);
        int riskEnd = Math.min(Math.max(steps, path.duration), Duel.LIMIT - tick + 1);
        path.roomAt = Math.min(path.duration, riskEnd);
        boolean forecastRecovery = self.kind == Machine.HAMMER && path.active() && start <= MAX_RECOVERY;
        int horizon = forecastRecovery ? start : path.duration;
        int end = Math.min(Math.max(riskEnd, horizon), Duel.LIMIT - tick + 1);
        for (int i = 0; i < end; i++) {
            if (guard && i >= recovery && i < start
                    && gap() <= self.kit.basicReach(path.beforeAttack, path.spentStack)) {
                path.attackGap = gap();
                start = i;
                path.guardStart = i;
            }
            if (snared) {
                actor.vx = actor.vz = actor.kickX = actor.kickZ = 0;
            } else if (stunned > 0) {
                actor.vx = actor.vz = 0;
                stunned--;
            } else if (i < path.duration && !dashCancelled && i >= chillUntil) {
                actor.accelerate(path.x, path.z, path.steering);
            } else {
                double pace = (i < chillUntil ? Pilot.CHILLED : 1);
                actor.accelerate(dx * pace, dz * pace, 0.21);
            }
            if (jumping && i < seen.windup) {
                if (i < cutTicks) source.accelerate(cutX, cutZ, 0.21);
                else {
                    double pace = Math.min(1, Math.max(-1, gap() - 2.2)) * other.kind.speed * 0.44;
                    source.accelerate(source.faceX * pace - source.faceZ * retreatSide,
                        source.faceZ * pace + source.faceX * retreatSide, 0.21);
                }
            } else if (i >= 5) source.accelerate(0, 0, 0.21);
            MotionState.advance(actor, source);
            // After the risk window only extrapolate position, without
            // changing the damage horizon or the clearance at the exit.
            if (i + 1 == start && path.guardStart < 0) path.attackGap = Math.max(0, gap());
            if (i >= riskEnd) continue;
            if (mallet && i == seen.windup - 1) {
                boolean loaded = seen.stacks > 0;
                double reach = Loadout.HAMMER.reach + (loaded ? 2 : 0);
                pending = AttackFactory.mallet(source, actor, tick + i, reach, loaded);
            }
            if (outgoing != null && tick + i == outgoing.fired + outgoing.duration) {
                double x = outgoing.atX(outgoing.duration), z = outgoing.atZ(outgoing.duration);
                if (outgoing.shape == BEAM && line(source, outgoing.x, outgoing.z, x, z, outgoing.radius) >= 0) {
                    // A pulse can interrupt the leap impulse before landing.
                    source.recoil(0.045);
                } else if (outgoing.shape == MALLET && i < start && distance(source, x, z) <= outgoing.radius) {
                    // An outgoing mallet consumes an existing stack before we take damage this tick.
                    path.spentStack = self.kit.basicReach(path.beforeAttack, false) > Loadout.HAMMER.reach;
                    source.recoil(0.045);
                }
            }
            int attacks = pending != null ? 1 : count;
            for (int j = 0; j < attacks; j++) {
                Projectile p = pending != null ? pending : pulses.get(j).model;
                int age = tick + i - p.fired;
                if (age > p.duration && !p.holding()) continue;
                if (p.shape == GRID && age > 0 && !snared && GridHold.catches(p, actor)) p.caughtAt = tick + i;
                if (!p.shape.sample(p, source, actor, tick + i)) continue;
                if (p.shape == SLAM && seen.casting == Duel.SPECIAL) {
                    // The opponent can still rotate our footprint on contact.
                    // Prefer spare clearance over grazing the predicted edge.
                    double margin = distance(actor, p.atX(p.duration), p.atZ(p.duration)) - p.radius;
                    double uncertainty = Math.max(0, 1 - Math.abs(margin) / 0.3) * EDGE_COST;
                    path.edgeRisk = p.hit ? -uncertainty : uncertainty;
                }
                if (!p.hit) continue;
                int damage = damage(p, tick + i, false);
                int worst = p.part == 0 ? damage(p, tick + i, true) : damage;
                boolean guarded = path.move == DefensePlan.Move.GUARD && i < path.duration;
                if (guarded) {
                    damage = self.kit.guardDamage(p.shape, damage);
                    worst = self.kit.guardDamage(p.shape, worst);
                }
                // Damage settles after orders. A hit on the start tick cannot
                // change the energy available for that order.
                if (i < start) path.beforeAttack += damage;
                path.worst += worst;
                applyMarks(p.shape);
                if (path.first == null) {
                    path.first = pending != null ? pending : pulses.get(j).live;
                    path.delay = i + 1;
                    path.direct = damage;
                } else {
                    path.follow += damage;
                }
                if (p.shape == VORTEX) {
                    if (tick + i >= seen.lockUntil) actor.pull(source.x, source.z, 0.62);
                }
                else actor.recoil(p.shape == SLAM ? Rework.SLAM_RECOIL : 0.045);
                if (p.shape == SLAM) {
                    path.stun = Rework.slamStun(p, actor, guarded, body.cruise != null);
                    // Compare room after the same amount of recoil. A short
                    // walk ends at impact while a dash can last several ticks longer.
                    path.roomAt = Math.min(riskEnd, Math.max(i + 1, body.kind.kit.dashTicks));
                    stunned = path.stun - 1;
                    dashCancelled = true;
                } else if (p.shape == GRID) {
                    path.restricted = true;
                    snared = true;
                    dashCancelled |= path.move == DefensePlan.Move.DASH;
                } else if (p.shape == ICE) {
                    path.restricted = true;
                    chillUntil = i + (p.part == Projectile.RETURN ? 12 : 18);
                }
            }
            if (i + 1 == Math.min(path.duration, riskEnd)) path.gap = gap();
            if (i + 1 == path.roomAt) path.room = body.limit - Math.sqrt(square(actor.x, actor.z));
        }
        if (guard && path.guardStart < 0 && path.attackGap >= 0
                && path.attackGap <= self.kit.basicReach(path.beforeAttack, path.spentStack)) path.guardStart = start;
    }

    private void applyMarks(AttackShape shape) {
        switch (shape) {
            case BEAM: case WHIP: marks = Math.min(3, marks + 1); break;
            case GRID: case ETCH: marks = 0; break;
            case MALLET: marks = Math.max(0, marks - 1); break;
            case SWEEP: marks = (marks + 1) % 3; break;
            default: break;
        }
    }

    // Use public stats, not the hidden roll on a live projectile.
    private int damage(Projectile p, int tick, boolean worst) {
        int armor = actor.kind.armor;
        double power = other.kind.kit.power;
        switch (p.shape) {
            case SLAM:
                return Rework.amount(Rework.slamPower(p, actor), 0, tick, false);
            case ETCH:
                return Rework.amount(Rework.etchPower(actor.kind, marks, other.cruise != null), 0, tick, false);
            case BEAM:
                power *= 1 - 0.2 * Rework.dispersion(gap());
                break;
            case MALLET:
                double drift = (actor.x - actor.prevX) * source.faceX + (actor.z - actor.prevZ) * source.faceZ;
                power *= Math.max(0.70, Math.min(1.32, 1.0 - 1.24 * drift));
                if (marks > 0) power += 13;
                break;
            case STORM:
                power = actor.kind.health * (p.part == 1 ? 0.032 : p.part == 2 ? 0.035 : 0.045);
                if (p.part == 3) power += marks;
                armor = 0;
                break;
            case ELECTRIC: power = 6; break;
            case ICE:
                if (p.part == Projectile.RETURN) return 0;
                power = 8;
                break;
            case VORTEX: power = 12; break;
            case GRID:
                power = 24 + 6 * marks;
                armor = 0;
                break;
            case SWEEP:
                power *= Math.min(1.14, 0.68 + gap() * 0.155);
                if (marks == 2) {
                    power += Math.max(5, armor - 1);
                    armor = 0;
                }
                break;
            case CROSS: power *= 2.4; break;
            case ECHO: power *= 0.43; break;
            case ROTOR:
                power += 0.62 * marks;
                armor = Math.max(0, armor - marks * 2);
                if (gap() > 3) power *= 1.06;
                break;
            case DISC_OUT: case DISC_BACK:
                if (p.part > 0) power = 22;
                break;
            default: break;
        }
        if (worst) power *= 1.10 * 1.14;
        return Rework.amount(power, armor, tick, p.part == 0);
    }

    private double gap() {
        return Math.sqrt(square(actor.x - source.x, actor.z - source.z))
            - body.kind.bodyRadius - other.kind.bodyRadius - 0.55;
    }
}
