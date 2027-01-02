package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

import java.util.List;
import java.util.Random;
import java.util.function.DoubleSupplier;

/** Run the server combat regressions without a Minecraft world. */
public final class DuelChecks {
    public static void main(String[] args) {
        HullChecks.run();
        CruiseChecks.run();
        RosterChecks.run();
        ClashChecks.run();
        ReactionChecks.run();
        trajectories();
        nearMisses();
        hammerInterrupts();
        simultaneousHits();
        replay();
        report();
        structureProfiles();
        tactics();
        expandedRoster();
        ReworkChecks.run();
        BroadcastChecks.run();
        for (Rules rules : Rules.values()) checkPairs(rules);
        duration(new Duel(CUTTER, CUTTER, 103, Rules.REWORK, new MaxDamage(103)));
    }

    // These archived pilot scenarios rely on the pre-ricochet disc separation and rectangular
    // shot targets. Install those fixtures only here. All game entries exercise the live hull.
    static Duel steering(Machine first, Machine second, long seed) {
        return steering(first, second, seed, Duel.damageRolls(seed, Rules.REWORK));
    }

    static Duel steering(Machine first, Machine second, long seed, DoubleSupplier rolls) {
        Duel duel = new Duel(first, second, seed, Rules.REWORK, rolls, false);
        for (Movement m : new Movement[] {duel.left.motion, duel.right.motion}) {
            m.path = null;
            double w = m.kind.width * 0.5, d = m.kind.depth * 0.5;
            MachineHull.Strip box = new MachineHull.Strip(-w, w, -d) {
                @Override
                double entry(double x, double z, double u, double v, double pad) {
                    return Projectile.enter(x, z, u, v, w + pad, d + pad);
                }
            };
            box.front = d;
            m.strips = new MachineHull.Strip[] {box};
        }
        return duel;
    }

    private static void checkPairs(Rules rules) {
        for (Machine left : rules.roster()) {
            require(Machine.byController(left.controller) == left && Machine.byName(left.key) == left,
                "Ambiguous roster entry " + left);
            for (Machine right : rules.roster()) {
                for (int seed = 0; seed < 32; seed++) {
                    duration(new Duel(left, right, seed, rules));
                    duration(new Duel(left, right, seed, rules, new MaxDamage(seed)));
                }
            }
        }
    }

    private static void trajectories() {
        require(Projectile.enter(-10, 0, 10, 0, 2, 1) == 0.4, "Fast crossing");
        require(Projectile.enter(2, 6, 2, -4, 2, 1) == 0.5, "Glancing contact");
        require(Projectile.enter(2.01, 6, 2.01, -4, 2, 1) < 0, "Parallel miss");
        require(Projectile.enter(0, 0, 0, 0, 2, 1) == 0, "Inside the footprint");
        Duel d = new Duel(CUTTER, HAMMER, 1491);
        until(d, 10);
        Projectile cutter = d.left.shots.get(0);
        Projectile hammer = d.right.shots.get(0);
        double x = cutter.atX(100), z = cutter.atZ(100);
        require(d.left.hp == CUTTER.health && d.right.hp == HAMMER.health, "Launch cannot deal damage");
        until(d, 21);
        require(!hammer.hit && d.left.hp == CUTTER.health, "No damage before arrival");
        until(d, 22);
        require(hammer.hit && d.left.hp < CUTTER.health && d.left.lastHit == 22, "First contact");
        until(d, 40);
        require(cutter.finished == 40 && !cutter.hit && d.right.hp == HAMMER.health, "Miss at rail");
        require(d.left.passiveProgress() == 0 && d.left.energy() == 51, "Miss gives no passive or hit EU");
        require(x == cutter.atX(100) && z == cutter.atZ(100)
            && Math.abs(Math.hypot(x, z) - d.radius) < 1e-6, "Locked trajectory");
        until(d, 206);
        require(d.right.lastSpecial < 0 && d.left.stun == 0 && d.slowFrame == -1, "Dodged slam");
        until(d, 275);
        require(d.left.lastSpecial == 275 && d.right.breach == 60, "Last blade connects after two dodges");
        require(d.right.lastGraze < 0, "Hit and glancing blade in the same volley");
        List<Projectile> replay = Projectile.decode(Projectile.encode(d.left.shots));
        require(replay.size() == d.left.shots.size(), "Late spectator has all shots");
        for (int i = 0; i < replay.size(); i++) {
            Projectile a = replay.get(i), b = d.left.shots.get(i);
            require(a.hit == b.hit && a.finished == b.finished && a.part == b.part
                && Math.abs(a.atZ(99) - b.atZ(99)) < 0.0001, "Flight snapshot");
        }
    }

    private static void nearMisses() {
        require(passAt(3.50, true, 1).grazed(), "Confirmed sidestep through the outer margin");
        require(!passAt(3.50, false, 1).grazed(), "Walking past a ray is not a sidestep");
        require(!passAt(4.10, true, 1).grazed(), "Wide miss");
        require(!passAt(3.12, true, 1).grazed(), "Impact overrides evasion");
        require(!passAt(3.10, true, Projectile.BASIC).grazed(), "No ultimate cue on basic shots");
    }

    private static Projectile passAt(double z, boolean dodge, int part) {
        Duel d = new Duel(LASER, HAMMER, 1, Rules.TACTICAL);
        Movement target = d.right.motion;
        Projectile shot = Projectile.launch(d.left.motion, target, 0, part, d.radius);
        target.z = target.prevZ = z;
        shot.evaded = dodge;
        for (int tick = 1; tick <= 40; tick++) {
            require(!shot.grazed(), "Unresolved flight");
            if (shot.resolve(LASER, target, tick)) return shot;
        }
        throw new AssertionError("Projectile did not reach the rail");
    }

    private static void hammerInterrupts() {
        Duel early = new Duel(HAMMER, HAMMER, 1);
        until(early, 295);
        require(early.left.interrupted == 295 && early.left.released == 0, "Windup interruption");
        require(early.left.energy() == 60 && early.left.stun == 15, "Refund on a cancelled windup");

        Duel late = new Duel(CUTTER, HAMMER, 10);
        until(late, 235);
        require(late.left.lastSpecial == 232 && late.left.released == 2, "Two blades launched");
        require(late.left.interrupted == 235 && late.left.energy() == 0, "No refund after launch");
        until(late, 236);
        require(late.left.lastSpecial == 236 && late.right.breach == 60, "Second blade survives the stun");
        until(late, 250);
        require(late.left.released == 2 && late.left.lastSpecial == 236, "No third blade");
    }

    private static void simultaneousHits() {
        Duel duel = new Duel(CRYO, ARC, 296);
        until(duel, 778);
        require(duel.left.lastGraze == 778 && duel.right.lastSpecial != 778, "Confirmed close arc miss");
        until(duel, 2168);
        require(duel.left.damage == 120 && duel.right.damage == 58, "Simultaneous hits");
        require(duel.right.chill == 48 && duel.slowFrame == 0, "Shared slow motion on two ultimates");
        for (int i = 1; i <= 12; i++) {
            duel.step();
            require(duel.tick == 2168 + i / 3 && duel.right.chill == 48 - i / 3, "Status clock");
        }
        require(duel.slowFrame == -1, "Slow motion ends");
        until(duel, 2178);
        require(duel.left.lastHit == 2178 && duel.left.damage == 24, "Counter travels before dealing damage");

        Duel multi = new Duel(CUTTER, ARC, 0);
        until(multi, 244);
        require(multi.left.lastSpecial == 244 && multi.right.lastPassive == 240,
            "Only the first connecting blade activates feedback");
        until(multi, 254);
        require(multi.left.lastHit == 251 && multi.right.lastPassive == 240, "One counter per cast");

        Duel draw = new Duel(HAMMER, HAMMER, 142);
        until(draw, 2709);
        require(draw.left.hp == 0 && draw.right.hp == 0 && draw.left.result == Duel.DRAW
            && draw.right.result == Duel.DRAW, "Mutual destruction");
    }

    private static void replay() {
        Duel duel = new Duel(CUTTER, HAMMER, 1491);
        int elapsed = duration(duel);
        require(duel.endedAt == 2333 && elapsed == 2389, "Replay clock or peak count changed");
        require(duel.left.hp == 8 && duel.right.hp == 0 && duel.left.result == Duel.WIN, "Replay verdict");
        require(duel.left.shots.stream().noneMatch(s -> s.finished < 0), "No shots after a verdict");
    }

    private static void report() {
        Duel d = new Duel(CUTTER, HAMMER, 1491);
        until(d, 2310);
        require(d.left.hp == 8 && d.right.hp == 1 && d.left.energy() == 100
                && (d.left.attackState() >>> 8 & 255) == 11, "Charged but recovering");
        until(d, 2321);
        require(d.left.casting == Duel.SPECIAL, "First ready tick");
        until(d, 2333);
        BattleStats l = BattleStats.decode(d.left.stats.encode());
        BattleStats r = BattleStats.decode(d.right.stats.encode());
        require(l.basicHits + l.partHits + r.basicHits + r.partHits == 169, "Report hit count");
        require(l.basics + l.parts + r.basics + r.parts == 217, "Report resolved attacks");
        require(r.interrupts == 1 && l.interrupts == 0, "Interrupt attribution");
        require(l.passives == l.basicHits / 3 && l.biggestHit > 0 && r.biggestHit > 0, "Passives and damage");
        require(l.dodges <= r.basics + r.parts - r.basicHits - r.partHits, "Dodge requires a miss");
        require(l.encode().equals(d.left.stats.encode()), "Report round trip");
    }

    private static void structureProfiles() {
        int blocks = 0;
        for (Machine m : CLASSICS) {
            blocks += m.blocks;
            require(m.structure.frontY >= 0.5 && m.structure.frontY < m.height, "Controller height");
        }
        require(blocks == 842, "Original structure count");
        require(CUTTER.structure.frontX == -2 && ARC.structure.frontX == -2, "Off-centre controller");
        require(HAMMER.structure.casing('C').equals("ForgeCasing") && HAMMER.structure.casing('B') == null,
            "Only replace the matching element");
        StructureProfile example = new StructureProfile(1, 3, 3, 3, 9, 1, 2, 0, 'A', "Metal", "S");
        example.alternative('B', "Glass");
        require(example.required('S') && example.casing('S') == null && !example.required('B')
            && example.casing('B').equals("Glass"), "Position-specific mandatory and convertible hatches");
    }

    private static void expandedRoster() {
        require(Rules.CLASSIC.roster().length == 4 && !Rules.CLASSIC.accepts(LASER), "Classic roster");
        require(LASER.structure.required('s') && LASER.structure.casing('s') == null
            && LASER.structure.casing('a').equals("LaserContainmentCasing"), "Fixed laser source");
        for (Machine type : new Machine[] { MIXER, CENTRIFUGE, WIRE, LASER }) {
            Duel d = new Duel(type, HAMMER, 501, Rules.TACTICAL);
            boolean landed = false;
            while (d.endedAt < 0) {
                int tick = d.tick;
                d.step();
                if (tick == d.tick || d.tick < 0) continue;
                if (d.right.bound > 0) require(d.right.motion.dodge == 0, "Snare prevents dodging");
                if (d.left.lastSpecial != d.tick || d.endedAt >= 0) continue;
                landed = true;
                if (type == WIRE) require(d.right.bound == WIRE.skill.effectTicks, "Wire duration");
                if (type == LASER && d.left.shots.stream().noneMatch(s -> s.part == 0 && s.finished == d.tick && s.hit)) {
                    int expected = LASER.skill.damage * (d.tick > Duel.OVERCLOCK ? 2 : 1);
                    require(d.right.damage == expected, "Laser ignores armor");
                }
            }
            require(landed && d.left.stats.passives > 0, "New skill or passive never triggered: " + type);
            if (type == CENTRIFUGE) require(d.left.stats.parts > d.left.stats.casts, "Two discs per cast");
            if (type == WIRE) require(d.left.stats.passives == d.left.stats.basicHits / 4, "Fourth hit pierces");
        }
    }

    private static void tactics() {
        require(Rules.CLASSIC.power(CRYO) == 16 && Rules.TACTICAL.power(CRYO) == 17, "Cold base power");
        require(Rules.CLASSIC.freezeRange() == 6.5 && Rules.TACTICAL.freezeRange() == 12, "Cold range");
        for (Machine type : CLASSICS) {
            Duel a = new Duel(type, ARC, 3371, Rules.TACTICAL);
            Duel b = new Duel(type, ARC, 3371, Rules.TACTICAL);
            int waiting = 0;
            while (a.endedAt < 0) {
                a.step();
                b.step();
                require(a.left.hp == b.left.hp && a.right.hp == b.right.hp && a.left.motion.x == b.left.motion.x
                    && a.right.motion.z == b.right.motion.z && a.tick == b.tick, "Tactical replay drift");
                if ((a.left.attackState() & 1 << 26) != 0) {
                    require(a.left.energy() == Duel.MAX_EU && a.left.casting == Duel.NONE, "EU lost while waiting");
                    waiting++;
                } else {
                    waiting = 0;
                }
                require(waiting <= type.tactic.patience, "Unbounded tactical delay");
            }
            require(a.left.stats.casts > 0 && a.right.stats.casts > 0, "Both sides can cast");
        }
    }

    private static int duration(Duel duel) {
        int elapsed = -Duel.COUNTDOWN;
        while (duel.endedAt < 0 && elapsed <= Duel.LIMIT * Duel.SLOW_RATE) {
            duel.step();
            elapsed++;
            Movement a = duel.left.motion, b = duel.right.motion;
            double gap = MachineHull.contact(a, b);
            require(Movement.square(a.x - b.x, a.z - b.z) + 1e-6 >= gap * gap, "Overlapping machines");
            if (a.path != null) {
                require(ArenaRail.excess(a) <= 1e-6 && ArenaRail.excess(b) <= 1e-6, "Casing outside the rail");
            } else {
                require(Movement.square(a.x, a.z) <= a.limit * a.limit + 1e-6
                    && Movement.square(b.x, b.z) <= b.limit * b.limit + 1e-6, "Outside the rail");
            }
        }
        require(duel.endedAt > Duel.OVERCLOCK && duel.endedAt < Duel.LIMIT,
            duel.left.kind + " / " + duel.right.kind + " ended at " + duel.endedAt);
        return elapsed;
    }

    private static void until(Duel duel, int tick) {
        while (duel.tick < tick && duel.endedAt < 0) duel.step();
        require(duel.tick == tick, "Duel ended before tick " + tick);
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    /** Keep varied starting energy, then force the shortest recovery, highest roll and every crit. */
    private static final class MaxDamage implements DoubleSupplier {
        private final Random start;
        private int index;

        MaxDamage(int seed) {
            start = new Random(seed);
        }

        @Override
        public double getAsDouble() {
            int draw = index++ - 4;
            if (draw < 0) return start.nextDouble();
            return draw % 3 == 1 ? Math.nextDown(1.0) : 0;
        }
    }
}
