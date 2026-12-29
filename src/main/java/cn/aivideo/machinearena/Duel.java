package cn.aivideo.machinearena;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

import cn.aivideo.machinearena.Machine.Passive;
import cn.aivideo.machinearena.Machine.Skill;

/** Server-owned duel. Combat times and status durations are in 1/20 seconds of arena time. */
public final class Duel {
    public static final int COUNTDOWN = 60;
    public static final int OVERCLOCK = 1200;
    public static final int LIMIT = 3000;
    public static final int AFTERMATH = 100;
    public static final int FREEZE_TICKS = Skill.JET.effectTicks;
    public static final int NONE = 0, NORMAL = 1, SPECIAL = 2;
    public static final int WIN = 1, LOSS = 2, DRAW = 3;
    public static final int MAX_EU = 100;
    public static final int INTERRUPT_REFUND = 60;
    public static final int SLOW_RATE = 3;
    public static final int SLOW_FRAMES = SLOW_RATE * 4;
    private static final int SLOW_GAP = 25;
    private static final int NEVER = -1000;

    public final Fighter left, right;
    public final double radius;
    public int tick = -COUNTDOWN;
    public int endedAt = -1;
    public int slowFrame = -1;
    private int lastPeak = NEVER;

    public static double radius(Machine a, Machine b) {
        return Math.ceil(15 + a.bodyRadius + b.bodyRadius);
    }

    public Duel(Machine first, Machine second, long seed) {
        this(first, second, seed, new ReplayRolls(seed));
    }

    Duel(Machine first, Machine second, long seed, DoubleSupplier rolls) {
        radius = radius(first, second);
        // Movement has its own streams. A miss does not reroll either pilot's next waypoint.
        left = new Fighter(first, 1, rolls, new ReplayRolls(seed ^ 0x32e6da49), radius);
        right = new Fighter(second, -1, rolls, new ReplayRolls(seed ^ 0x9e3779b9), radius);
    }

    private static final class ReplayRolls implements DoubleSupplier {
        private int state;

        ReplayRolls(long seed) {
            state = (int) seed;
            if (state == 0) state = 0x6d2b79f5;
            for (int i = 0; i < 4; i++) getAsDouble();
        }

        @Override
        public double getAsDouble() {
            state ^= state << 13;
            state ^= state >>> 17;
            state ^= state << 5;
            return Integer.toUnsignedLong(state) / 4294967296.0;
        }
    }

    /** Called every server tick. Only this match slows down, including flight and status clocks. */
    public void step() {
        if (slowFrame >= 0) {
            slowFrame++;
            if (slowFrame == SLOW_FRAMES) slowFrame = -1;
            else if (slowFrame % SLOW_RATE != 0) return;
        }
        tick++;
        if (tick < 0 || endedAt >= 0) return;

        Movement a = left.motion, b = right.motion;
        double gap = Math.sqrt(Movement.square(a.x - b.x, a.z - b.z)) - (left.kind.depth + right.kind.depth) * 0.5;
        left.prepare(gap, tick);
        right.prepare(gap, tick);
        a.steer(left, right, gap, tick);
        b.steer(right, left, gap, tick);
        Movement.advance(a, b);
        left.fire(tick, right);
        right.fire(tick, left);

        // Both volleys are in flight before either side can be stunned or destroyed.
        int multiplier = tick > OVERCLOCK ? 2 : 1;
        int leftHit = left.resolve(tick, right) * multiplier;
        int rightHit = right.resolve(tick, left) * multiplier;
        if (leftHit > 0) right.receive(tick, left, leftHit);
        if (rightHit > 0) left.receive(tick, right, rightHit);
        if (left.hp > 0 && right.hp > 0) {
            left.counter(tick, right);
            right.counter(tick, left);
        }

        if (tick - lastPeak > SLOW_GAP && (left.peak || right.peak)) {
            lastPeak = tick;
            slowFrame = 0;
        }
        if (left.hp == 0 || right.hp == 0 || tick == LIMIT) {
            endedAt = tick;
            int comparison = Long.compare((long) left.hp * right.kind.health, (long) right.hp * left.kind.health);
            left.finish(comparison);
            right.finish(-comparison);
        }
    }

    public static final class Fighter {
        public final Machine kind;
        public final int direction;
        final Movement motion;
        final List<Projectile> shots = new ArrayList<>();
        private final double radius;
        private final DoubleSupplier rolls;
        public int hp, casting, windup, stun, chill, breach, result;
        public int lastStrike = NEVER, lastSpecial = NEVER, lastHit = NEVER, damage;
        public int castStart = NEVER, lastPassive = NEVER, interrupted = NEVER;
        public boolean hitCritical;
        int released, shotRevision;
        private boolean critical, tempered, peak;
        private int recovery, normals, counteredCast = NEVER;
        // Fixed point allows exactly 3 EU/s and never rounds a 99.95 EU charge up to ready.
        private static final int UNIT = 20;
        private int charge;

        private Fighter(Machine kind, int direction, DoubleSupplier rolls, DoubleSupplier pilot, double radius) {
            this.kind = kind;
            this.direction = direction;
            this.rolls = rolls;
            this.radius = radius;
            motion = new Movement(kind, direction, radius, pilot);
            hp = kind.health;
            recovery = (int) (rolls.getAsDouble() * 8);
            charge = (40 + (int) (rolls.getAsDouble() * 21)) * UNIT;
        }

        public int energy() {
            return charge / UNIT;
        }

        private void recharge(int units) {
            if (casting != SPECIAL) charge = Math.min(MAX_EU * UNIT, charge + units);
        }

        public int passiveProgress() {
            if (kind.passive == Passive.FEED) return normals % 3;
            return tempered ? 1 : 0;
        }

        private void prepare(double gap, int tick) {
            stun = Math.max(0, stun - 1);
            chill = Math.max(0, chill - 1);
            breach = Math.max(0, breach - 1);
            recharge(3);
            if (stun > 0) return;
            if (chill == 0 || tick % 2 == 0) recovery = Math.max(0, recovery - 1);
            if (casting != NONE) {
                windup--;
            } else if (recovery == 0 && gap <= kind.reach) {
                if (energy() == MAX_EU) {
                    casting = SPECIAL;
                    castStart = tick;
                    windup = kind.skill.windup;
                    released = 0;
                    charge = 0;
                } else {
                    casting = NORMAL;
                    windup = normalWindup();
                }
            }
        }

        private int normalWindup() {
            return Math.min(8, kind.interval / 4);
        }

        private void fire(int tick, Fighter enemy) {
            if (casting == NONE || stun > 0 || windup > 0) return;
            if (casting == SPECIAL) {
                released++;
                launch(tick, enemy, released);
                if (released < kind.skill.hits) {
                    windup = kind.skill.spacing;
                    return;
                }
                recovery = kind.interval / 2;
            } else {
                recovery = kind.interval - normalWindup() + (int) (rolls.getAsDouble() * 5) - 2;
                Projectile shot = launch(tick, enemy, Projectile.BASIC);
                shot.roll = 1 + (rolls.getAsDouble() * 2 - 1) * 0.1;
                shot.critical = rolls.getAsDouble() < 0.125;
            }
            casting = NONE;
        }

        private Projectile launch(int tick, Fighter enemy, int part) {
            Projectile shot = Projectile.launch(motion, enemy.motion, tick, part, radius);
            shots.add(shot);
            shotRevision++;
            return shot;
        }

        private int normalBonus(int tick, Projectile shot) {
            int bonus = 0;
            switch (kind.passive) {
                case TEMPER:
                    if (tempered) bonus = kind.passive.bonus;
                    tempered = false;
                    break;
                case DEEP_FREEZE:
                    if (shot.travel * kind.shotSpeed >= 6.5) bonus = kind.passive.bonus;
                    break;
                case FEED:
                    if (normals % 3 == 0) bonus = kind.passive.bonus;
                    break;
                default: break;
            }
            if (bonus > 0) lastPassive = tick;
            return bonus;
        }

        private int resolve(int tick, Fighter enemy) {
            int total = 0;
            peak = critical = false;
            for (int i = 0; i < shots.size(); ) {
                Projectile shot = shots.get(i);
                int lifetime = shot.part > 0 ? Math.max(28, kind.skill.effectTicks) : 10;
                if (shot.finished >= 0 && tick - shot.finished > lifetime) {
                    shots.remove(i);
                    shotRevision++;
                    continue;
                }
                i++;
                if (!shot.resolve(kind, enemy.motion, tick)) continue;
                shotRevision++;
                if (!shot.hit) continue;
                lastStrike = tick;
                int armor = enemy.breach > 0 ? 0 : enemy.kind.armor;
                total += damage(tick, shot, armor);
            }
            return total;
        }

        private int damage(int tick, Projectile shot, int defense) {
            if (shot.part == Projectile.RETURN) return kind.passive.bonus;
            double power;
            if (shot.part > 0) {
                lastSpecial = tick;
                peak |= shot.part == kind.skill.hits;
                power = kind.skill.damage;
                if (kind.skill == Skill.ARC) defense = 0;
            } else {
                normals++;
                recharge(kind.energyPerHit * UNIT);
                critical |= shot.critical;
                power = (kind.power + normalBonus(tick, shot)) * shot.roll * (shot.critical ? 1.6 : 1);
            }
            return Math.max(1, (int) Math.round(power * 100 / (100 + 3 * defense)));
        }

        private void counter(int tick, Fighter other) {
            if (kind.passive != Passive.FEEDBACK || other.lastSpecial != tick || counteredCast == other.castStart) return;
            counteredCast = other.castStart;
            lastPassive = tick;
            launch(tick, other, Projectile.RETURN);
        }

        private void receive(int tick, Fighter attacker, int amount) {
            lastHit = tick;
            hitCritical = attacker.critical;
            damage = Math.min(amount, hp);
            int oldLoss = kind.health - hp;
            hp -= damage;
            int newLoss = kind.health - hp;
            int tenths = newLoss * 10 / kind.health - oldLoss * 10 / kind.health;
            recharge(tenths * 3 * UNIT);
            if (kind.passive == Passive.TEMPER && newLoss * 4 / kind.health > oldLoss * 4 / kind.health) {
                tempered = true;
            }

            boolean special = attacker.lastSpecial == tick;
            Skill skill = attacker.kind.skill;
            motion.recoil(special ? skill.recoil : 0.055);
            if (!special) return;
            switch (skill) {
                case SLAM:
                    stun = skill.effectTicks;
                    if (casting == SPECIAL) {
                        interrupted = tick;
                        if (released == 0) charge = INTERRUPT_REFUND * UNIT;
                    }
                    casting = NONE;
                    windup = 0;
                    break;
                case JET:
                    chill = skill.effectTicks;
                    break;
                case SLASH:
                    breach = skill.effectTicks;
                    break;
                default: break;
            }
        }

        private void finish(int comparison) {
            result = comparison == 0 ? DRAW : comparison > 0 ? WIN : LOSS;
            casting = NONE;
            windup = stun = chill = breach = motion.dodge = 0;
            if (shots.removeIf(shot -> shot.finished < 0)) shotRevision++;
        }
    }
}
