package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.CombatEvent.Type.*;

/** Independent combat-clock techniques. Rush, reel and recall use their existing motion/flight gates. */
final class Technique {
    private int readyAt = 30;
    private int slidingUntil = -1;
    private int iceUntil = -1;

    int remaining(int tick) {
        return Math.max(0, readyAt - tick);
    }

    boolean ready(int tick) {
        return tick >= readyAt;
    }

    void spend(int tick, int cooldown) {
        readyAt = tick + cooldown;
    }

    void choose(Duel.Fighter self, int tick, double gap) {
        Movement body = self.motion;
        if (!ready(tick) || self.stun > 0 || self.bound > 0 || body.dodge > 0 || body.guard > 0
                || self.casting != Duel.NONE || self.kit.maneuver.active(tick)) return;
        Observation seen = body.pilot.rival;
        boolean danger = seen.casting == Duel.SPECIAL || seen.casting == Duel.NORMAL && seen.windup <= 4;
        switch (self.kind) {
            case LASER:
                if (gap > 9 || self.kit.stacks >= 3 || (!danger && gap > 5)) return;
                if (!slide(self, tick, 0.3, 0.96)) return;
                self.kit.stacks++;
                self.signal(CALIBRATE, tick, 0);
                spend(tick, 115);
                break;
            case CUTTER:
                if (gap > self.kit.basicReach() + 2.5 || TrialCourse.committedBlade(self)) return;
                if (!slide(self, tick, -0.65, 0.78)) return;
                slidingUntil = tick + 3;
                self.signal(GLIDE, tick, 0);
                spend(tick, 82);
                break;
            case ARC:
                if (!danger && gap > 5) return;
                body.guard = self.kind.kit.guardTicks;
                self.signal(SHIELD, tick, 0);
                spend(tick, 116);
                break;
            case MIXER:
                if (gap > 5.5 || !danger && self.kit.stacks == 0) return;
                self.kit.lockShaft(tick);
                spend(tick, 94);
                break;
            case WIRE:
                for (Projectile grid : self.shots) {
                    if (grid.shape != GRID || grid.holding() || grid.cutEdge >= 0 || grid.finished >= 0) continue;
                    int age = tick - grid.fired;
                    if (age < 22 || age + Maneuver.REEL_LEAD + Maneuver.TRAVEL > grid.duration) continue;
                    if (age >= 64 || grid.frayed(0) || grid.frayed(1) || grid.frayed(2)) {
                        if (reel(self, grid, tick)) break;
                    }
                }
                break;
            case CRYO:
                if (gap > 5.5 || !slide(self, tick, 1.04, 0.2)) return;
                iceUntil = tick + 5;
                self.signal(VENT, tick, 0);
                spend(tick, 105);
                break;
            default: break;
        }
    }

    private boolean reel(Duel.Fighter self, Projectile grid, int tick) {
        Movement m = self.motion;
        double best = 0, dx = 0, dz = 0;
        int post = -1;
        for (int i = 0; i < 3; i++) {
            double x = postX(grid, i) - m.x, z = postZ(grid, i) - m.z;
            double distance = Math.hypot(x, z);
            if (distance < 3) continue;
            double scale = Math.min(1, Maneuver.REEL_DISTANCE / distance);
            x *= scale;
            z *= scale;
            if (m.kind.hull.outerSquared(m.x + x, m.z + z, m.faceX, m.faceZ)
                    > m.arenaRadius * m.arenaRadius) continue;
            double lateral = Math.abs(x * m.faceZ - z * m.faceX);
            double score = lateral + 0.3 * (x * m.faceX + z * m.faceZ);
            if (score > best) {
                best = score;
                post = i;
                dx = x;
                dz = z;
            }
        }
        if (post < 0) return false;
        int prior = (post + 2) % 3;
        self.kit.maneuver.cut(grid, grid.frayed(prior) ? prior : post, post);
        self.kit.maneuver.start(self, tick, Maneuver.REEL_LEAD, dx / Maneuver.TRAVEL, dz / Maneuver.TRAVEL);
        spend(tick, 90);
        return true;
    }

    private boolean slide(Duel.Fighter self, int tick, double retreat, double lateral) {
        Movement m = self.motion;
        double side = m.x * m.faceZ - m.z * m.faceX;
        double cross = Math.copySign(lateral, side == 0 ? 1 : side);
        double x = -m.faceX * retreat - m.faceZ * cross;
        double z = -m.faceZ * retreat + m.faceX * cross;
        if (m.kind.hull.outerSquared(m.x + x * 2, m.z + z * 2, m.faceX, m.faceZ)
                > m.arenaRadius * m.arenaRadius) return false;
        self.kit.maneuver.start(self, tick, 0, x, z);
        return true;
    }

    void afterMove(Duel.Fighter self, Movement rival, AttackFactory attacks, int tick) {
        if (self.stun > 0 || self.bound > 0) {
            slidingUntil = iceUntil = -1;
            return;
        }
        if (tick == slidingUntil && self.kit.maneuver.active(tick)) {
            attacks.swing(SWEEP, rival, tick, 0, 2, self.kit.basicReach(), 1);
        }
        if (tick <= iceUntil && (iceUntil - tick) % 2 == 1) {
            attacks.trail(tick);
        }
    }
}
