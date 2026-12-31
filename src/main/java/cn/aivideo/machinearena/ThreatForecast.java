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
    private final MotionState actor, source;
    private final Movement body, other;
    private final Observation seen;
    private final List<Pulse> pulses = new ArrayList<>();
    private int count, steps, marks;

    private static final class Pulse {
        Projectile live, model;

        void read(Projectile shot) {
            if (live == shot) return;
            live = shot;
            model = new Projectile(shot.fired, shot.part, shot.x, shot.z, shot.dx, shot.dz, shot.duration);
            model.shape = shot.shape;
            model.radius = shot.radius;
            model.variant = shot.variant;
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
                && self.kit.threatenedByBasic(enemy.kind, tick, seen.stacks);
            // A pilot already tracking the long wind-up has had time to prepare a
            // response. It still waits for two observations of the fixed line.
            int delay = reaction;
            if (p.shape == ETCH && seen.charging(reaction)) {
                int burn = Rework.amount(Rework.etchPower(self.kind, seen.stacks), 0, tick, false);
                delay = burn >= self.hp ? 2 : Math.max(2, reaction - 1);
            }
            if (age < delay && !desperate) continue;
            if (count == pulses.size()) pulses.add(new Pulse());
            pulses.get(count++).read(p);
            steps = Math.max(steps, Math.min(FOLLOW, (int) p.duration - age + 1));
        }
        return count > 0;
    }

    void evaluate(Duel.Fighter self, int tick, DefensePlan.Path path, double dx, double dz) {
        actor.reset(body, body.vx, body.vz);
        // The other pilot may already have submitted a velocity this tick.
        // Extrapolate the last visible displacement instead of reading that velocity.
        if (other.kind == Machine.HAMMER && seen.casting == Duel.SPECIAL && seen.windup < 8) {
            // Post-lock displacement already contains the leap. Recover the
            // visible drive component before applying the remaining impulse.
            double x = other.x - other.prevX - other.kickX / MotionState.DRAG;
            double z = other.z - other.prevZ - other.kickZ / MotionState.DRAG;
            // At contact the integrator splits the overlap equally. Our
            // observed displacement minus our own drive recovers that push.
            double contact = body.kind.bodyRadius + other.kind.bodyRadius + 0.55;
            if (square(body.x - other.x, body.z - other.z) <= contact * contact + 1e-6) {
                x += body.x - body.prevX - body.vx - body.kickX / MotionState.DRAG;
                z += body.z - body.prevZ - body.vz - body.kickZ / MotionState.DRAG;
            }
            double speed = Math.sqrt(square(x, z));
            double limit = other.kind.speed * 1.99 * 0.44;
            double scale = limit / Math.max(limit, speed);
            source.reset(other, x * scale, z * scale);
        } else {
            source.reset(other, seen.vx, seen.vz);
        }
        for (int i = 0; i < count; i++) pulses.get(i).model.finished = -1;
        marks = seen.stacks;
        int stunned = 0, boundUntil = 0, chillUntil = 0;
        boolean dashCancelled = false;
        int end = Math.min(Math.max(steps, path.duration), Duel.LIMIT - tick + 1);
        for (int i = 0; i < end; i++) {
            if (stunned > 0) {
                actor.vx = actor.vz = 0;
                stunned--;
            } else if (i < path.duration && !dashCancelled && i >= boundUntil && i >= chillUntil) {
                actor.accelerate(path.x, path.z, path.steering);
            } else {
                double pace = (i < boundUntil ? 0.76 : 1) * (i < chillUntil ? Pilot.CHILLED : 1);
                actor.accelerate(dx * pace, dz * pace, 0.21);
            }
            if (i >= 5) source.accelerate(0, 0, 0.21);
            MotionState.advance(actor, source);
            for (int j = 0; j < count; j++) {
                Pulse pulse = pulses.get(j);
                Projectile p = pulse.model;
                if (tick + i - p.fired > p.duration || !p.shape.sample(p, source, actor, tick + i)) continue;
                if (p.shape == SLAM && seen.casting == Duel.SPECIAL) {
                    // The opponent can still rotate our footprint on contact.
                    // Prefer spare clearance over grazing the predicted edge.
                    double margin = distance(actor, p.atX(p.duration), p.atZ(p.duration)) - p.radius;
                    double uncertainty = Math.max(0, 0.3 - Math.abs(margin)) * 100;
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
                path.worst += worst;
                applyMarks(p.shape);
                if (path.first == null) {
                    path.first = pulse.live;
                    path.delay = i + 1;
                    path.direct = damage;
                } else {
                    path.follow += damage;
                }
                if (p.shape == VORTEX) actor.pull(source.x, source.z, 0.62);
                else actor.recoil(p.shape == SLAM ? 0.94 : 0.045);
                if (p.shape == SLAM) {
                    path.stun = guarded ? 8 : 16;
                    stunned = path.stun - 1;
                    dashCancelled = true;
                } else if (p.shape == GRID) {
                    path.restricted = true;
                    boundUntil = i + 12;
                    dashCancelled |= path.move == DefensePlan.Move.DASH;
                } else if (p.shape == ICE) {
                    path.restricted = true;
                    chillUntil = i + 7;
                }
            }
            if (i + 1 == Math.min(path.duration, end)) {
                path.room = body.limit - Math.sqrt(square(actor.x, actor.z));
                path.gap = gap();
            }
        }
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
                return Rework.amount(Rework.etchPower(actor.kind, marks), 0, tick, false);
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
                armor = 0;
                break;
            case ELECTRIC: power = 6; break;
            case ICE: power = 20; break;
            case VORTEX: power = 12; break;
            case GRID:
                power = 8 + 6 * marks;
                if (marks >= 2) armor = 0;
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
                if (marks == 4) armor = Math.max(0, armor - 8);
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
