package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Machine.*;

/** Score straight, shallow and full turns in either direction from one visible snapshot.
 * Each candidate uses its own motion states, including the actual moving hull and rail. */
final class RouteForecast {
    private static final int HORIZON = 24;
    private static final int[] TURNS = {0, -1, 1, -2, 2};
    private final Duel.Fighter self;
    private final Duel.Fighter enemy;
    private final Movement body;
    private final Observation seen;
    private final MotionState me, them;
    private final double[] sine = new double[5], cosine = new double[5];
    private final double speed;
    final double trim;
    private int tick, firstSwing, secondSwing;
    private int firstStorm;
    private boolean retreat;
    private Projectile grid, ice;
    private int[] returnTimes;
    private boolean[] counted;
    private double bladeX, bladeZ, bladeFaceX, bladeFaceZ, bladeRadius;

    RouteForecast(Duel.Fighter self, Duel.Fighter enemy, double speed) {
        this.self = self;
        this.enemy = enemy;
        this.speed = speed;
        body = self.motion;
        seen = body.pilot.rival;
        trim = self.kind.bodyRadius + enemy.kind.bodyRadius + 0.55;
        me = new MotionState(self.kind, body.limit);
        them = new MotionState(enemy.kind, enemy.motion.limit);
        for (int turn : TURNS) {
            double angle = Math.toRadians(Cruise.degrees(self.kind) * turn * 0.5);
            sine[turn + 2] = StrictMath.sin(angle);
            cosine[turn + 2] = StrictMath.cos(angle);
        }
    }

    double sin(int turn) { return sine[turn + 2]; }
    double cos(int turn) { return cosine[turn + 2]; }

    int choose(int now, double gap, double hx, double hz, int prior) {
        tick = now;
        int boost = self.kit.boost;
        firstSwing = (self.casting == Duel.NORMAL ? self.windup
            : self.recoveryLeft() + body.kind.kit.preparation(boost, self.kit.stacks)) + 1;
        secondSwing = firstSwing + self.kit.basicInterval();
        firstStorm = body.kind == CUTTER && enemy.kind == ARC && seen.charging(self.kind.tactic.reaction)
            && seen.castAge <= ARC.kit.windup - 10 ? seen.windup : 0;
        retreat = body.kind == CUTTER && boost == 0 && tick - self.lastStrike <= 7 && gap < 2;
        ice = active(ICE);
        grid = active(GRID);
        double best = Double.NEGATIVE_INFINITY;
        int selected = 0;
        for (int turn : TURNS) {
            double value = evaluate(hx, hz, turn);
            // A small advantage should not reverse an ongoing bend.
            if (turn == 0) value += 0.25;
            if (turn == prior) value += 0.35;
            if (turn * prior < 0) value -= 0.65;
            if (value > best + 1e-8) {
                best = value;
                selected = turn;
            }
        }
        return selected;
    }

    private Projectile active(AttackShape shape) {
        for (Projectile p : self.shots) {
            if (p.shape == shape && p.finished < 0 && p.fired < tick) return p;
        }
        return null;
    }

    private double evaluate(double hx, double hz, int turn) {
        double pace = speed * (self.chill > 0 ? Pilot.CHILLED : 1);
        if (body.kind == CUTTER && self.kit.boost > 0) pace *= 1.35;
        me.reset(body, hx * pace, hz * pace);
        them.reset(enemy.motion, seen.vx, seen.vz);
        // Observed velocity already includes recoil. Never add the rival's hidden impulse.
        them.kickX = them.kickZ = 0;
        double score = 0;
        double warningX = 0, warningZ = 0;
        boolean deflected = false;
        if (body.kind == CENTRIFUGE) resetDiscs();
        for (int step = 1; step <= HORIZON; step++) {
            if (!deflected && step <= 12) {
                double oldX = me.vx;
                me.vx = oldX * cos(turn) - me.vz * sin(turn);
                me.vz = oldX * sin(turn) + me.vz * cos(turn);
            }
            double lift = enemy.kind.lift(seen.casting, Math.max(0, seen.windup - step));
            BodyContact.advance(me, them, 0, lift, true);
            if (me.path.deflected) {
                deflected = true;
                if (me.path.rail) score -= 4;
                if (me.path.touch >= 0) score -= self.kind.kit.melee() ? 1 : 7;
            }
            if (body.kind == CUTTER) {
                score += swing(step);
                // The first visible charge paints our future position with no
                // lead. Cross it edge-on so the side cut can answer the second bolt.
                if (step == firstStorm - 10) {
                    warningX = me.x;
                    warningZ = me.z;
                }
                if (step == firstStorm) {
                    double margin = distance(me, warningX, warningZ) - 3.1;
                    score += 4 * Math.min(0.7, margin) + (margin > 0 ? 9 : 0);
                }
            }
            if (body.kind == CENTRIFUGE) score += discCrossings(step);
            score -= exposure(step);
            if (step % 6 == 0) score += position(step);
        }
        return score;
    }

    private double position(int step) {
        double distance = Math.sqrt(Movement.square(me.x - them.x, me.z - them.z));
        double gap = distance - trim;
        double forward = me.vx * me.faceX + me.vz * me.faceZ;
        double across = Math.abs(me.vz * me.faceX - me.vx * me.faceZ);
        double centre = Math.sqrt(Movement.square(me.x, me.z));
        double spare = me.arenaRadius - Math.sqrt(body.kind.hull.outerSquared(me.x, me.z, me.faceX, me.faceZ));
        double rail = Math.max(0, 3.5 - spare);
        double value;
        switch (body.kind) {
            case HAMMER:
                // Lead the visible escape, then keep the retreat lane covered.
                value = -Math.max(0, gap - 1) + (gap > 3 ? 5 * forward : 2 * across);
                if (seen.charging(body.kind.tactic.reaction) && gap < self.kit.basicReach()) value += 2;
                break;
            case CUTTER:
                // Keep both strokes in reach. A longer blade gives extra room, never a reason to run.
                double reach = self.kind.kit.reach(self.kit.boost - step);
                value = -2.0 * Math.max(0, gap - 2.5) - 2.4 * Math.max(0, 2.1 - gap) + 5.2 * across;
                if (gap > reach + 2.0) value += 3 * forward;
                if (retreat && step <= 12) value -= 1.5 * forward;
                break;
            case MIXER:
                value = -Math.max(0, gap - 1.5) + 5 * forward;
                if (gap < 3) value += 3 * across;
                break;
            case ARC:
                value = -0.75 * centre - 0.18 * Math.max(0, gap - 13);
                break;
            case LASER:
                // A faster shooter gains nothing from trading at maximum dispersion.
                double aim = enemy.kind.kit.melee() ? 14 : 9;
                value = -Math.max(0, aim - gap) - 0.8 * Math.max(0, gap - aim - 4);
                value += across * (tick - self.kit.lastFired < 14 ? 5 : 2);
                if (gap < aim - 3) value -= 6 * forward;
                value -= 0.09 * centre;
                break;
            case CRYO:
                value = -0.8 * Math.abs(gap - 9) + 2 * across;
                if (ice != null && tick + step <= ice.fired + ice.duration) {
                    double x = ice.x - me.x, z = ice.z - me.z;
                    double along = x * me.faceX + z * me.faceZ;
                    if (along > 0 && along < distance) {
                        value += Math.max(0, ice.radius - Math.abs(x * me.faceZ - z * me.faceX));
                    }
                }
                break;
            case WIRE:
                value = -0.65 * Math.abs(gap - 8.5) + 2 * across;
                if (grid != null && tick + step <= grid.fired + grid.duration) value += cable();
                break;
            case CENTRIFUGE:
                value = -0.6 * Math.abs(gap - 5.5) + 6 * across;
                break;
            default: throw new AssertionError(body.kind);
        }
        // Close the orbit in the late overclock when two ranged pilots
        // are exchanging misses at the limits of their weapons.
        if (tick >= Duel.OVERCLOCK && !body.kind.kit.melee() && !enemy.kind.kit.melee()) {
            double pressure = Math.min(1, (tick - Duel.OVERCLOCK) / 800.0);
            value -= 1.6 * pressure * Math.max(0, gap - 5);
        }
        return value - rail * (body.kind.kit.melee() ? 0.45 : 1.2);
    }

    private double swing(int step) {
        if (step == firstSwing || step == secondSwing) {
            bladeX = me.x;
            bladeZ = me.z;
            bladeFaceX = me.faceX;
            bladeFaceZ = me.faceZ;
            bladeRadius = trim + CUTTER.kit.reach(self.kit.boost - step) - enemy.kind.depth * 0.5;
            if (self.kit.boost > step && self.kit.stacks == 2 && step == firstSwing) me.recoil(-0.88);
        }
        if (step != firstSwing + 2 && step != secondSwing + 2) return 0;
        return sector(them, bladeX, bladeZ, bladeFaceX, bladeFaceZ, bladeRadius, SWEEP.halfAngle()) ? 9 : 0;
    }

    private double cable() {
        double x = me.x - grid.x, z = me.z - grid.z;
        double radius = Math.sqrt(Movement.square(x, z));
        double progress = x * gridX(grid, 0) + z * gridZ(grid, 0);
        double value = 0.44 * progress - 0.28 * Math.abs(radius - grid.radius - 2);
        // Reward a live segment between the casings, not crossing a dead cable.
        for (int i = 0; i < 3; i++) {
            if (i == grid.cutEdge) continue;
            double ax = postX(grid, i), az = postZ(grid, i);
            double bx = postX(grid, i + 1), bz = postZ(grid, i + 1);
            double sideA = (ax - me.x) * me.faceZ - (az - me.z) * me.faceX;
            double sideB = (bx - me.x) * me.faceZ - (bz - me.z) * me.faceX;
            if (sideA * sideB >= 0) continue;
            double alongA = (me.x - ax) * (bz - az) - (me.z - az) * (bx - ax);
            double alongB = (them.x - ax) * (bz - az) - (them.z - az) * (bx - ax);
            if (alongA * alongB < 0) return value + 3;
        }
        return value;
    }

    private void resetDiscs() {
        int size = self.shots.size();
        if (returnTimes == null || returnTimes.length < size) {
            returnTimes = new int[size + 5];
            counted = new boolean[returnTimes.length];
        }
        java.util.Arrays.fill(counted, 0, size, false);
    }

    // Outbound discs already have a fixed pivot. At the predicted pivot, start
    // the same return clock as AttackFactory, following our proposed route.
    private double discCrossings(int step) {
        double score = 0;
        for (int i = 0; i < self.shots.size(); i++) {
            Projectile p = self.shots.get(i);
            if (counted[i] || !p.shape.disc() || p.intercepted) continue;
            int age = tick + step - 1 - p.fired;
            double dx = p.x, dz = p.z;
            double duration = p.duration;
            if (p.shape == DISC_OUT) {
                if (p.fired + p.duration < tick) continue;
                age -= (int) p.duration;
                if (age < 0) continue;
                dx = p.atX(p.duration);
                dz = p.atZ(p.duration);
                if (age == 0) {
                    returnTimes[i] = AttackFactory.recallDuration(Math.hypot(me.x - dx, me.z - dz));
                    continue;
                }
                duration = returnTimes[i];
            } else if (p.finished >= 0) continue;
            if (age <= 0 || age > duration) continue;
            double x = dx + (me.prevX - dx) * (age - 1) / duration;
            double z = dz + (me.prevZ - dz) * (age - 1) / duration;
            double u = dx + (me.x - dx) * age / duration;
            double v = dz + (me.z - dz) * age / duration;
            if (age <= 4 && p.part == 0) score -= 1.45 * Math.min(7, distance(them, u, v));
            if (sweep(them, x, z, u, v, p.radius) >= 0) {
                counted[i] = true;
                score += age == 1 ? 6 : 22;
            }
        }
        return score;
    }

    private double exposure(int step) {
        double cost = 0;
        for (int i = 0; i < enemy.shots.size(); i++) {
            Projectile p = enemy.shots.get(i);
            if (p.finished >= 0 || tick - p.visibleAt() < self.kind.tactic.reaction) continue;
            int age = tick + step - 1 - p.fired;
            if (age <= 0 || age > p.duration) continue;
            if (p.shape == GRID) {
                if (GridHold.catches(p, me)) cost += 8;
                continue;
            }
            if (p.shape.period == 0 ? age != p.duration : (age - 1) % p.shape.period != 0) continue;
            switch (p.shape) {
                case VORTEX:
                    if (distance(me, them.x, them.z) <= p.radius) cost += 5;
                    break;
                case ICE: case ELECTRIC:
                    if (distance(me, p.x, p.z) <= p.radius) cost += body.kind == MIXER ? 12 : 7;
                    break;
                case STORM: case SLAM:
                    if (distance(me, p.atX(age), p.atZ(age)) <= p.radius) cost += 22;
                    break;
                case ETCH: case BEAM:
                    if (line(me, p.x, p.z, p.atX(age), p.atZ(age), p.radius) >= 0) cost += p.shape == ETCH ? 22 : 4;
                    break;
                default: break;
            }
        }
        return cost;
    }
}
