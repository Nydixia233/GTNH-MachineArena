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
    public final Rules rules;
    public final double radius;
    public int tick = -COUNTDOWN;
    public int endedAt = -1;
    public int slowFrame = -1;
    private int lastPeak = NEVER;
    private final HydraulicDrive hydraulicDrive;

    public static double radius(Machine a, Machine b) {
        return Math.ceil(15 + a.bodyRadius + b.bodyRadius);
    }

    public Duel(Machine first, Machine second, long seed) {
        this(first, second, seed, Rules.CLASSIC);
    }

    public Duel(Machine first, Machine second, long seed, Rules rules) {
        this(first, second, seed, rules, damageRolls(seed, rules));
    }

    Duel(Machine first, Machine second, long seed, Rules rules, TrialCourse.Mode mode) {
        this(first, second, seed, rules, damageRolls(seed, rules), Ricochet.applies(first, second, rules),
            mode == null && rules == Rules.REWORK);
        if (mode != null) TrialCourse.install(this, seed, mode);
    }

    static DoubleSupplier damageRolls(long seed, Rules rules) {
        return new ReplayRolls(rules == Rules.REWORK ? seed * 0x9E3779B9L : seed);
    }

    Duel(Machine first, Machine second, long seed, Rules rules, DoubleSupplier rolls) {
        this(first, second, seed, rules, rolls, Ricochet.applies(first, second, rules), rules == Rules.REWORK);
    }

    // Directed pilot regressions replay the original steering against the same combat clock.
    Duel(Machine first, Machine second, long seed, Rules rules, DoubleSupplier rolls, boolean ricochet) {
        this(first, second, seed, rules, rolls, ricochet, false);
    }

    private Duel(Machine first, Machine second, long seed, Rules rules, DoubleSupplier rolls,
                 boolean ricochet, boolean cruise) {
        if (!rules.accepts(first) || !rules.accepts(second)) throw new IllegalArgumentException("规则与选机不符");
        this.rules = rules;
        radius = radius(first, second);
        // Movement has its own streams. A miss does not reroll either pilot's next waypoint.
        left = new Fighter(first, 1, rolls, new ReplayRolls(seed ^ 0x32e6da49), radius, rules);
        right = new Fighter(second, -1, rolls, new ReplayRolls(seed ^ 0x9e3779b9), radius, rules);
        hydraulicDrive = ricochet && !cruise ? new HydraulicDrive(left, right) : null;
        if (ricochet) Ricochet.launch(left, right, seed);
        if (cruise) Cruise.install(left, right, seed);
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
        if (tick < 0) return;
        if (endedAt >= 0) {
            if (left.motion.path != null) BodyContact.settle(left.motion, right.motion);
            return;
        }

        Movement a = left.motion, b = right.motion;
        // Engagement distances set the weapon timing independently of physical contact.
        double clearance = rules == Rules.REWORK ? a.kind.bodyRadius + b.kind.bodyRadius + 0.55
            : (left.kind.depth + right.kind.depth) * 0.5;
        double gap = Math.sqrt(Movement.square(a.x - b.x, a.z - b.z)) - clearance;
        if (hydraulicDrive != null) hydraulicDrive.prepare(tick, clearance);
        if (rules == Rules.REWORK) observePilots();
        if (a.cruise != null) {
            a.cruise.prepare(tick, clearance);
            b.cruise.prepare(tick, clearance);
        }
        boolean firstOpening = rules == Rules.CLASSIC || left.kind.tactic.opening(left, right, gap);
        boolean secondOpening = rules == Rules.CLASSIC || right.kind.tactic.opening(right, left, gap);
        left.prepare(gap, tick, firstOpening);
        right.prepare(gap, tick, secondOpening);
        if (hydraulicDrive != null) {
            a.pilot.commit(left, right, tick, false);
            b.pilot.commit(right, left, tick, false);
            if (a.course != null) {
                a.course.steer(left, right, tick);
                b.course.steer(right, left, tick);
            }
            hydraulicDrive.advance();
        } else {
            a.steer(left, right, gap, tick);
            b.steer(right, left, gap, tick);
            if (rules == Rules.REWORK) {
                left.kit.maneuver.commitCut(left, tick);
                right.kit.maneuver.commitCut(right, tick);
            }
            if (a.path != null) {
                BodyContact.advance(a, b, a.kind.lift(left.casting, left.windup),
                    b.kind.lift(right.casting, right.windup), a.course != null || a.cruise != null);
            } else {
                Movement.advance(a, b);
            }
        }
        if (a.course != null) {
            a.course.finish(left, tick);
            b.course.finish(right, tick);
        }
        if (a.cruise != null) {
            a.cruise.finish(tick);
            b.cruise.finish(tick);
        }
        left.fire(tick, right);
        right.fire(tick, left);

        if (rules == Rules.REWORK) {
            ReturnGuard.resolve(left, right, tick);
            ReturnGuard.resolve(right, left, tick);
            CableCut.resolve(left, right, tick);
            CableCut.resolve(right, left, tick);
        }

        // Both volleys are in flight before either side can be stunned or destroyed.
        int multiplier = rules != Rules.REWORK && tick > OVERCLOCK ? 2 : 1;
        int leftHit = left.resolve(tick, right) * multiplier;
        int rightHit = right.resolve(tick, left) * multiplier;
        if (leftHit > 0) right.receive(tick, left, leftHit);
        if (rightHit > 0) left.receive(tick, right, rightHit);
        if (left.hp > 0 && right.hp > 0) {
            left.counter(tick, right);
            right.counter(tick, left);
        }

        if (rules == Rules.REWORK) {
            GridHold.settle(left, right, tick);
            GridHold.settle(right, left, tick);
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
        if (hydraulicDrive != null) hydraulicDrive.finishTick();
    }

    private void observePilots() {
        left.motion.pilot.observe(right, tick);
        right.motion.pilot.observe(left, tick);
    }

    public static final class Fighter {
        public final Machine kind;
        public final BattleStats stats = new BattleStats();
        public final int direction;
        final Movement motion;
        final Rework kit;
        final List<Projectile> shots = new ArrayList<>();
        Projectile net;
        CombatEvent[] events = CombatEvent.EMPTY;

        void signal(CombatEvent.Type type, int tick, int saved) {
            signal(type, tick, saved, motion.x, motion.z);
        }

        void signal(CombatEvent.Type type, int tick, int saved, double x, double z) {
            events = CombatEvent.append(events, new CombatEvent(type, tick, saved, x, z));
        }
        private final double radius;
        private final DoubleSupplier rolls;
        public int hp, casting, windup, stun, chill, breach, bound, result;
        public int lastStrike = NEVER, lastSpecial = NEVER, lastHit = NEVER, damage;
        public int castStart = NEVER, lastPassive = NEVER, interrupted = NEVER;
        public int lastGraze = -1;
        public boolean hitCritical;
        int released, shotRevision;
        boolean critical, peak;
        private boolean tempered;
        private int recovery, normals, consecutive, counteredCast = NEVER;
        private int recoveryStart;
        private boolean outOfRange, waiting;
        private int held;
        private final Rules rules;
        // Fixed point allows exactly 3 EU/s and never rounds a 99.95 EU charge up to ready.
        private static final int UNIT = 20;
        private int charge;

        private Fighter(Machine kind, int direction, DoubleSupplier rolls, DoubleSupplier pilot,
                        double radius, Rules rules) {
            this.kind = kind;
            this.direction = direction;
            this.rolls = rolls;
            this.radius = radius;
            this.rules = rules;
            motion = new Movement(kind, direction, radius, pilot, rules);
            hp = kind.health;
            recover((int) (rolls.getAsDouble() * 8));
            charge = (rules == Rules.REWORK ? 28 + (int) (rolls.getAsDouble() * 45)
                : 40 + (int) (rolls.getAsDouble() * 21)) * UNIT;
            kit = rules == Rules.REWORK ? new Rework(this, radius, rolls, charge / UNIT) : null;
        }

        public int energy() {
            return kit == null ? charge / UNIT : kit.energy();
        }

        void recover(int ticks) {
            recovery = recoveryStart = ticks;
        }

        // Keep the attack cycle in the same watcher as the casting state.
        int attackState() {
            return casting | recovery << 8 | recoveryStart << 16 | (outOfRange ? 1 << 24 : 0)
                | (rules == Rules.TACTICAL ? 1 << 25 : 0) | (waiting ? 1 << 26 : 0)
                | (rules == Rules.REWORK ? 1 << 27 : 0);
        }

        private void recharge(int units) {
            if (casting != SPECIAL) charge = Math.min(MAX_EU * UNIT, charge + units);
        }

        public int passiveProgress() {
            if (kit != null) return kit.stacks;
            if (kind.passive == Passive.FEED) return normals % 3;
            if (kind.passive == Passive.SPIN) return Math.min(3, consecutive);
            if (kind.passive == Passive.TENSION) return normals % 4;
            if (kind.passive == Passive.FOCUS) return energy() >= 75 ? 1 : 0;
            return tempered ? 1 : 0;
        }

        private void prepare(double gap, int tick, boolean opening) {
            boolean coordinated = kit != null && motion.pilot.coordinated;
            if (!coordinated) outOfRange = gap > (kit == null ? kind.reach : kit.reach());
            waiting = false;
            stun = Math.max(0, stun - 1);
            chill = Math.max(0, chill - 1);
            breach = Math.max(0, breach - 1);
            bound = net == null ? Math.max(0, bound - 1) : 6;
            if (kit == null) recharge(3);
            else kit.advance(tick, gap);
            // Natural charge can change the available reach on this very tick.
            if (coordinated) outOfRange = gap > kit.reach();
            if (stun > 0) return;
            if (rules.recovers(tick, chill)) recovery = Math.max(0, recovery - 1);
            if (kit != null && kit.maneuver.active(tick)) return;
            if (casting != NONE) {
                windup--;
            } else if (!coordinated && canStart()) {
                if (energy() == MAX_EU && !opening && (held < kind.tactic.patience || motion.hydraulicPhase > 0)) waitForOpening();
                else beginAttack(tick, energy() == MAX_EU);
            }
        }

        boolean canStart() {
            return casting == NONE && stun == 0 && recovery == 0 && !outOfRange;
        }

        int recoveryLeft() { return recovery; }

        void waitForOpening() {
            held++;
            waiting = true;
        }

        void beginAttack(int tick, boolean special) {
            if (!special) {
                casting = NORMAL;
                windup = normalWindup();
                return;
            }
            held = 0;
            casting = SPECIAL;
            stats.casts++;
            castStart = tick;
            windup = rules.windup(kind);
            released = 0;
            charge = 0;
            if (kit != null) kit.start();
        }

        private int normalWindup() {
            if (kit != null) return kind.kit.preparation(kit.boost, kit.stacks);
            return Math.min(8, kind.interval / 4);
        }

        private void fire(int tick, Fighter enemy) {
            if (kit != null) {
                if (kit.fire(tick, enemy)) {
                    kit.lastFired = tick;
                    recover(kit.recovery());
                    casting = NONE;
                }
                return;
            }
            if (casting == NONE || stun > 0 || windup > 0) return;
            if (casting == SPECIAL) {
                released++;
                launch(tick, enemy, released);
                if (released < kind.skill.hits) {
                    windup = kind.skill.spacing;
                    return;
                }
                recover(kind.interval / 2);
            } else {
                recover(kind.interval - normalWindup() + (int) (rolls.getAsDouble() * 5) - 2);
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
                    if (shot.travel * kind.shotSpeed >= rules.freezeRange()) bonus = kind.passive.bonus;
                    break;
                case FEED:
                    if (normals % 3 == 0) bonus = kind.passive.bonus;
                    break;
                case MIX:
                    if (shot.travel * kind.shotSpeed <= 10) bonus = kind.passive.bonus;
                    break;
                case SPIN:
                    if (++consecutive >= 3) bonus = kind.passive.bonus;
                    break;
                case TENSION:
                    if (normals % 4 == 0) bonus = kind.passive.bonus;
                    break;
                case FOCUS:
                    if (energy() >= 75) bonus = kind.passive.bonus;
                    break;
                default: break;
            }
            if (bonus > 0) {
                lastPassive = tick;
                stats.passives++;
            }
            return bonus;
        }

        private int resolve(int tick, Fighter enemy) {
            int total = 0;
            peak = critical = false;
            if (kit != null) return kit.resolve(tick, enemy);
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
                stats.resolve(shot);
                if (!shot.hit) {
                    if (shot.evaded) enemy.stats.dodges++;
                    if (shot.part > 0 && avoidsVolley(shot)) enemy.lastGraze = tick;
                    if (shot.part == Projectile.BASIC) {
                        consecutive = 0;
                    }
                    continue;
                }
                lastStrike = tick;
                int armor = enemy.breach > 0 ? 0 : enemy.kind.armor;
                total += damage(tick, shot, armor);
            }
            return total;
        }

        // Wait for all parts of a volley. A missed first blade and a connecting third
        // blade can reach the rail and the target on the very same tick.
        private boolean avoidsVolley(Projectile last) {
            if (kind.skill.hits == 1) return last.grazed();
            int first = last.fired - (last.part - 1) * kind.skill.spacing;
            if (lastSpecial >= first || (casting == SPECIAL && castStart <= first)) return false;
            boolean graze = false;
            for (Projectile part : shots) {
                if (part.part <= 0 || part.fired < first) continue;
                if (part.finished < 0 || part.hit) return false;
                graze |= part.grazed();
            }
            return graze;
        }

        private int damage(int tick, Projectile shot, int defense) {
            if (shot.part == Projectile.RETURN) return kind.passive.bonus;
            double power;
            if (shot.part > 0) {
                lastSpecial = tick;
                peak |= shot.part == kind.skill.hits;
                power = kind.skill.damage;
                if (kind.skill == Skill.ARC || kind.skill == Skill.ETCH) defense = 0;
            } else {
                normals++;
                recharge(kind.energyPerHit * UNIT);
                critical |= shot.critical;
                int bonus = normalBonus(tick, shot);
                if (kind.passive == Passive.TENSION && bonus > 0) defense = 0;
                power = (rules.power(kind) + bonus) * shot.roll * (shot.critical ? 1.6 : 1);
            }
            return Math.max(1, (int) Math.round(power * 100 / (100 + 3 * defense)));
        }

        private void counter(int tick, Fighter other) {
            if (kit != null) {
                kit.counter(tick, other);
                return;
            }
            if (kind.passive != Passive.FEEDBACK || other.lastSpecial != tick || counteredCast == other.castStart) return;
            counteredCast = other.castStart;
            lastPassive = tick;
            stats.passives++;
            launch(tick, other, Projectile.RETURN);
        }

        private void receive(int tick, Fighter attacker, int amount) {
            lastHit = tick;
            hitCritical = attacker.critical;
            damage = Math.min(amount, hp);
            attacker.stats.biggestHit = Math.max(attacker.stats.biggestHit, damage);
            int oldLoss = kind.health - hp;
            hp -= damage;
            int newLoss = kind.health - hp;
            if (kit != null) {
                kit.receive(tick, attacker, oldLoss, newLoss);
                return;
            }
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
                        attacker.stats.interrupts++;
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
                case DISC:
                    motion.deflect(0.78);
                    break;
                case SNARE:
                    motion.dodge = 0;
                    bound = skill.effectTicks;
                    break;
                case ETCH:
                    charge = Math.max(0, charge - 6 * UNIT);
                    break;
                default: break;
            }
        }

        private void finish(int comparison) {
            result = comparison == 0 ? DRAW : comparison > 0 ? WIN : LOSS;
            casting = NONE;
            windup = stun = chill = breach = bound = motion.dodge = 0;
            motion.guard = 0;
            if (kit != null) kit.boost = 0;
            if (shots.removeIf(shot -> shot.finished < 0)) shotRevision++;
        }
    }
}
