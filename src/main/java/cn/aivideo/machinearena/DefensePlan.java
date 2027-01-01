package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** Compare legal exits in points of durability. Only comparable risks compete
 * on the chance of landing the next attack. All timings are combat ticks. */
final class DefensePlan {
    private static final double WALL_COST = 7;

    enum Move { CONTINUE, WALK, DASH, GUARD }

    static final class Path {
        Move move;
        double x, z, steering, gap, room, risk, control, cooldown, position, counter, edgeRisk;
        int duration, roomAt, delay, direct, follow, worst, stun, strike, reply, beforeAttack, guardStart;
        double attackGap;
        boolean spentStack;
        boolean restricted, lethal;
        Projectile first;

        void reset(Move move, double x, double z, double steering, int duration) {
            this.move = move;
            this.x = x;
            this.z = z;
            this.steering = steering;
            this.duration = duration;
            first = null;
            delay = direct = follow = worst = stun = beforeAttack = 0;
            restricted = lethal = false;
            attackGap = -1;
            spentStack = false;
            strike = reply = guardStart = -1;
            control = cooldown = position = counter = risk = edgeRisk = 0;
        }

        boolean active() { return move == Move.DASH || move == Move.GUARD; }
    }

    private static final double[] COS = new double[16], SIN = new double[16];
    static {
        for (int i = 0; i < 16; i++) {
            COS[i] = Math.cos(i * Math.PI / 8);
            SIN[i] = Math.sin(i * Math.PI / 8);
        }
    }

    private final Duel.Fighter self;
    private final Movement body;
    private final Loadout kit;
    private final Observation rival;
    private final ThreatForecast forecast;
    private double dx, dz;
    private int tick, recovery;
    final Path[] paths = new Path[36];
    int count, evaluated = -1, selected, counterUntil;
    // For isolated replays of another legal exit. Normally no override is installed.
    int forceAt = -1, forced, holdThrough = -1;
    int ignoreCounterAt = -1, flipWaitAt = -1;

    DefensePlan(Duel.Fighter self, Duel.Fighter enemy) {
        this.self = self;
        body = self.motion;
        kit = self.kind.kit;
        rival = body.pilot.rival;
        forecast = new ThreatForecast(body, enemy.motion);
        for (int i = 0; i < paths.length; i++) paths[i] = new Path();
    }

    Path choose(Duel.Fighter enemy, int now, int reaction, double x, double z, boolean walking) {
        if (!forecast.read(self, enemy, now, reaction)) return null;
        tick = evaluated = now;
        recovery = Rules.REWORK.recoveryTime(tick, self.chill, self.recoveryLeft());
        count = selected = 0;
        dx = x;
        dz = z;
        Path original = test(Move.CONTINUE, dx, dz, walking ? 0.27 : 0.21, ThreatForecast.HORIZON);
        if (original.first == null) return original;

        double speed = self.kind.speed * (self.chill > 0 ? Pilot.CHILLED : 1) * (self.bound > 0 ? 0.76 : 1);
        directions(Move.WALK, speed, 0.27, Math.min(6, original.delay));
        if (body.evadeIn == 0 && self.bound == 0 && now > holdThrough) {
            if (kit.dashTicks > 0) directions(Move.DASH, speed * kit.dashSpeed, 0.72, kit.dashTicks);
            if (kit.guardTicks > 0) test(Move.GUARD, dx * 0.34, dz * 0.34, 0.32, kit.guardTicks);
        }
        weighRoomAfterSlam(original);
        int free = 0;
        for (int i = 1; i < count; i++) {
            if (!paths[i].active() && safer(paths[i], paths[free])) free = i;
        }
        int safest = free;
        for (int i = 1; i < count; i++) {
            Path p = paths[i];
            if (!p.active() || !worthSpending(paths[free], p)) continue;
            if (safer(p, paths[safest])) safest = i;
        }
        selected = safest;
        preferCounter(enemy, paths[safest], paths[free]);
        if (tick == forceAt) {
            if (forced < 0 || forced >= count) throw new IllegalArgumentException("Unavailable defensive route");
            selected = forced;
        }
        Path result = paths[selected];
        // A sliding hammer needs the landing before the planned follow-up.
        // A raised guard can attack whenever recovery and reach permit it.
        boolean hold = result.move == Move.DASH;
        if (tick == flipWaitAt) hold = !hold;
        if (result.counter > 0 && result.active() && hold) counterUntil = tick + result.duration;
        return result;
    }

    // Position has less time to pay off if even the best exit leaves us
    // within one ordinary blow of defeat. Use one scale for every exit.
    private void weighRoomAfterSlam(Path original) {
        if (original.first.shape != AttackShape.SLAM) return;
        int bestHp = 0;
        for (int i = 0; i < count; i++) {
            Path path = paths[i];
            if (path.first != original.first || path.stun == 0) return;
            bestHp = Math.max(bestHp, self.hp - path.direct - path.follow);
        }
        int landing = tick + original.delay - 1;
        int reply = landing + Loadout.HAMMER.interval / 2 + basicTime(Loadout.HAMMER);
        int damage = Rework.malletDamage(self.kind, rival.stacks, reply);
        if (bestHp == 0 || (reply <= Duel.LIMIT && bestHp >= damage)) return;
        double scale = reply > Duel.LIMIT ? 0 : (double) bestHp / damage;
        for (int i = 0; i < count; i++) {
            Path path = paths[i];
            // Only recoil after the shared position sample can still carry
            // the stunned fighter into the wall before the duel ends.
            int lastPush = Math.min(path.stun - 1, Duel.LIMIT - landing);
            int elapsed = Math.min(lastPush, path.roomAt - path.delay);
            double drag = MotionState.DRAG;
            double remaining = Rework.SLAM_RECOIL * (Math.pow(drag, elapsed)
                - Math.pow(drag, lastPush)) / (1 - drag);
            double wall = WALL_COST * Math.max(0, remaining - path.room);
            double discount = Math.max(0, path.position - wall) * (1 - scale);
            path.risk -= discount;
            path.position -= discount;
        }
    }

    private boolean worthSpending(Path free, Path paid) {
        if (free.lethal != paid.lethal) return free.lethal;
        if (free.worst >= self.hp && paid.worst < self.hp) return true;
        return free.risk - paid.risk >= self.kind.health * 0.010;
    }

    private boolean safer(Path candidate, Path current) {
        if (candidate.lethal != current.lethal) return !candidate.lethal;
        if ((candidate.worst >= self.hp) != (current.worst >= self.hp)) return candidate.worst < self.hp;
        if (candidate.lethal && candidate.worst != current.worst) return candidate.worst < current.worst;
        return candidate.risk < current.risk - 1e-6 || preferExit(candidate, current);
    }

    // Resolve equal risks by the visible threat and trajectory, not the order
    // of directions in the candidate array.
    private boolean preferExit(Path candidate, Path current) {
        if (candidate.move != Move.DASH || current.move != Move.DASH
                || candidate.worst != current.worst || Math.abs(candidate.risk - current.risk) > 1e-6) return false;
        Projectile threat = paths[0].first;
        if (threat.shape == AttackShape.SLAM && candidate.worst == 0) {
            return (candidate.x - current.x) * dx + (candidate.z - current.z) * dz > 1e-6;
        }
        if (threat.shape != AttackShape.BEAM) return false;
        // A second pulse ready before landing loses power at long range.
        if (rival.casting == Duel.NONE && rival.recovery <= candidate.duration + 1 && rival.energy < Duel.MAX_EU) {
            double weaker = Rework.dispersion(candidate.gap) - Rework.dispersion(current.gap);
            if (Math.abs(weaker) > 1e-6) return weaker > 0;
        }
        double side = threat.dx * (body.z - threat.z) - threat.dz * (body.x - threat.x);
        double a = threat.dx * candidate.z - threat.dz * candidate.x;
        double b = threat.dx * current.z - threat.dz * current.x;
        if (Math.abs(side) < 1e-6) return Math.abs(a) > Math.abs(b) + 1e-6;
        return (a - b) * Math.signum(side) > 1e-6;
    }

    private void directions(Move move, double speed, double steering, int duration) {
        for (int i = 0; i < 16; i++) {
            double x = speed * (COS[i] * body.faceX - SIN[i] * body.faceZ);
            double z = speed * (COS[i] * body.faceZ + SIN[i] * body.faceX);
            test(move, x, z, steering, duration);
        }
        Projectile p = paths[0].first;
        if (p.shape != AttackShape.SLAM && p.shape != AttackShape.STORM) return;
        double x = body.x - p.atX(p.duration), z = body.z - p.atZ(p.duration);
        double range = Math.sqrt(square(x, z));
        if (range > 0.01) test(move, speed * x / range, speed * z / range, steering, duration);
    }

    private Path test(Move move, double x, double z, double steering, int duration) {
        Path path = paths[count++];
        path.reset(move, x, z, steering, duration);
        forecast.evaluate(self, tick, path, dx, dz, recovery);
        path.lethal = path.direct + path.follow >= self.hp;
        path.control = path.stun * 1.6 + (path.restricted ? 7 : 0);
        path.position = Math.max(0, 3 - path.room) * 2;
        if (path.stun > 0 && path.room < 4) {
            // A narrow exit under overclock is worse when the next basic hits harder.
            // Only price the excess damage once; closing the final block can trap us.
            int base = Loadout.HAMMER.power;
            int reply = Rework.amount(base, self.kind.armor, tick + path.delay + path.stun, true);
            double pressure = Math.max(0, reply - base) * 0.05;
            path.position += (4 - path.room) * WALL_COST + Math.min(1, 4 - path.room) * pressure;
        }
        if (path.move == Move.WALK && kit == Loadout.HAMMER && path.direct > 0) {
            // A tiny decrease in pulse intensity is not worth breaking pursuit.
            path.position += 3;
        }
        if (path.active()) {
            boolean minor = paths[0].first.part <= 0;
            boolean reserve = rival.energy >= 92 || rival.casting == Duel.SPECIAL;
            path.cooldown = minor && reserve ? self.kind.health * 0.045 : 2;
        }
        path.risk = path.direct + path.follow + path.control + path.cooldown + path.position + path.edgeRisk;
        return path;
    }

    private void preferCounter(Duel.Fighter enemy, Path safest, Path free) {
        if (safest.worst >= self.hp || self.casting != Duel.NONE || self.energy() == Duel.MAX_EU) return;
        HammerPlan hammer = body.pilot.hammer;
        boolean canWalkAndFire = body.pilot.inBasicRange(self, enemy)
            && (hammer == null || !hammer.savingSwing(self) && !hammer.waitForContact);
        double best = safest.risk;
        for (int i = 1; i < count; i++) {
            Path p = paths[i];
            if (p.worst >= self.hp || p.stun > 0 || p.restricted || p.room < 1
                || p.risk > safest.risk + self.kind.health * 0.005) continue;
            // A walk can run alongside an ordinary attack. Only redirect the
            // current approach for a walk that really gets clear of the shot.
            if (!p.active() && p.worst > 0) continue;
            if (p.active() && !worthSpending(free, p)) continue;
            int start = Math.max(p.duration, recovery);
            if (p.move == Move.GUARD) {
                if (p.guardStart < 0) continue;
                start = p.guardStart;
            } else if (p.move == Move.DASH && kit == Loadout.HAMMER) {
                if (p.attackGap < 0 || p.attackGap > self.kit.basicReach(p.beforeAttack, p.spentStack)) continue;
            } else {
                if (p.gap > self.kit.basicReach(p.beforeAttack, false)) continue;
                if (!p.active() && canWalkAndFire) start = recovery;
            }
            // The hit that we plan to block can itself fill the special meter.
            if (self.kit.fullBeforeAttack(start, p.beforeAttack)) continue;
            p.strike = start + kit.preparation(self.kit.boost, self.kit.stacks) + flight(kit);
            if (tick + p.strike > Duel.LIMIT) continue;
            Loadout other = enemy.kind.kit;
            int ready = Math.max(0, rival.recovery - 1);
            if (rival.casting == Duel.SPECIAL) ready = rival.windup - 1 + other.interval / 2;
            if (rival.casting == Duel.NORMAL) ready = rival.windup - 1 + other.interval(rival.boost, rival.stacks)
                - other.preparation(rival.boost, rival.stacks);
            double reach = other == Loadout.HAMMER && rival.stacks > 0 ? other.reach + 2 : other.reach(rival.boost);
            int ingress = (int) Math.ceil(Math.max(0, p.gap - reach) / (enemy.kind.speed * 1.4));
            // A pursuer can close distance during the walk as well.
            int entry = ingress;
            if (p.move == Move.DASH && ingress > 0) entry += p.duration;
            p.reply = Math.max(ready, entry)
                + other.preparation(rival.boost, rival.stacks) + flight(other);
            if (p.strike >= p.reply) continue;
            // A grazing slam can stun us through the whole counter window.
            // Discount the reply as the estimated clearance falls below 0.3.
            double confidence = 1 - Math.max(0, p.edgeRisk) / ThreatForecast.EDGE_COST;
            p.counter = confidence * Math.min(kit.power * 0.55, (p.reply - p.strike) * 2.0);
            if (tick == ignoreCounterAt) continue;
            double net = p.risk - p.counter;
            if (net < best - 1e-6 || Math.abs(net - best) <= 1e-6 && preferExit(p, paths[selected])) {
                selected = i;
                best = net;
            }
        }
    }

    static int basicTime(Loadout loadout) {
        return loadout.preparation(0, 0) + flight(loadout);
    }

    static int flight(Loadout loadout) {
        return loadout == Loadout.LASER ? 3 : loadout == Loadout.HAMMER ? 1 : 2;
    }
}
