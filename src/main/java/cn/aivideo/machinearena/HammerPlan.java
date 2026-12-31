package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** Pressure and intercept against the laser. The hammer can miss a turn:
 * a committed surge cannot track every new sidestep. */
final class HammerPlan {
    enum Mode { CLOSE, PRESS, RESET, CUT, RUSH, PUNISH, COVER, SWING }

    private static final int[] LEADS = { 6, 10, 14 };
    private final Movement body;
    private final Observation rival;
    private int lateralTicks, direction, retreat, burst, holdUntil, reviewAt;
    private double aimX, aimZ, targetRange;
    private boolean charging;
    int rest, cutAt = -1, lead, advantage, noticed = -1, eta;
    double dx, dz, targetX, targetZ, gain;
    boolean reserve, waitForContact;
    // Package-local controls for replaying just one tactical decision from the same prefix.
    boolean intercept = true, readFocus = true, direct;
    Mode mode = Mode.CLOSE;

    HammerPlan(Movement body, Observation rival) {
        this.body = body;
        this.rival = rival;
    }

    boolean late() { return charging && advantage <= 0; }

    boolean savingSwing(Duel.Fighter self) {
        return self.energy() < Duel.MAX_EU && charging && advantage > 0;
    }

    void steer(Duel.Fighter self, Duel.Fighter enemy, double gap, int tick, boolean signal, boolean ready,
               double variation, int flank) {
        Movement other = enemy.motion;
        if (rest > 0) rest--;
        if (burst > 0) burst--;
        if (retreat > 0) retreat--;
        double across = rival.vz * body.faceX - rival.vx * body.faceZ;
        int sign = Math.abs(across) < 0.12 ? 0 : across > 0 ? 1 : -1;
        lateralTicks = sign != 0 && sign == direction ? lateralTicks + 1 : 0;
        direction = sign;
        charging = signal && readFocus;
        if (charging && noticed < tick - rival.castAge) noticed = tick;
        if (charging && self.casting != Duel.SPECIAL) estimate(self, gap, tick);
        boolean punish = charging && advantage > 0;
        boolean preparing = rival.energy >= 88 || reserve && rival.castAge != 0;
        reserve = !charging && preparing && gap < 9 && self.energy() >= 85;
        if (self.lastStrike == tick - 1 && ready && !charging && gap < 3.6) {
            retreat = 6 + (int) (body.random.getAsDouble() * 11);
            burst = 0;
        }
        if (charging) retreat = 0;
        double closing = (body.vx - rival.vx) * body.faceX + (body.vz - rival.vz) * body.faceZ;
        boolean canReach = gap - self.kit.reach() <= 5 + 8 * closing;
        waitForContact = false;
        if (ready && rest == 0 && (punish && gap > 2 || !charging && !reserve && gap > 5 && canReach)) {
            // A retreating target at the tip of a loaded mallet can leave
            // before it lands. Let this first surge step close the gap.
            waitForContact = !punish && gap > Loadout.HAMMER.reach && closing < 0;
            burst = punish ? 13 : 10;
            rest = 54;
            retreat = 0;
            reviewAt = tick;
        }

        double pace = body.kind.speed;
        if (burst > 0) pace *= 1.99;
        else if (retreat > 0) pace *= 0.7;
        // At middle distance keep a line on the exit. Chase at full speed
        // outside the pressure band or when the interrupt is on the clock.
        else if (gap > Loadout.HAMMER.reach && (punish || gap > 9)) pace *= 1.4;
        if (self.chill > 0) pace *= Pilot.CHILLED;
        if (self.bound > 0) pace *= 0.76;
        if (tick >= reviewAt || noticed == tick || burst == 0 && tick >= holdUntil && lead > 0) {
            plan(other, gap, pace, tick, variation);
        }

        if (self.casting == Duel.SPECIAL) mode = Mode.SWING;
        else if (punish) mode = Mode.PUNISH;
        else if (late()) mode = Mode.COVER;
        else if (retreat > 0) mode = Mode.RESET;
        else if (lead > 0) mode = Mode.CUT;
        else if (burst > 0) mode = Mode.RUSH;
        else mode = gap <= 3.6 ? Mode.PRESS : Mode.CLOSE;

        if (burst > 0 || lead > 0 && retreat == 0) {
            dx = aimX * pace;
            dz = aimZ * pace;
            return;
        }
        // Close for a possible finishing blow, but keep the usual reset after a hit.
        int impact = tick + DefensePlan.basicTime(Loadout.HAMMER);
        boolean finish = enemy.hp <= Rework.malletDamage(enemy.kind, self.kit.stacks, impact);
        double forward = gap - (punish || finish ? 0.4 : 2.2 + variation * 0.7);
        double side = direct ? 0 : flank * 0.42 + across;
        if (retreat > 0) {
            forward = -0.71;
            side = flank * 0.84;
        } else if (late()) {
            side = flank * 1.5;
            forward = 0.4;
        }
        double scale = pace / Math.max(0.65, Math.sqrt(square(forward, side)));
        dx = (forward * body.faceX - side * body.faceZ) * scale;
        dz = (forward * body.faceZ + side * body.faceX) * scale;
    }

    private void estimate(Duel.Fighter self, double gap, int tick) {
        // Gap is checked before movement. Reaching the circle after this move
        // makes the next tick the earliest possible start.
        int recovery = Rules.REWORK.recoveryTime(tick, self.chill, self.recoveryLeft());
        // Attack recovery keeps us from swinging, but not from starting a surge.
        // A mallet still winding up must be released before we can surge.
        int defense = Math.max(body.dodge, body.guard);
        int rushAt = Math.max(rest, defense);
        if (self.casting == Duel.NORMAL) {
            recovery += self.windup + Loadout.HAMMER.interval - Loadout.HAMMER.preparation(0, 0);
            rushAt = Math.max(rushAt, self.windup + 1);
        }
        int ready = Math.max(Math.max(recovery, defense), self.kit.naturalDelay());
        double need = gap - Loadout.HAMMER.specialReach;
        double velocity = body.vx * body.faceX + body.vz * body.faceZ;
        int enter = 0;
        while (need > 0 && enter < 20) {
            boolean rushing = enter < burst || enter >= rushAt && enter < rushAt + 13;
            double pace = body.kind.speed * (rushing ? 1.99 : 1.4);
            velocity += (pace - velocity) * 0.21;
            need -= velocity;
            enter++;
        }
        eta = Math.max(ready, enter);
        advantage = rival.windup - 1 - eta - Loadout.HAMMER.windup;
    }

    private void plan(Movement other, double gap, double pace, int tick, double variation) {
        reviewAt = tick + 4;
        if (tick < holdUntil && noticed != tick) return;
        aimX = body.faceX;
        aimZ = body.faceZ;
        targetX = other.x;
        targetZ = other.z;
        targetRange = Math.sqrt(square(other.x - body.x, other.z - body.z));
        lead = 0;
        gain = 0;
        if (intercept && !charging && lateralTicks >= 2 && gap > 1.6 && retreat == 0) {
            for (int ticks : LEADS) {
                double x = other.x + rival.vx * ticks;
                double z = other.z + rival.vz * ticks;
                double radius = Math.sqrt(square(x, z));
                double factor = Math.min(1, other.limit / Math.max(0.01, radius));
                consider(x * factor, z * factor, ticks, pace, variation);
                if (other.limit - radius < 5) consider(x * 0.78, z * 0.78, ticks, pace, variation);
            }
        }
        if (lead > 0) cutAt = tick;
        holdUntil = tick + (burst > 0 ? Math.min(10, burst) : lead > 0 ? 8 : 0);
    }

    private void consider(double x, double z, int ticks, double pace, double variation) {
        double ox = x - body.x, oz = z - body.z;
        double distance = Math.sqrt(square(ox, oz));
        if (distance < 1) return;
        double travel = pace * Math.max(1, ticks - 3);
        double direct = Math.sqrt(square(ox - body.faceX * travel, oz - body.faceZ * travel));
        double cut = distance - travel;
        double score = direct - cut + 0.05 * (targetRange - distance) - 0.02 * Math.abs(10 - ticks);
        if (score < 0.15 + variation * 0.06 || score <= gain) return;
        aimX = ox / distance;
        aimZ = oz / distance;
        targetX = x;
        targetZ = z;
        lead = ticks;
        gain = score;
    }
}
