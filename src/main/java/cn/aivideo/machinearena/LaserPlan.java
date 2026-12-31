package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** The laser commits to a world-space exit, so the opponent cannot turn its
 * retreat into a spiral by changing the bearing every tick. */
final class LaserPlan {
    enum Mode { SEARCH, FIRE, WITHDRAW, CROSS, EVADE, POSITION, FOCUS }

    interface Review {
        void route(double x, double z, double range, double exit, double fire, double center, double flow,
                   double score);
    }

    private static final double[] COS = new double[16], SIN = new double[16];
    static {
        for (int i = 0; i < 16; i++) {
            COS[i] = Math.cos(i * Math.PI / 8);
            SIN[i] = Math.sin(i * Math.PI / 8);
        }
    }

    private final Movement body;
    private final Observation rival;
    private int pressedFor, expectBasicAt = -1;
    private boolean lifting, stayMobile;
    int ignoreClosureAt = -1; // Isolate one observed cut in a replay.
    private int burst, rest, crossing, crossRest, nextReview, committed, fullAt = -1;
    private double gap, room, pace, headingX, headingZ, bestX, bestZ, bias;
    private double chaseX, chaseZ, reach, separation;
    boolean shifting;
    private boolean settingUp;
    private double closedX, closedZ;
    int diverted = -1000;
    double dx, dz, contact, score;
    int margin, changed = -1;
    Mode mode = Mode.SEARCH;
    Review review;

    LaserPlan(Movement body, Observation rival) {
        this.body = body;
        this.rival = rival;
    }

    private static double unit(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private double travelTime(Machine opponent, int tick) {
        if (gap <= reach) return 0;
        double closing = (body.vx - rival.vx) * body.faceX + (body.vz - rival.vz) * body.faceZ;
        double chase = opponent.speed * 1.4;
        double toGo = gap - reach;
        double eta = toGo / Math.max(chase, closing);
        if (opponent == Machine.HAMMER && (tick - rival.rushSeen >= 48 || tick - rival.rushSeen < 9)) {
            double surge = opponent.speed * 1.99;
            eta = Math.min(eta, Math.min(toGo, 10 * surge) / surge + Math.max(0, toGo - 10 * surge) / chase);
        }
        return eta;
    }

    // A mallet is a plausible next move when the hammer is ready and
    // close. Avoid committing to a charge on that forecast if it could
    // kill us. Spending the visible gauge invalidates the prediction.
    private void anticipateMallet(Duel.Fighter self, int tick) {
        boolean expected = tick == expectBasicAt && rival.energy == rival.lastFreeEnergy;
        lifting = expected || rival.casting == Duel.NORMAL && rival.basicAge >= 2;
        int impact = tick + DefensePlan.basicTime(Loadout.HAMMER);
        stayMobile = expected && self.hp <= Rework.malletDamage(self.kind, rival.stacks, impact - 1);
        if (lifting || rival.casting == Duel.SPECIAL || rival.stun > 1 || rival.recovery > 1 || gap > reach) return;
        if (rival.energy < Duel.MAX_EU || self.hp <= Rework.malletDamage(self.kind, rival.stacks, impact)) {
            expectBasicAt = tick + 1;
        }
    }

    void steer(Duel.Fighter self, Duel.Fighter enemy, double distance, int tick, boolean ready,
               boolean charging, double variation, int flank) {
        gap = distance;
        room = body.limit - Math.sqrt(square(body.x, body.z));
        separation = body.kind.bodyRadius + enemy.kind.bodyRadius + 0.55;
        reach = enemy.kind.kit.reach(rival.boost);
        if (enemy.kind == Machine.HAMMER && rival.stacks > 0) reach += 2;
        if (enemy.kind == Machine.HAMMER) anticipateMallet(self, tick);
        contact = travelTime(enemy.kind, tick);
        if (gap > reach) contact = Math.max(contact, Math.max(rival.stun, rival.guard) - 1);
        if (self.energy() < 100) fullAt = -1;
        else if (fullAt < 0) fullAt = tick;
        shifting = tick - self.kit.lastFired <= 16;
        settingUp = self.energy() >= 85;
        if (burst > 0) burst--;
        if (rest > 0) rest--;
        if (crossing > 0) crossing--;
        if (crossRest > 0) crossRest--;

        pressedFor = gap <= enemy.kind.kit.reach ? pressedFor + 1 : 0;
        boolean pressed = contact < 16;
        boolean opening = rival.casting == Duel.NORMAL || tick - rival.rushSeen < 33
            || rival.stun > 0 || rival.recovery > 12 || gap > 4;
        if (enemy.kind == Machine.HAMMER) {
            opening = rival.guard > 5 || rival.casting == Duel.NORMAL && rival.basicAge >= 2 && rival.windup <= 1
                || rival.recovery >= 21 || tick - rival.rushSeen < 38 && gap >= 2.5;
        }
        // Do not lose a fourth escape window to the same basic attack cadence.
        boolean mobile = ready || pressedFor >= 3 * Loadout.LASER.interval
            && self.casting == Duel.NORMAL && body.guard == 0 && body.dodge == 0;
        if (mobile && self.bound == 0 && crossRest == 0 && pressed && gap < 11 && rest == 0 && opening && room > 7
                && (!settingUp || self.energy() == 100)) {
            crossing = 20 + (int) (body.random.getAsDouble() * 13);
            crossRest = crossing + 18 + (int) (body.random.getAsDouble() * 27);
            nextReview = tick;
        }
        if (mobile && rest == 0 && contact < 19 && crossing >= 7
                && (gap > 1 || crossing < 17 || charging || rival.guard > 5)) {
            burst = 12;
            rest = 68;
            nextReview = tick;
        }
        pace = body.kind.speed;
        if (burst > 0) pace *= 1.72;
        if (crossing > 0 && self.bound == 0 && self.casting != Duel.SPECIAL) pace *= 1.58;
        if (self.bound > 0) pace *= 0.76;
        if (self.chill > 0) pace *= Pilot.CHILLED;

        if (self.casting == Duel.SPECIAL) mode = Mode.FOCUS;
        else if (body.dodge > 0) mode = Mode.EVADE;
        else if (crossing > 0 || room < 2) mode = Mode.CROSS;
        else if (self.energy() >= 85) mode = Mode.POSITION;
        else if (contact <= 19) mode = Mode.WITHDRAW;
        else mode = gap >= 8 ? Mode.FIRE : Mode.SEARCH;

        if (tick != ignoreClosureAt && changed >= 0 && tick - diverted > 14 && self.casting != Duel.SPECIAL && body.dodge == 0
                && enemy.kind == Machine.HAMMER && closingLane(enemy.motion)) {
            closedX = headingX;
            closedZ = headingZ;
            diverted = tick;
        }
        boolean urgent = diverted == tick || room < 2 && body.x * headingX + body.z * headingZ > 0
            || blocked(enemy, tick, headingX, headingZ);
        if (urgent || tick >= nextReview || self.kit.lastFired == tick - 1) {
            bias = variation * 0.6;
            choose(enemy, tick, flank, urgent);
            nextReview = tick + (fullAt >= 0 ? 6 : 4);
        }
        dx = headingX * pace;
        dz = headingZ * pace;
        // Once the hammer has committed to the observed line, brake across
        // that line. This uses the wind-up cue and our own momentum only.
        if (enemy.kind == Machine.HAMMER && rival.charging(4) && rival.windup <= 8
            && body.evadeIn == 0 && body.dodge == 0 && self.casting != Duel.SPECIAL) {
            double speed = Math.sqrt(square(body.vx, body.vz));
            if (speed > 0.24) {
                dx = -body.vx * pace / speed;
                dz = -body.vz * pace / speed;
            }
        }
    }

    private boolean closingLane(Movement other) {
        // Only visible lateral progress toward our lane counts. A head-on chase
        // or being pushed against the rail is not an interception signal.
        double lateral = headingZ * body.faceX - headingX * body.faceZ;
        double across = rival.vz * body.faceX - rival.vx * body.faceZ;
        if (gap > 10 || lateral * across < 0.13) return false;
        double x = body.x + 4 * body.vx + 8 * headingX * pace - other.x - 12 * rival.vx;
        double z = body.z + 4 * body.vz + 8 * headingZ * pace - other.z - 12 * rival.vz;
        double threshold = separation + Math.min(gap + 0.5, reach + 0.75);
        return square(x, z) <= threshold * threshold;
    }

    private void choose(Duel.Fighter enemy, int tick, int flank, boolean urgent) {
        // Extrapolate the observed advance for a short interval. Further ahead,
        // allow for the pursuer turning toward us rather than running straight on.
        chaseX = enemy.motion.x + rival.vx * 11;
        chaseZ = enemy.motion.z + rival.vz * 11;
        score = -Double.MAX_VALUE;
        double current = changed < 0 ? -10 : evaluate(headingX, headingZ, enemy, tick);
        int best = 0;
        for (int i = 0; i < 16; i += 2) {
            int index = (i * flank) & 15;
            if (test(index, enemy, tick)) best = index;
        }
        test((best + 1) & 15, enemy, tick);
        test((best + 15) & 15, enemy, tick);
        if (changed >= 0 && !urgent && current >= 0 && (tick < committed || score < current * 1.10)) {
            score = current;
            return;
        }
        if (score < 0) {
            double length = Math.max(1, Math.sqrt(square(body.x, body.z)));
            bestX = -body.x / length;
            bestZ = -body.z / length;
        }
        headingX = bestX;
        headingZ = bestZ;
        changed = tick;
        committed = tick + 8;
    }

    private boolean test(int index, Duel.Fighter enemy, int tick) {
        double x = COS[index] * body.faceX - SIN[index] * body.faceZ;
        double z = COS[index] * body.faceZ + SIN[index] * body.faceX;
        double value = evaluate(x, z, enemy, tick);
        if (value <= score) return false;
        score = value;
        bestX = x;
        bestZ = z;
        return true;
    }

    private double evaluate(double x, double z, Duel.Fighter enemy, int tick) {
        // 0.21 steering leaves about 3.6 ticks of the old velocity in 12 ticks.
        double sx = body.x + 3.6 * body.vx, sz = body.z + 3.6 * body.vz;
        double base = body.kind.speed;
        double at12 = base * (8.4 + Math.min(8.4, crossing) * 0.58
            + Math.min(8.4, burst) * 0.72 * (crossing > 0 ? 1.58 : 1));
        double at20 = base * (16.25 + Math.min(16.25, crossing) * 0.58
            + burst * 0.72 * (crossing > 0 ? 1.58 : 1));
        double at30 = at20 + body.kind.speed * 10;
        double x12 = sx + x * at12, z12 = sz + z * at12;
        double x20 = sx + x * at20, z20 = sz + z * at20;
        double room12 = body.limit - Math.sqrt(square(x12, z12));
        double room20 = body.limit - Math.sqrt(square(x20, z20));
        double room30 = body.limit - Math.sqrt(square(sx + x * at30, sz + z * at30));
        double distance = Math.sqrt(square(x12 - chaseX, z12 - chaseZ));
        double near = distance - separation + bias;
        double far = Math.sqrt(square(x20 - chaseX, z20 - chaseZ)) - separation - 3.6 + bias;
        double range = 0.65 * unit(near / 10) + 0.35 * unit(far / 13);
        double exit = 0.55 * unit((near + 1) / 6) + 0.45 * unit((room30 + 4) / 10);
        double lateral = Math.abs(x * body.faceZ - z * body.faceX);
        double fire = 0.65 * unit((near - reach + 3) / 7) + 0.35 * (shifting ? lateral : unit(near / 8));
        double center = 0.55 * unit(room12 / 9) + 0.45 * unit(room20 / 12);
        double flow = unit(0.5 + 0.5 * (body.vx * x + body.vz * z) / pace);
        if (crossing > 0) exit = unit((far - 3) / 7);
        double value = 0.30 * range + 0.25 * exit + 0.20 * fire + 0.15 * center + 0.10 * flow;
        if (crossing == 0 && gap < 8) {
            // Use the cool part of the cycle to slip around the rival and leave a lane inside the rail.
            value = 0.62 * center + 0.12 * flow + 0.26 * lateral;
            if (enemy.kind != Machine.HAMMER && rest <= 4 && crossRest <= 4 && room > 7) {
                // Turn toward an open lane before the next crossing so old momentum costs less.
                value += 0.15 * range;
            }
            if (enemy.kind == Machine.HAMMER && lifting) {
                value += 0.41 * (-x * body.faceX - z * body.faceZ);
            }
        }
        if (contact <= 19 && gap >= 8 && room > 5 && crossing == 0) {
            double backward = -x * body.faceX - z * body.faceZ;
            value += 0.24 * Math.min(backward, lateral);
        }
        if (enemy.kind != Machine.HAMMER && crossing > 0) {
            // Preserve a firing lane through a sustained sweep or vortex.
            value += 0.30 * range + 0.15 * exit;
        }
        if (settingUp) value += 0.15 * range + 0.08 * unit(room12 / 6);
        if (shifting && gap < 8 && crossing == 0) value += 0.06 * lateral + 0.04 * range;
        if (tick - diverted < 8 && x * closedX + z * closedZ > 0.6) value -= 0.42;
        if (room12 < 0.35 || crossing > 0 && near < -1.5 || blocked(enemy, tick, x, z)) value = -1;
        if (review != null) review.route(x, z, range, exit, fire, center, flow, value);
        return value;
    }

    private boolean blocked(Duel.Fighter enemy, int tick, double x, double z) {
        for (int i = 0; i < enemy.shots.size(); i++) {
            Projectile p = enemy.shots.get(i);
            if (p.finished >= 0 || p.shape != AttackShape.SLAM) continue;
            int left = (int) p.duration + p.fired - tick + 1;
            double inertia = Math.min(3.6, left * 0.65);
            double px = body.x + body.vx * inertia + x * pace * (left - inertia);
            double pz = body.z + body.vz * inertia + z * pace * (left - inertia);
            if (square(px - p.atX(p.duration), pz - p.atZ(p.duration)) < p.radius * p.radius) return true;
        }
        return false;
    }

    // Assume a normal, unguarded pulse, not a critical. Guard decreases once
    // before each movement, including the order tick and the impact tick.
    private boolean canWinRace(Duel.Fighter self, Duel.Fighter enemy, int tick, int strike, int marks) {
        int pulse = DefensePlan.basicTime(Loadout.LASER);
        if (pulse >= strike || strike >= Loadout.LASER.windup || tick + strike > Duel.LIMIT
                || rival.guard > pulse + 1 || !self.kit.malletLethal(tick + strike, marks)) return false;
        double power = Loadout.LASER.power * (1 - 0.2 * Rework.dispersion(gap));
        return enemy.hp <= Rework.amount(power, enemy.kind.armor, tick + pulse, true);
    }

    Pilot.Order opening(Duel.Fighter self, Duel.Fighter enemy, int tick) {
        int held = tick - fullAt;
        if (enemy.kind == Machine.HAMMER) {
            int energy = Rework.estimatedDelay(rival.lastFreeEnergy, Loadout.HAMMER);
            int available = Math.max(Math.max(rival.recovery, rival.guard), Math.max(rival.stun, rival.dodge)) - 1;
            if (lifting) {
                int lift = rival.basicAge >= 2 ? rival.windup : Loadout.HAMMER.preparation(0, 0);
                available = lift + Loadout.HAMMER.interval - Loadout.HAMMER.preparation(0, 0);
            }
            if (!lifting && energy >= Loadout.LASER.windup && gap <= Loadout.LASER.reach) {
                // A hammer can start an ordinary attack while guarding. Its
                // recovery is paused while it is stunned, not while guarding.
                int ready = Math.max(0, rival.stun - 1) + Math.max(0, rival.recovery - 1);
                int melee = Math.max(ready, (int) Math.ceil(travelTime(enemy.kind, tick)));
                int strike = melee + DefensePlan.basicTime(Loadout.HAMMER);
                // Keep the charge and take a pulse if it can land before a probable lethal reply.
                // For a longer recovery only count an unboosted blow, and only
                // if we're in range or already entering it on the observed course.
                Movement other = enemy.motion;
                double closing = (body.x - body.prevX - (other.x - other.prevX)) * body.faceX
                    + (body.z - body.prevZ - (other.z - other.prevZ)) * body.faceZ;
                boolean close = gap - 4 * Math.max(0, closing) <= Loadout.HAMMER.reach
                    && strike < Loadout.LASER.windup;
                boolean imminent = melee <= ThreatForecast.HORIZON;
                int marks = imminent ? rival.stacks : 0;
                if (imminent || close) {
                    if (self.hp <= Rework.malletDamage(self.kind, marks, tick + strike)) {
                        return strike > DefensePlan.basicTime(Loadout.LASER) ? Pilot.Order.BASIC : Pilot.Order.LETHAL;
                    }
                    if (canWinRace(self, enemy, tick, strike, marks)) return Pilot.Order.BASIC;
                }
            }
            double speed = Machine.HAMMER.speed * (tick - rival.rushSeen > 42 ? 1.99 : 1.4);
            int approach = (int) Math.ceil((gap - Loadout.HAMMER.specialReach + bias) / speed);
            margin = Math.max(energy, Math.max(available, approach)) + Loadout.HAMMER.windup - Loadout.LASER.windup;
            if (margin < 0 || margin < 2 && held < 12 || margin < 6 && gap < 5 && held < 6) return Pilot.Order.INTERRUPT_RISK;
        }
        if (gap < 6 && held < 16 && (crossing > 0 || burst > 0 || rest < 8 && room > 7)) return Pilot.Order.REPOSITION;
        if (stayMobile && gap <= Loadout.LASER.reach) return Pilot.Order.BASIC;
        return Pilot.Order.SPECIAL;
    }
}
