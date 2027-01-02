package cn.aivideo.machinearena;

import java.util.function.DoubleSupplier;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Duel.*;

/** State owned by one rework fighter. Both sides resolve before controls and damage are applied. */
final class Rework {
    static final double SLAM_RECOIL = 0.94;
    private static final double SLAM_CENTER = 2.4;
    private static final int CENTER_PIN = 30;
    private static final double SUCTION = 0.62;
    private static final int UNIT = 400;
    private static final int MAX_CHARGE = MAX_EU * UNIT;
    private final Fighter self;
    private final Loadout kit;
    private final AttackFactory attacks;
    private final DoubleSupplier rolls;
    private int charge, strikes, decay, primed, nextRecovery;
    private int outgoingHits, returningHits;
    private boolean slowed, frozen, pulled, malletHit, recoiled, heavyRecoil;
    private int slamTicks, pinnedUntil;
    private int capacitorAt = -1, protectedCast = -1;
    int lockUntil;
    private int armorUntil;
    private boolean reinforced;
    final Maneuver maneuver = new Maneuver();
    final Technique technique = new Technique();
    private int brittleUntil = -1;
    private int frozenAt = -1;
    private int lastPeakCast = -1;
    int boost, stacks;
    Clash clash;
    int lastFired = -1000;
    private int burstStart = -100, lastContact = -100, burstDamage;
    private boolean burstCritical;

    Rework(Fighter self, double radius, DoubleSupplier rolls, int start) {
        this.self = self;
        this.kit = self.kind.kit;
        this.rolls = rolls;
        attacks = new AttackFactory(self, radius);
        charge = (start + kit.startBonus()) * UNIT;
    }

    int energy() { return charge / UNIT; }

    // Directed pre-cruise matches replay the original laser charge and damage curves.
    private int naturalGain() {
        return kit == Loadout.LASER && self.motion.cruise == null ? 44 : kit.natural;
    }

    int naturalDelay() {
        return (MAX_CHARGE - charge + naturalGain() - 1) / naturalGain();
    }

    private int lossCharge(int oldLoss, int newLoss) {
        int total = kit.onLoss * UNIT;
        return newLoss * total / self.kind.health - oldLoss * total / self.kind.health;
    }

    boolean fullBeforeAttack(int delay, int incoming) {
        int lost = self.kind.health - self.hp;
        return charge + delay * naturalGain() + lossCharge(lost, lost + incoming) >= MAX_CHARGE;
    }

    // The public meter truncates fractional EU. Use the midpoint of the visible
    // interval and count this tick's natural gain before the rival can attack.
    static int estimatedDelay(int displayed, Loadout kit) {
        int missing = (MAX_EU - displayed) * UNIT - UNIT / 2;
        return Math.max(0, (missing - 1) / kit.natural);
    }

    private void gain(int units) {
        if (self.casting != SPECIAL) charge = Math.min(MAX_CHARGE, charge + units);
    }

    double reach() {
        if (energy() == MAX_EU) return kit == Loadout.MIXER ? 7.6 : kit.specialReach;
        return basicReach();
    }

    double basicReach() { return basicReach(0, false); }

    private double hammerReach() {
        return self.motion.ricochet ? Ricochet.HAMMER_REACH : kit.reach;
    }

    double basicReach(int incoming, boolean spentStack) {
        if (kit == Loadout.HAMMER) {
            int lost = self.kind.health - self.hp;
            int projected = stacks + stacksFromLoss(lost, lost + incoming);
            return hammerReach() + (projected > (spentStack ? 1 : 0) ? 2 : 0);
        }
        return kit.reach(boost);
    }

    private int stacksFromLoss(int oldLoss, int newLoss) {
        return newLoss * 8 / self.kind.health - oldLoss * 8 / self.kind.health;
    }

    static int malletDamage(Machine target, int marks, int impact) {
        return amount(Loadout.HAMMER.power + (marks > 0 ? 13 : 0), target.armor, impact, true);
    }

    boolean malletLethal(int impact, int marks) {
        double power = self.motion.ricochet ? Ricochet.HAMMER_POWER : Loadout.HAMMER.power * 1.32;
        double maximum = (power + (marks > 0 ? 13 : 0)) * (self.motion.ricochet ? 1.02 : 1.10) * 1.14;
        return self.hp <= strikeAmount(Loadout.HAMMER, maximum, self.kind.armor, impact, true);
    }

    boolean threatenedByBasic(Machine attacker, Projectile shot, int tick, int marks) {
        // A mallet and a pulse settle on the last flight tick, even across an overclock step.
        int contact = shot.shape == MALLET || shot.shape == BEAM ? shot.fired + (int) shot.duration : tick;
        if (attacker == Machine.HAMMER) return malletLethal(contact, marks);
        return self.hp <= strikeAmount(attacker.kit, attacker.kit.power * 1.5, self.kind.armor, contact, true);
    }

    void advance(int tick, double gap) {
        gain(naturalGain());
        if (boost > 0) boost--;
        if (kit == Loadout.MIXER && (self.motion.cruise != null || !locked(tick))) {
            if (gap <= kit.reach) {
                if (++primed >= 20) {
                    if (stacks < 4) {
                        stacks++;
                        passive(tick);
                    }
                    primed = 0;
                }
                decay = 15;
            } else {
                primed = 0;
                if (stacks > 0 && !locked(tick) && --decay <= 0) {
                    stacks--;
                    decay = 15;
                }
            }
        }
        if (kit == Loadout.CRYO && stacks > 0 && --decay <= 0) {
            stacks--;
            decay = 24;
        }
    }

    void start() { charge = 0; }

    int recovery() { return nextRecovery; }

    int basicInterval() {
        return self.motion.ricochet ? Ricochet.BASIC_INTERVAL : kit.interval(boost, stacks);
    }

    boolean fire(int tick, Fighter enemy) {
        if (clash != null) clash.prepare(tick, enemy.motion, attacks);
        if (kit == Loadout.ARC) allocateCapacitor(tick, enemy);
        if (self.motion.cruise != null) technique.afterMove(self, enemy.motion, attacks, tick);
        if (self.casting == NONE || self.stun > 0) return false;
        if (self.casting == SPECIAL) {
            lock(tick, enemy.motion);
            if (self.windup > 0) return false;
            self.released++;
            if (!release(tick, enemy.motion)) return false;
            nextRecovery = kit == Loadout.CUTTER ? 1 : kit.interval / 2;
            return true;
        }
        if (self.windup > 0) return false;
        int interval = basicInterval();
        nextRecovery = interval - kit.preparation(boost, stacks) + (int) (rolls.getAsDouble() * 3) - 1;
        Projectile basic = basic(tick, enemy.motion);
        if (clash != null && basic.shape == MALLET) clash.swing(basic, tick);
        // A pre-emptive escape refers to this particular lift, even if the
        // server did not have a locked projectile when the pilot dashed.
        if (basic.shape == MALLET && enemy.motion.pilot.evadedMalletAt == tick) basic.evaded = true;
        basic.roll = 1 + (rolls.getAsDouble() * 2 - 1) * 0.10;
        if (kit == Loadout.CENTRIFUGE) {
            basic.roll *= 0.74 + Math.min(0.24, clearance(enemy) * 0.024);
        }
        basic.critical = rolls.getAsDouble() < 0.125;
        return true;
    }

    private Projectile basic(int tick, Movement target) {
        strikes++;
        int side = (strikes & 1) == 1 ? 1 : -1;
        switch (kit) {
            case HAMMER:
                return attacks.mallet(target, tick, basicReach(), stacks > 0);
            case CUTTER:
                return attacks.swing(SWEEP, target, tick, 0, 2, kit.reach(boost), side * (boost > 0 ? 2 : 1));
            case CENTRIFUGE:
                return attacks.disc(target, tick, 0, 0);
            case ARC:
                return attacks.ray(BOLT, target, tick, 0, 0, 0.79, 4.5);
            case CRYO:
                return attacks.swing(SPRAY, target, tick, 0, 9, kit.reach, 0);
            case MIXER:
                return attacks.swing(ROTOR, target, tick, 0, 2, kit.reach, side);
            case WIRE:
                return attacks.swing(WHIP, target, tick, 0, 4, kit.reach, side);
            case LASER:
                Projectile sight = clash == null ? null : clash.releaseSight();
                return sight != null ? sight : attacks.ray(BEAM, target, tick, 0, 5, 0.34, 2);
            default: throw new AssertionError(kit);
        }
    }

    // Only the last part of the windup fixes the aim. A stun can still cancel a warning.
    private void lock(int tick, Movement target) {
        int wait = self.windup;
        if (kit == Loadout.WIRE && self.motion.cruise != null && wait == kit.windup) {
            // Lead only the visible approach. The posts stay fixed throughout the warning.
            Observation seen = self.motion.pilot.rival;
            double lead = wait * 0.6;
            attacks.field(GRID, tick + wait, 160, 8.5,
                target.x + seen.vx * lead, target.z + seen.vz * lead);
        } else if (kit == Loadout.CRYO && self.motion.cruise != null && wait == kit.windup) {
            // Freeze the patch while the nozzle is still charging. Both pilots and the
            // renderer get exactly this point, even when the pursuer changes sides.
            Observation seen = self.motion.pilot.rival;
            double lead = wait * 0.75;
            Projectile ice = attacks.field(ICE, tick + wait, 60, 5.3,
                target.x + seen.vx * lead, target.z + seen.vz * lead);
            ice.variant = -wait;
        } else if (kit == Loadout.HAMMER && wait == 8) {
            Projectile site = attacks.site(SLAM, target, tick, 1, wait, 5.2, 3.5);
            if (!self.motion.ricochet) self.motion.pull(site.atX(wait), site.atZ(wait), 2.1);
        } else if (kit == Loadout.ARC && wait == 10) {
            int phase = self.released + 1;
            double lead = phase == 1 ? 0 : phase == 2 ? 8 : 4;
            attacks.site(STORM, target, tick, phase, wait, phase == 3 ? 5.3 : 3.1, lead);
        } else if (kit == Loadout.LASER && wait == (self.motion.cruise == null ? 8 : Loadout.ETCH_LOCK)) {
            double width = 1.24 + 0.06 * stacks + 1.35 * dispersion(target);
            if (self.motion.cruise != null && stacks == 3) width += 0.65;
            attacks.ray(ETCH, target, tick, 1, wait, width, self.motion.cruise == null ? 4 : wait);
        }
    }

    private boolean release(int tick, Movement target) {
        switch (kit) {
            case CUTTER:
                boost = Loadout.OVERDRIVE;
                if (self.net == null) self.bound = 0;
                break;
            case CENTRIFUGE:
                outgoingHits = returningHits = 0;
                for (int lane = -2; lane <= 2; lane++) attacks.disc(target, tick, lane + 3, lane);
                break;
            case ARC:
                if (self.released < 3) {
                    self.windup = Loadout.STORM_GAP;
                    return false;
                }
                break;
            case CRYO:
                if (self.motion.cruise == null) {
                    attacks.field(ICE, tick, 60, 5.3, target.x + 5 * (target.x - target.prevX),
                        target.z + 5 * (target.z - target.prevZ));
                }
                break;
            case MIXER:
                attacks.field(VORTEX, tick, 80, attacks.reach(target, 7.6), self.motion.x, self.motion.z);
                break;
            case WIRE:
                if (self.motion.cruise == null) {
                    attacks.field(GRID, tick, 160, 8.5, target.x + self.motion.faceX * 3, target.z + self.motion.faceZ * 3);
                }
                break;
            default: break;
        }
        return true;
    }

    int resolve(int tick, Fighter enemy) {
        int total = 0;
        slowed = frozen = pulled = malletHit = recoiled = heavyRecoil = false;
        slamTicks = 0;
        for (int index = 0; index < self.shots.size(); ) {
            Projectile shot = self.shots.get(index);
            int age = tick - shot.fired;
            if (shot.finished >= 0 && age > shot.duration + lifetime(shot)) {
                self.shots.remove(index);
                self.shotRevision++;
                continue;
            }
            index++;
            if (shot.shape == GRID) GridHold.catchTarget(shot, enemy, tick);
            if (shot.shape.sample(shot, self.motion, enemy.motion, tick)) {
                self.shotRevision++;
                if (shot.shape == ICE && shot.part == Projectile.RETURN) {
                    if (shot.hit) enemy.chill = Math.max(enemy.chill, 12);
                    continue;
                }
                self.stats.resolve(shot);
                if (clash != null) clash.resolved(shot, tick);
                if (shot.hit) {
                    shot.evaded = false;
                    self.lastStrike = tick;
                    if (shot.part > 0) {
                        self.lastSpecial = tick;
                        if (shot.shape != ECHO && lastPeakCast != self.castStart && (shot.shape != STORM || shot.part == 3)) {
                            self.peak = true;
                            lastPeakCast = self.castStart;
                        }
                    }
                    boolean fracture = (shot.shape == SPRAY || shot.shape == ICE) && shatters(tick);
                    int amount = damage(shot, tick, enemy);
                    int left = Math.max(0, enemy.hp - total);
                    amount = enemy.kit.defend(shot, tick, amount, left, fracture);
                    if (left > 0) displacement(shot.shape, enemy.kit, tick);
                    if (shot.part > 0) self.stats.skillDamage += Math.min(amount, Math.max(0, enemy.hp - total));
                    total += amount;
                }
                if (!shot.hit && shot.evaded) {
                    enemy.stats.dodges++;
                    shot.evaded = false;
                    if (shot.part > 0 && shot.shape.locked() && close(shot, enemy.motion)) enemy.lastGraze = tick;
                }
            }
            if (age == shot.duration) {
                if (shot.shape == DISC_OUT && !shot.intercepted) recall(shot, tick);
                if (shot.shape == DISC_BACK) {
                    if (shot.part == 0) collect(tick, shot.hit);
                    else if (!shot.intercepted) gain((shot.hit ? 4 : 2) * UNIT);
                }
                if (shot.shape == STORM) {
                    boolean finalBolt = shot.part == 3;
                    attacks.field(ELECTRIC, tick, finalBolt ? 36 : 24, finalBolt ? 5.3 : 3.2,
                        shot.atX(age), shot.atZ(age));
                    if (finalBolt && stacks > 0) {
                        self.signal(CombatEvent.Type.DISCHARGE, tick, stacks, shot.atX(age), shot.atZ(age));
                        stacks = 0;
                    }
                }
            }
        }
        return total;
    }

    void recall(Projectile shot, int tick) {
        attacks.recall(shot, tick);
    }

    boolean locked(int tick) {
        return tick < lockUntil;
    }

    void lockShaft(int tick) {
        reinforced = true;
        self.motion.guard = kit.guardTicks;
        lockUntil = tick + kit.guardTicks;
        if (self.motion.cruise == null) stacks = 0;
        primed = 0;
        self.signal(CombatEvent.Type.LOCK, tick, 0);
    }

    void armor(int tick) {
        // The slide uses the nozzle. Finishing a spray here would give both actions for one charge.
        if (self.motion.dodge > 0) {
            self.casting = NONE;
            self.windup = 0;
            self.recover(self.motion.dodge + kit.interval);
        }
        stacks -= 4;
        armorUntil = tick + 12;
        self.signal(CombatEvent.Type.ARMOR, tick, 0);
    }

    private void displacement(AttackShape shape, Rework victim, int tick) {
        if (victim.locked(tick) || shape == VORTEX && locked(tick) && self.motion.cruise == null) return;
        if (tick < victim.armorUntil) {
            victim.armorUntil = 0;
            victim.self.signal(CombatEvent.Type.SHATTER, tick, 0);
            return;
        }
        if (shape == VORTEX) pulled = true;
        else if (shape == SLAM) heavyRecoil = true;
        else recoiled = true;
    }

    private int defend(Projectile shot, int tick, int amount, int left, boolean fracture) {
        int reduced;
        CombatEvent.Type event = null;
        if (clash != null) {
            reduced = clash.defend(shot, amount, tick);
            if (reduced < amount) event = kit == Loadout.HAMMER ? CombatEvent.Type.BRACE : CombatEvent.Type.REFRACT;
        } else if (self.motion.guard > 0) {
            boolean strong = locked(tick) && reinforced && (shot.shape == SLAM || fracture);
            reduced = guarded(shot.shape, amount, strong);
            if (strong) {
                reinforced = false;
                event = CombatEvent.Type.ABSORB;
            }
        } else return amount;
        int saved = Math.min(left, amount) - Math.min(left, reduced);
        self.stats.absorbed += saved;
        if (kit == Loadout.ARC && saved > 0) stacks = Math.min(120, stacks + saved);
        if (event != null && left > 0) self.signal(event, tick, saved);
        return reduced;
    }

    int guardDamage(AttackShape shape, int amount) {
        return guarded(shape, amount, false);
    }

    private int guarded(AttackShape shape, int amount, boolean strong) {
        double block = kit.absorption;
        if (shape == ETCH) block *= 0.75;
        if (strong) block *= 1.75;
        return Math.max(1, (int) Math.round(amount * (1 - block)));
    }

    private int lifetime(Projectile shot) {
        if (shot.shape == SLAM) return 28;
        return shot.part > 0 ? 14 : 9;
    }

    private boolean close(Projectile shot, Movement target) {
        double x = shot.atX(shot.duration), z = shot.atZ(shot.duration);
        if (shot.shape == ETCH) return AttackShape.line(target, shot.x, shot.z, x, z, shot.radius + 1) >= 0;
        return AttackShape.distance(target, x, z) <= shot.radius + 1;
    }

    private void collect(int tick, boolean hit) {
        gain((hit ? 5 : 2) * UNIT);
        if (hit) {
            if (stacks < 3) stacks++;
            passive(tick);
        } else {
            stacks = Math.max(0, stacks - 1);
        }
    }

    private void passive(int tick) {
        self.lastPassive = tick;
        self.stats.passives++;
    }

    private boolean shatters(int tick) {
        return tick > frozenAt && tick < brittleUntil;
    }

    private int damage(Projectile shot, int tick, Fighter enemy) {
        boolean basic = shot.part == 0;
        double power = basic ? kit.power : 0;
        int armor = enemy.kind.armor;
        switch (shot.shape) {
            case MALLET:
                malletHit = true;
                if (self.motion.ricochet) power = Ricochet.HAMMER_POWER;
                else power *= Math.max(0.70, Math.min(1.32, 1.0 - 1.24 * drift(enemy)));
                if (stacks > 0) {
                    stacks--;
                    power += 13;
                    passive(tick);
                }
                break;
            case SLAM:
                power = slamPower(shot, enemy.motion);
                armor = 0;
                slamTicks = slamStun(shot, enemy.motion, enemy.motion.guard > 0, enemy.motion.cruise != null);
                break;
            case SWEEP:
                // The edge needs room to accelerate. The third cut shears even thick armor.
                power *= Math.min(1.14, 0.68 + clearance(enemy) * 0.155);
                if (++stacks == 3) {
                    armor = 0;
                    power += Math.max(5, enemy.kind.armor - 1);
                    stacks = 0;
                    passive(tick);
                }
                break;
            case ECHO: power = kit.power * 0.43; break;
            case CROSS: power = kit.power * 2.4; break;
            case DISC_OUT: case DISC_BACK:
                if (!basic) {
                    int hits = shot.shape == DISC_OUT ? ++outgoingHits : ++returningHits;
                    power = hits <= 2 ? 22 : 5;
                }
                // A disc already touching the casing at the pivot cannot build up a second full hit.
                if (shot.shape == DISC_BACK && tick == shot.fired + 1) power *= 0.68;
                break;
            case BOLT:
                if (shot.part == Projectile.RETURN) power = 31;
                else power *= 0.92 + Math.min(0.11, shot.travel * 0.01);
                break;
            case STORM:
                power = enemy.kind.health * (shot.part == 1 ? 0.032 : shot.part == 2 ? 0.035 : 0.045);
                if (shot.part == 3) power += stacks;
                armor = 0;
                break;
            case ELECTRIC:
                power = 6;
                break;
            case SPRAY: case ICE:
                if (basic) {
                    double gap = clearance(enemy);
                    power *= 0.90 + Math.min(0.005 * Math.max(0, gap - 5), 0.04);
                }
                if (!basic) {
                    power = 8;
                    slowed = true;
                }
                decay = 42;
                stacks += basic ? 1 : 2;
                if (shatters(tick)) {
                    power += 22;
                    armor = 0;
                    brittleUntil = -1;
                    passive(tick);
                    self.signal(CombatEvent.Type.FRACTURE, tick, 0, enemy.motion.x, enemy.motion.z);
                }
                if (stacks >= 8) {
                    stacks -= 8;
                    frozen = true;
                    frozenAt = tick;
                    brittleUntil = tick + 48;
                    self.signal(CombatEvent.Type.BRITTLE, tick, 0, enemy.motion.x, enemy.motion.z);
                }
                break;
            case ROTOR:
                power += 0.62 * stacks;
                armor = Math.max(0, armor - stacks * 2);
                if (clearance(enemy) > 3) power *= 1.06;
                break;
            case VORTEX:
                power = 12;
                break;
            case WHIP:
                power *= tension(enemy);
                if (stacks < 3) stacks++;
                break;
            case GRID:
                power = 24 + stacks * 6;
                armor = 0;
                if (stacks > 0) {
                    stacks = 0;
                    passive(tick);
                }
                break;
            case BEAM:
                if (!shot.focused()) {
                    power *= 1 - 0.2 * dispersion(enemy.motion);
                    if (stacks < 3) stacks++;
                }
                break;
            case ETCH:
                power = etchPower(enemy.kind, stacks, self.motion.cruise != null);
                armor = 0;
                if (stacks > 0) {
                    stacks = 0;
                    passive(tick);
                }
                break;
            default: throw new AssertionError(shot.shape);
        }
        if (basic) {
            if (clash != null) power = Clash.power(shot, power);
            gain(kit == Loadout.LASER && self.motion.cruise == null ? 580 : kit.onHit);
            self.critical |= shot.critical;
            boolean steady = self.motion.ricochet && (shot.shape == MALLET || shot.shape == BEAM);
            double roll = steady ? 1 + (shot.roll - 1) * 0.2 : shot.roll;
            power *= roll * (shot.critical ? 1.14 : 1);
        }
        return strikeAmount(kit, power, armor, tick, basic);
    }

    static double etchPower(Machine target, int marks, boolean cruise) {
        return target.health * (cruise ? 0.17 + 0.025 * marks : 0.15 + 0.01 * marks);
    }

    private static double slamOffset(Projectile shot, Footprint target) {
        double dx = shot.atX(shot.duration) - target.x;
        double dz = shot.atZ(shot.duration) - target.z;
        return Math.max(0, Math.sqrt(Movement.square(dx, dz)) - SLAM_CENTER);
    }

    static int slamStun(Projectile shot, Footprint target, boolean guarded, boolean cruise) {
        if (guarded) return 8;
        return cruise && slamOffset(shot, target) == 0 ? CENTER_PIN : 16;
    }

    static double slamPower(Projectile shot, Footprint target) {
        double distance = slamOffset(shot, target);
        distance = Math.min(shot.radius, distance * shot.radius / (shot.radius + target.kind.depth * 0.5 - SLAM_CENTER));
        return target.kind.health * (0.12 - 0.067 * distance / shot.radius);
    }

    int strikeAmount(Loadout attacker, double power, int armor, int tick, boolean basic) {
        if (!self.motion.ricochet) return amount(power, armor, tick, basic);
        double scaled = power * Ricochet.scale(attacker, basic);
        return adjusted(scaled, armor, basic ? Ricochet.multiplier(tick) : 1);
    }

    static int amount(double power, int armor, int tick, boolean basic) {
        double boost = tick > OVERCLOCK && basic ? 1 + Math.min(1.7, (tick - OVERCLOCK) / 400.0) : 1;
        return adjusted(power, armor, boost);
    }

    private static int adjusted(double power, int armor, double boost) {
        if (armor > 0) power *= 100.0 / (100 + 1.5 * armor);
        return Math.max(1, (int) Math.round(power * boost));
    }

    private double tension(Fighter enemy) {
        double gap = clearance(enemy);
        double tension = gap > 9 ? 1.16 : gap < 3 ? 1.05 : 1;
        // A fast advance can get inside the whip while the cable is still paying out.
        if (drift(enemy) >= -0.20) return tension;
        double speed = Math.hypot(enemy.motion.vx, enemy.motion.vz);
        return tension * (1 - Math.min(0.5, Math.max(0, speed - 0.38) * 1.8));
    }

    private double drift(Fighter enemy) {
        Movement m = enemy.motion;
        return (m.x - m.prevX) * self.motion.faceX + (m.z - m.prevZ) * self.motion.faceZ;
    }

    private double clearance(Fighter enemy) {
        return clearance(enemy.motion);
    }

    // At long range a wider focal spot trades pulse intensity for coverage on the final shot.
    private double dispersion(Movement target) {
        return dispersion(clearance(target));
    }

    static double dispersion(double gap) {
        return Math.min(1, Math.max(0, (gap - 9.5) * 0.25));
    }

    private double clearance(Movement target) {
        double distance = Math.sqrt(Movement.square(target.x - self.motion.x, target.z - self.motion.z));
        return distance - self.kind.bodyRadius - target.kind.bodyRadius - 0.55;
    }

    void receive(int tick, Fighter attacker, int oldLoss, int newLoss) {
        // A little residual field damage must not erase the main strike one tick later.
        // Keep the true per-tick loss for HP, statistics, replays and on-damage triggers.
        if (tick - lastContact > 6 || tick - burstStart > 11) {
            burstStart = tick;
            burstDamage = 0;
            burstCritical = false;
        }
        lastContact = tick;
        burstDamage += self.damage;
        burstCritical |= self.hitCritical;
        int max = self.kind.health;
        gain(lossCharge(oldLoss, newLoss));
        if (kit == Loadout.HAMMER) stacks += stacksFromLoss(oldLoss, newLoss);
        if (kit == Loadout.ARC && capacitorAt < 0 && self.hp > 0 && newLoss * 6 / max > oldLoss * 6 / max) {
            capacitorAt = tick;
            self.signal(CombatEvent.Type.CAPACITOR, tick, 0);
        }

        Rework hit = attacker.kit;
        if (!self.motion.ricochet && !locked(tick)) {
            if (hit.pulled) self.motion.pull(attacker.motion.x, attacker.motion.z, SUCTION);
            else if (hit.heavyRecoil) self.motion.recoil(SLAM_RECOIL);
            else if (hit.recoiled) self.motion.recoil(0.045);
        }
        boolean heated = boost > 0 || kit == Loadout.CENTRIFUGE && stacks >= 2
            || kit == Loadout.MIXER && (stacks > 0 || self.motion.guard > 0);
        if (hit.slowed) self.chill = Math.max(self.chill, heated ? 10 : 18);
        if (hit.frozen) {
            self.chill = Math.max(self.chill, heated ? 12 : 24);
            if (self.casting != SPECIAL) self.stun = heated ? 6 : 12;
        }
        // One follow-up can cash in a clean center hit. Resolve it before releasing the target.
        if (hit.malletHit && tick < pinnedUntil) {
            self.stun = 0;
            pinnedUntil = 0;
        }
        if (hit.slamTicks == 0) return;
        if (protectedCast == self.castStart && self.casting == SPECIAL && self.released == 0 && self.hp > 0) {
            protectedCast = -1;
            self.signal(CombatEvent.Type.RESIST, tick, 0);
            return;
        }
        if (clash != null) clash.interrupt();
        self.stun = hit.slamTicks;
        pinnedUntil = self.stun == CENTER_PIN ? tick + CENTER_PIN : 0;
        if (self.casting == SPECIAL) {
            attacker.stats.interrupts++;
            self.interrupted = tick;
            if (self.released == 0) charge = INTERRUPT_REFUND * UNIT;
            if (self.shots.removeIf(shot -> shot.finished < 0 && (shot.shape.locked()
                    || shot.shape.field() && shot.fired > tick))) self.shotRevision++;
        }
        self.casting = NONE;
        self.windup = 0;
    }

    int displayedDamage() {
        return burstDamage | (burstCritical ? 1 << 15 : 0);
    }

    private boolean saveForStorm(Fighter other) {
        Observation seen = self.motion.pilot.rival;
        return other.kind == Machine.HAMMER && (seen.casting == SPECIAL || seen.energy >= 73);
    }

    private void allocateCapacitor(int tick, Fighter other) {
        if (capacitorAt < 0 || self.casting != SPECIAL || self.released != 0 || self.windup <= 0
                || protectedCast == self.castStart || !saveForStorm(other)) return;
        protectedCast = self.castStart;
        capacitorAt = -1;
        passive(tick);
        self.signal(CombatEvent.Type.INSULATE, tick, 0);
    }

    void counter(int tick, Fighter other) {
        if (capacitorAt < 0 || tick - capacitorAt < 6 || self.stun > 0) return;
        // Keep an exposed charge through the next approach if the hammer could interrupt.
        if (other.kind == Machine.HAMMER && tick - capacitorAt < 240
                && (saveForStorm(other) || self.energy() >= 48 || self.casting == SPECIAL && self.released == 0)) return;
        // Hold a poor shot briefly if the target is crossing the barrel.
        Observation seen = self.motion.pilot.rival;
        double lateral = seen.vz * self.motion.faceX - seen.vx * self.motion.faceZ;
        if (Math.abs(lateral) > 0.32 && tick - capacitorAt < 24) return;
        capacitorAt = -1;
        passive(tick);
        self.signal(CombatEvent.Type.RETURN_FIRE, tick, 0);
        attacks.ray(BOLT, other.motion, tick, Projectile.RETURN, 0, 1.15, 2);
    }
}
