package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** Compare legal exits in points of durability. Only comparable risks compete
 * on the chance of landing the next attack. All timings are combat ticks. */
final class DefensePlan {
    enum Move { CONTINUE, WALK, DASH, GUARD }

    static final class Path {
        Move move;
        double x, z, steering, gap, room, risk, control, cooldown, position, counter, edgeRisk;
        int duration, delay, direct, follow, worst, stun, strike, reply;
        boolean restricted, lethal;
        Projectile first;

        void reset(Move move, double x, double z, double steering, int duration) {
            this.move = move;
            this.x = x;
            this.z = z;
            this.steering = steering;
            this.duration = duration;
            first = null;
            delay = direct = follow = worst = stun = 0;
            restricted = lethal = false;
            strike = reply = -1;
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
    private int tick;
    final Path[] paths = new Path[36];
    int count, evaluated = -1, selected, counterUntil;
    // For isolated replays of another legal exit. Normally no override is installed.
    int forceAt = -1, forced, holdThrough = -1;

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
        if (result.counter > 0 && result.active()) counterUntil = tick + result.duration;
        return result;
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
        return candidate.risk < current.risk - 1e-6;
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
        forecast.evaluate(self, tick, path, dx, dz);
        path.lethal = path.direct + path.follow >= self.hp;
        path.control = path.stun * 1.6 + (path.restricted ? 7 : 0);
        path.position = Math.max(0, 3 - path.room) * 2;
        if (path.stun > 0) path.position += Math.max(0, 4 - path.room) * 7;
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
        double best = safest.risk;
        for (int i = 1; i < count; i++) {
            Path p = paths[i];
            if (p.worst >= self.hp || p.stun > 0 || p.restricted || p.room < 1
                || p.risk > safest.risk + self.kind.health * 0.005) continue;
            // A walk can run alongside an ordinary attack. Only redirect the
            // current approach for a walk that really gets clear of the shot.
            if (!p.active() && p.worst > 0) continue;
            if (p.active() && !worthSpending(free, p)) continue;
            if (p.gap > self.kit.reach()) continue;
            int recovery = Rules.REWORK.recoveryTime(tick, self.chill, self.recoveryLeft());
            int start = Math.max(p.duration, recovery);
            if (self.kit.naturalDelay() <= start) continue;
            p.strike = start + kit.preparation(self.kit.boost, self.kit.stacks) + flight(kit);
            if (tick + p.strike > Duel.LIMIT) continue;
            Loadout other = enemy.kind.kit;
            int ready = Math.max(0, rival.recovery - 1);
            if (rival.casting == Duel.SPECIAL) ready = rival.windup - 1 + other.interval / 2;
            if (rival.casting == Duel.NORMAL) ready = rival.windup - 1 + other.interval(rival.boost, rival.stacks)
                - other.preparation(rival.boost, rival.stacks);
            double reach = other == Loadout.HAMMER && rival.stacks > 0 ? other.reach + 2 : other.reach(rival.boost);
            int ingress = (int) Math.ceil(Math.max(0, p.gap - reach) / (enemy.kind.speed * 1.4));
            p.reply = Math.max(ready, ingress == 0 ? 0 : p.duration + ingress)
                + other.preparation(rival.boost, rival.stacks) + flight(other);
            if (p.strike >= p.reply) continue;
            p.counter = Math.min(kit.power * 0.55, (p.reply - p.strike) * 2.0);
            if (p.risk - p.counter < best) {
                selected = i;
                best = p.risk - p.counter;
            }
        }
    }

    private static int flight(Loadout loadout) {
        return loadout == Loadout.LASER ? 5 : 2;
    }
}
