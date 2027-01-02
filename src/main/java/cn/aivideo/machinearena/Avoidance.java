package cn.aivideo.machinearena;

import java.util.ArrayList;
import java.util.List;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Movement.square;

/** A local forecast of visible attacks. The forecast never samples a live hit or changes its aim. */
final class Avoidance {
    private static final int HORIZON = 11;
    private static final double[] SLIDE = new double[HORIZON + 1];
    static {
        for (int i = 1; i <= HORIZON; i++) SLIDE[i] = 1 + Movement.DRAG * SLIDE[i - 1];
    }
    private static final double DIAGONAL = Math.sqrt(0.5);
    private static final double[] DIRECTIONS = { 1, DIAGONAL, 0, -DIAGONAL, -1, -DIAGONAL, 0, DIAGONAL };
    private final Movement body;
    private final Footprint pose;
    private final List<Window> windows = new ArrayList<>();
    private int count, walkTicks;
    private double moveX, moveZ;
    int reaction;

    Avoidance(Movement body) {
        this.body = body;
        pose = new Footprint(body.kind);
    }

    void drive(Duel.Fighter self, Duel.Fighter enemy, int tick, double dx, double dz) {
        if (body.dodge == 0 && body.guard == 0 && self.casting != Duel.SPECIAL) {
            if (walkTicks > 0 && self.bound == 0 && self.chill == 0) {
                walkTicks--;
                dx = moveX;
                dz = moveZ;
            } else {
                walkTicks = 0;
            }
            if (!enemy.shots.isEmpty() || body.pilot.expectMallet) decide(self, enemy, tick, dx, dz);
        }
        if (body.pilot.coordinated) {
            body.pilot.commit(self, enemy, tick, walkTicks > 0);
            if (self.casting == Duel.SPECIAL && body.cruise == null) {
                double factor = body.kind.kit == Loadout.LASER ? 0.18 : 0.44;
                dx *= factor;
                dz *= factor;
            }
        }
        if (body.course != null) {
            // A paid dash or sidestep owns this tick, including its telegraph.
            body.course.steer(self, enemy, tick);
            dx = body.course.vx();
            dz = body.course.vz();
        }
        if (self.kit.maneuver.active(tick)) self.kit.maneuver.drive(body, tick);
        else if (body.guard > 0) body.accelerate(dx * 0.34, dz * 0.34, 0.32);
        else if (body.dodge > 0) body.accelerate(moveX, moveZ, 0.72);
        else if (walkTicks > 0 && self.casting != Duel.SPECIAL) body.accelerate(moveX, moveZ, 0.27);
        else if (body.course != null || body.cruise != null) {
            body.vx = dx;
            body.vz = dz;
        } else body.accelerate(dx, dz, 0.21);
    }

    private void decide(Duel.Fighter self, Duel.Fighter enemy, int tick, double dx, double dz) {
        if (body.pilot.coordinated && (body.kind == Machine.HAMMER || enemy.kind.kit.melee())) {
            if (body.pilot.defense == null) body.pilot.defense = new DefensePlan(self, enemy);
            DefensePlan plan = body.pilot.defense;
            DefensePlan.Path path = plan.choose(enemy, tick, reaction, dx, dz, walkTicks > 0);
            if (path == null || path.move == DefensePlan.Move.CONTINUE) return;
            moveX = path.x;
            moveZ = path.z;
            walkTicks = 0;
            if (path.move == DefensePlan.Move.WALK) {
                walkTicks = path.duration;
                return;
            }
            if (path.move == DefensePlan.Move.DASH) {
                body.dodge = path.duration;
                Projectile threat = plan.paths[0].first;
                if (threat.fired < tick) threat.evaded = true;
                else body.pilot.evadedMalletAt = threat.fired;
            } else {
                body.guard = path.duration;
            }
            body.evadeIn = body.kind.kit.defenseDelay + (int) (body.random.getAsDouble() * 24);
            return;
        }
        count = 0;
        for (int i = 0; i < enemy.shots.size(); i++) {
            Projectile p = enemy.shots.get(i);
            // Retreating pilots and a spinning mixer can read a narrowing beam a tick sooner.
            boolean early = p.shape == ETCH && (self.kind.tactic == Tactic.KITE || self.kind.kit == Loadout.MIXER);
            int visible = body.cruise == null ? p.fired : p.visibleAt();
            if (p.finished >= 0 || tick - visible < (early ? reaction - 1 : reaction)) continue;
            if (count == windows.size()) windows.add(new Window());
            if (windows.get(count).predict(p, body, enemy.motion, tick)) count++;
        }
        if (count == 0) return;
        double risk = 0;
        Window primary = null;
        for (int i = 0; i < count; i++) {
            Window w = windows.get(i);
            double exposure = riskAt(w, enemy.motion, dx, dz, false);
            if (exposure == 0) continue;
            risk += exposure;
            if (primary == null || w.weight > primary.weight) primary = w;
        }
        if (primary == null) return;
        Observation rival = body.pilot.rival;
        boolean reserve = rival.energy >= 92 || rival.casting == Duel.SPECIAL;
        boolean ready = body.evadeIn == 0 && self.bound == 0;
        Loadout kit = self.kind.kit;
        if (ReturnGuard.covered(self, primary.shot, tick, primary.delay)) return;
        boolean useTool = body.cruise == null || self.kind == Machine.WIRE && self.kit.technique.ready(tick);
        if (ready && useTool && spendResource(self, enemy, tick, primary, risk)) {
            if (body.cruise != null) self.kit.technique.spend(tick, 90);
            body.evadeIn = kit.defenseDelay + (int) (body.random.getAsDouble() * 24);
            return;
        }
        boolean minor = primary.shot.part <= 0;
        boolean dash = ready && kit.dashTicks > 0 && (!minor || !reserve) && primary.delay >= 2;
        // Walking out of a field costs no cooldown. Do not turn away from every rapid melee hit.
        boolean canWalk = primary.delay >= 4 || primary.shot.shape.field();
        if (primary.shot.shape == SLAM && kit.guardTicks > 0) canWalk = false;
        double speed = self.kind.speed * (self.chill > 0 ? Pilot.CHILLED : 1) * (self.bound > 0 ? 0.76 : 1);
        if (body.course == null && body.cruise == null && canWalk && escape(enemy.motion, dx, dz, speed, risk, false)) {
            walkTicks = Math.min(primary.delay, 6);
            return;
        }
        if (!ready || minor && reserve) return;
        if (dash && escape(enemy.motion, dx, dz, speed * kit.dashSpeed, risk, true)) {
            primary.shot.evaded = true;
            walkTicks = 0;
            body.dodge = kit.dashTicks;
            body.evadeIn = kit.defenseDelay + (int) (body.random.getAsDouble() * 24);
            return;
        }
        if (body.cruise != null && (self.kind == Machine.MIXER || self.kind == Machine.ARC)) return;
        if (kit.guardTicks > 0 && (!minor || primary.shot.shape.disc() || self.hp < self.kind.health / 3)) {
            body.guard = kit.guardTicks;
            body.evadeIn = kit.defenseDelay + (int) (body.random.getAsDouble() * 24);
            walkTicks = 0;
        }
    }

    private boolean spendResource(Duel.Fighter self, Duel.Fighter enemy, int tick, Window threat, double risk) {
        AttackShape shape = threat.shot.shape;
        switch (self.kind) {
            case CUTTER:
                if (self.kit.stacks < 2 || threat.delay <= Maneuver.CUT_LEAD
                        || (shape != STORM && shape != SLAM && shape != ETCH && shape != GRID)) return false;
                if ((body.course != null || body.cruise != null) && TrialCourse.committedBlade(self)) return false;
                return evadeByTool(self, enemy, tick, threat, risk, null);
            case WIRE:
                if (threat.delay <= Maneuver.REEL_LEAD || shape.field()) return false;
                for (Projectile grid : self.shots) {
                    if (grid.shape == GRID && !grid.holding() && grid.fired < tick && grid.cutEdge < 0 && grid.finished < 0
                            && tick - grid.fired + Maneuver.REEL_LEAD + Maneuver.TRAVEL <= grid.duration) {
                        return evadeByTool(self, enemy, tick, threat, risk, grid);
                    }
                }
                return false;
            case MIXER:
                if (self.kit.stacks != 4) return false;
                boolean fracture = shape == SPRAY && body.pilot.rival.stacks >= 7
                    || shape == ICE && body.pilot.rival.stacks >= 6;
                if (!fracture && shape != SLAM) return false;
                walkTicks = 0;
                self.kit.lockShaft(tick);
                return true;
            case CRYO:
                if (self.kit.stacks < 4 || (shape != VORTEX && shape != SLAM)) return false;
                if (shape == VORTEX) {
                    if (!slideOutside(enemy, tick, threat)) return false;
                } else {
                    walkTicks = Math.min(8, threat.delay + 4);
                    moveX = -body.faceX * self.kind.speed;
                    moveZ = -body.faceZ * self.kind.speed;
                }
                self.kit.armor(tick);
                return true;
            default:
                return false;
        }
    }

    private boolean slideOutside(Duel.Fighter enemy, int tick, Window threat) {
        int first = tick + threat.delay - 1;
        int next = first + VORTEX.period;
        if (first < body.pilot.rival.lockUntil
                || next > threat.shot.fired + threat.shot.duration) return false;
        // Project the chassis through the first exposed pulse and the following sampling tick.
        int duration = next - tick + 1;
        double best = 0;
        double speed = body.kind.speed * body.kind.kit.dashSpeed;
        for (int direction = 2; direction <= 6; direction++) {
            double axial = DIRECTIONS[direction] * speed;
            double lateral = DIRECTIONS[(direction + 6) % 8] * speed;
            double dx = axial * body.faceX - lateral * body.faceZ;
            double dz = axial * body.faceZ + lateral * body.faceX;
            MotionState slide = new MotionState(body.kind, body.limit);
            MotionState rotor = new MotionState(enemy.kind, enemy.motion.limit);
            slide.reset(body, body.vx, body.vz);
            rotor.reset(enemy.motion, body.pilot.rival.vx, body.pilot.rival.vz);
            for (int step = 0; step < duration; step++) {
                slide.accelerate(dx, dz, 0.72);
                rotor.accelerate(rotor.faceX * enemy.kind.speed * 0.81, rotor.faceZ * enemy.kind.speed * 0.81, 0.21);
                MotionState.advance(slide, rotor);
            }
            double clearance = distance(slide, rotor.x, rotor.z) - threat.shot.radius;
            if (clearance <= best) continue;
            best = clearance;
            moveX = dx;
            moveZ = dz;
        }
        if (best <= 0) return false;
        walkTicks = 0;
        body.dodge = duration;
        return true;
    }

    // A shot can cross the cable machine after the centre has left the warning.
    // Check every swept step through the pull, including the wide corners as the chassis turns.
    private boolean hitsReel(Projectile p, Movement enemy, int tick, double x, double z) {
        MotionState wire = new MotionState(body.kind, body.limit);
        MotionState source = new MotionState(enemy.kind, enemy.limit);
        wire.reset(body, body.vx, body.vz);
        source.reset(enemy, body.pilot.rival.vx, body.pilot.rival.vz);
        Projectile model = new Projectile(p.fired, p.part, p.x, p.z, p.dx, p.dz, p.duration);
        model.shape = p.shape;
        model.radius = p.radius;
        model.travel = p.travel;
        int end = Math.min(16, p.fired + (int) p.duration - tick + 1);
        for (int i = 0; i < end; i++) {
            boolean moving = i >= Maneuver.REEL_LEAD && i < Maneuver.REEL_LEAD + Maneuver.TRAVEL;
            wire.vx = moving ? x / Maneuver.TRAVEL : 0;
            wire.vz = moving ? z / Maneuver.TRAVEL : 0;
            MotionState.advance(wire, source);
            if (model.shape.sample(model, source, wire, tick + i) && model.hit) return true;
        }
        return false;
    }

    private boolean evadeByTool(Duel.Fighter self, Duel.Fighter enemy, int tick, Window threat, double risk,
                                Projectile grid) {
        int lead = grid == null ? Maneuver.CUT_LEAD : Maneuver.REEL_LEAD;
        int best = -1;
        double lowest = risk - 0.2, bestX = 0, bestZ = 0;
        for (int i = 0; i < (grid == null ? 2 : 3); i++) {
            double side = i == 0 ? -1 : 1;
            double x = grid == null ? -side * body.faceZ * Maneuver.CUT_DISTANCE : postX(grid, i) - body.x;
            double z = grid == null ? side * body.faceX * Maneuver.CUT_DISTANCE : postZ(grid, i) - body.z;
            double len = Math.hypot(x, z);
            if (len < 1) continue;
            double factor = grid == null ? 1 : Math.min(1, Maneuver.REEL_DISTANCE / len);
            x *= factor;
            z *= factor;
            if (body.kind.hull.outerSquared(body.x + x, body.z + z, body.faceX, body.faceZ)
                    > body.arenaRadius * body.arenaRadius) continue;
            if (body.course != null && !body.course.canFinishCut(enemy, threat.shot, threat.delay, x, z)) continue;
            double score = 0;
            for (int n = 0; n < count; n++) {
                Window w = windows.get(n);
                if (grid != null && (w.shot.shape.disc() || w.shot.shape == BOLT)) {
                    if (hitsReel(w.shot, enemy.motion, tick, x, z)) score += w.weight;
                    continue;
                }
                int steps = Math.max(0, Math.min(Maneuver.TRAVEL, w.delay - lead));
                double scale = (double) steps / Maneuver.TRAVEL;
                if (crossesAt(w, enemy.motion, body.x + x * scale + body.kickX * SLIDE[w.delay],
                        body.z + z * scale + body.kickZ * SLIDE[w.delay])) score += w.weight;
            }
            if (score < lowest) {
                best = i;
                bestX = x;
                bestZ = z;
                lowest = score;
            }
        }
        if (best < 0) return false;
        walkTicks = 0;
        threat.shot.evaded = true;
        if (grid == null) {
            self.kit.stacks -= 2;
            self.signal(CombatEvent.Type.SIDECUT, tick, 0, body.x + bestX, body.z + bestZ);
        } else {
            // Unhook the nearer of the two leads attached to the chosen post.
            int before = (best + 2) % 3, after = (best + 1) % 3;
            int cutEdge = square(postX(grid, before) - body.x, postZ(grid, before) - body.z)
                < square(postX(grid, after) - body.x, postZ(grid, after) - body.z) ? before : best;
            // Salvage a damaged lead when it can reach the same safe post.
            int otherEdge = cutEdge == before ? best : before;
            if (!grid.frayed(cutEdge) && grid.frayed(otherEdge)) cutEdge = otherEdge;
            self.kit.maneuver.cut(grid, cutEdge, best);
        }
        self.kit.maneuver.start(self, tick, lead, bestX / Maneuver.TRAVEL, bestZ / Maneuver.TRAVEL);
        return true;
    }

    private boolean escape(Movement other, double dx, double dz, double speed, double risk, boolean dash) {
        double lowest = risk - 0.31;
        if (dash) {
            // A vortex can still pull us back before the next pulse. Reserve the dash for a clear exit.
            for (int i = 0; i < count; i++) {
                if (windows.get(i).shot.shape == VORTEX) lowest = Math.min(lowest, windows.get(i).weight - 0.31);
            }
        }
        boolean chosen = false;
        for (int dir = 0; dir < 8; dir++) {
            double f = DIRECTIONS[dir] * speed, s = DIRECTIONS[(dir + 6) % 8] * speed;
            double x = f * body.faceX - s * body.faceZ;
            double z = f * body.faceZ + s * body.faceX;
            // Prefer exits that continue the current plan and leave space for the next turn.
            double score = 0.16 * (1 - (dx * x + dz * z) / (speed * speed));
            double steps = dash ? body.kind.kit.dashTicks : 6;
            double rail = Math.sqrt(square(body.x + x * steps, body.z + z * steps)) - body.limit;
            if (rail > 1.5) continue;
            score += Math.max(0, rail + 2) * 0.12;
            for (int i = 0; i < count && score < lowest; i++) {
                Window w = windows.get(i);
                score += riskAt(w, other, x, z, dash);
            }
            if (score < lowest) {
                lowest = score;
                moveX = x;
                moveZ = z;
                chosen = true;
            }
        }
        return chosen;
    }

    private double riskAt(Window w, Movement other, double dx, double dz, boolean dash) {
        if (!crosses(w, other, dx, dz, dash)) return 0;
        Projectile p = w.shot;
        if (p.shape == SLAM && body.kind.kit.guardTicks == 0) {
            // A smaller hit near the outer edge is still worth a retreat.
            return w.weight - 0.69 * Math.max(0, Math.sqrt(square(pose.x - w.endX, pose.z - w.endZ)) - 2.4);
        }
        if (p.shape == VORTEX && !dash) {
            double separation = Math.sqrt(square(pose.x - other.x, pose.z - other.z));
            double margin = p.radius + body.kind.depth * 0.5 - separation;
            return margin < 2.2 ? w.weight : w.weight + 0.24 * margin;
        }
        return w.weight;
    }

    private boolean crosses(Window w, Movement other, double dx, double dz, boolean dash) {
        int time = w.delay;
        // Include turn inertia, the rail and the minimum separation of two rotating machines.
        double inertia = dash ? 0.39 : Math.min(2.65, time * 0.67);
        double x = body.x + body.vx * inertia + dx * (time - inertia) + body.kickX * SLIDE[time];
        double z = body.z + body.vz * inertia + dz * (time - inertia) + body.kickZ * SLIDE[time];
        return crossesAt(w, other, x, z);
    }

    private boolean crossesAt(Window w, Movement other, double x, double z) {
        int time = w.delay;
        pose.strips = body.strips;
        double ox = other.x + (other.x - other.prevX) * Math.min(5, time);
        double oz = other.z + (other.z - other.prevZ) * Math.min(5, time);
        double range = Math.sqrt(square(ox - x, oz - z));
        pose.faceX = range > 0 ? (ox - x) / range : body.faceX;
        pose.faceZ = range > 0 ? (oz - z) / range : body.faceZ;
        double separation = Math.max(range, MachineHull.contact(body, other));
        pose.x = ox - pose.faceX * separation;
        pose.z = oz - pose.faceZ * separation;
        double outer = body.kind.hull.outerSquared(pose.x, pose.z, pose.faceX, pose.faceZ);
        if (outer > body.arenaRadius * body.arenaRadius) {
            double factor = (body.arenaRadius - body.kind.hull.radius) / (Math.sqrt(outer) - body.kind.hull.radius);
            pose.x *= factor;
            pose.z *= factor;
        }
        Projectile p = w.shot;
        switch (p.shape) {
            case GRID: return GridHold.catches(p, pose);
            case VORTEX: case ROTOR: return distance(pose, ox, oz) <= p.radius;
            case SLAM: case STORM: case MALLET: case ELECTRIC: case ICE:
                return distance(pose, w.endX, w.endZ) <= p.radius;
            case SPRAY: return sector(pose, ox, oz, p.dx, p.dz, p.radius, p.shape.halfAngle());
            case SWEEP: case ECHO: case CROSS: case WHIP:
                return sector(pose, p.x, p.z, p.dx, p.dz, p.radius, p.shape.halfAngle());
            default: return line(pose, w.x, w.z, w.endX, w.endZ, p.radius) >= 0;
        }
    }

    /** Next sample for a field, closest pass for a missile, or the committed strike time. */
    private static final class Window {
        Projectile shot;
        int delay;
        double x, z, endX, endZ, weight;

        boolean predict(Projectile p, Movement body, Movement owner, int tick) {
            int age = tick - p.fired - 1;
            int left = (int) p.duration - age;
            if (left <= 0) return false;
            shot = p;
            delay = left;
            x = p.x;
            z = p.z;
            endX = p.atX(p.duration);
            endZ = p.atZ(p.duration);
            if (p.shape == GRID) {
                delay = Math.max(1, 1 - age);
            } else if (p.shape.period > 0) {
                delay = age < 0 ? 1 - age : 1 + (p.shape.period - age % p.shape.period) % p.shape.period;
            } else if (p.shape.disc() || p.shape == BOLT) {
                boolean back = p.shape == DISC_BACK;
                double vx = back ? (owner.x - x) / p.duration : p.dx;
                double vz = back ? (owner.z - z) / p.duration : p.dz;
                double fromX = x + vx * age, fromZ = z + vz * age;
                double speedSq = square(vx, vz);
                double nearest = ((body.x - fromX) * vx + (body.z - fromZ) * vz) / Math.max(0.001, speedSq);
                if (nearest < -1 || nearest > HORIZON + 5) return false;
                double arrival = nearest - (body.kind.depth * 0.5 + p.radius) / Math.sqrt(Math.max(0.001, speedSq));
                delay = Math.min(left, Math.max(1, (int) Math.ceil(arrival)));
                x = fromX + vx * (delay - 1);
                z = fromZ + vz * (delay - 1);
                endX = fromX + vx * Math.min(left, delay + 2);
                endZ = fromZ + vz * Math.min(left, delay + 2);
            }
            if (delay > left || delay > HORIZON) return false;
            weight = p.shape.locked() ? 8 : p.part > 0 ? 3 : 1;
            if (p.shape == ETCH || p.shape == SLAM) weight += 3;
            return true;
        }
    }
}
