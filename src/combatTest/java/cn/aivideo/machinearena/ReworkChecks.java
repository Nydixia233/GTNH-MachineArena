package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.Machine.*;

import java.util.EnumSet;
import java.util.List;

/** Rework regression cases exercise server events, including the intervals between damage samples. */
final class ReworkChecks {
    static void run() {
        check(Rules.fromPrefix("rework") == Rules.REWORK && Rules.fromPrefix("classic") == Rules.CLASSIC
            && Rules.fromPrefix("film") == Rules.TACTICAL, "Rule prefix");
        directedAttacks();
        focalSpread();
        defense();
        chilledRecovery();
        escapeRoutes();
        returningDisc();
        fields();
        overdrive();
        comboAndInterruption();
        TacticalChecks.run();
        castAndContact();
    }

    private static Movement at(Movement m, double x, double z) {
        m.prevX = m.x = x;
        m.prevZ = m.z = z;
        return m;
    }

    private static void directedAttacks() {
        Duel d = new Duel(HAMMER, CENTRIFUGE, 291, Rules.REWORK);
        Movement from = at(d.left.motion, 0, 0);
        Movement target = at(d.right.motion, 8, 0);
        AttackFactory factory = new AttackFactory(d.left, d.radius);
        Projectile swing = factory.swing(SWEEP, target, 0, 0, 2, 4, 1);
        check(!SWEEP.sample(swing, from, target, 1), "Early swing");
        check(SWEEP.sample(swing, from, target, 2) && swing.hit, "No melee at turning clearance");
        Projectile behind = factory.swing(SWEEP, target, 3, 0, 2, 4, -1);
        at(target, -8, 0);
        check(SWEEP.sample(behind, from, target, 5) && !behind.hit, "Hit behind the blade");
        at(target, 15, 0);
        Projectile far = factory.mallet(target, 5, 3.6, false);
        check(MALLET.sample(far, from, target, 8) && !far.hit, "Hammer became ranged");
        Projectile storm = factory.site(STORM, target, 9, 1, 10, 3, 0);
        Projectile etch = factory.ray(ETCH, target, 11, 1, 8, 1.24, 0);
        at(target, 12, 9);
        check(STORM.sample(storm, from, target, 19) && !storm.hit, "Lightning tracked a dodge");
        check(ETCH.sample(etch, from, target, 19) && !etch.hit, "Beam tracked a dodge");
        check(storm.atX(10) == 15 && storm.atZ(10) == 0, "Landing point changed");
    }

    private static void focalSpread() {
        Duel d = new Duel(LASER, CENTRIFUGE, 100, Rules.REWORK);
        at(d.left.motion, -11, 0);
        Movement other = at(d.right.motion, 11, 0);
        d.left.casting = Duel.SPECIAL;
        d.left.windup = Loadout.ETCH_LOCK;
        d.left.kit.fire(50, d.right);
        Projectile beam = d.left.shots.get(0);
        check(beam.shape == ETCH && Math.abs(beam.radius - 2.59) < 0.001, "Missing long-range spread");
        at(other, 0, 8);
        check(d.left.kit.resolve(50 + Loadout.ETCH_LOCK, d.right) == 0 && !beam.hit, "Spread followed the target");
    }

    private static void defense() {
        Duel d = new Duel(HAMMER, ARC, 83, Rules.REWORK);
        Duel.Fighter furnace = d.right;
        Movement body = at(furnace.motion, 11, 0);
        at(d.left.motion, -11, 0);
        body.evadeIn = 0;
        AttackFactory factory = new AttackFactory(d.left, d.radius);
        factory.site(SLAM, body, 30, 1, 10, 5.2, 0);
        furnace.bound = 1;
        body.steer(furnace, d.left, 5, 35);
        check(body.guard == 0 && body.dodge == 0, "Defended while bound");
        furnace.bound = 0;
        body.steer(furnace, d.left, 5, 36);
        check(body.guard == ARC.kit.guardTicks && furnace.kit.technique.remaining(36) > body.guard && body.dodge == 0, "Missing shield");
        int damage = d.left.kit.resolve(40, furnace);
        int stopped = furnace.stats.absorbed;
        check(stopped > 0 && stopped + damage == Math.round(ARC.health * 0.12), "Shield amount");
        check(d.left.stats.skillDamage == damage && BattleStats.decode(furnace.stats.encode()).absorbed == stopped,
            "Guard inflated damage or report");
        check(BattleStats.decode("1,1,0,0,0,0,0,0,0,5").absorbed == 0, "Old report");
        FighterFrame frame = new FighterFrame();
        frame.capture(d, furnace, 0, 0);
        check(frame.values[MachineEntity.BREACH] == body.guard << 16, "Guard overlaps boost");
        for (int t = 37; t < 37 + ARC.kit.guardTicks; t++) body.steer(furnace, d.left, 5, t);
        check(body.guard == 0 && furnace.kit.technique.remaining(57) > 0 && furnace.kit.stacks == Math.min(120, stopped), "Guard did not expire");
    }

    private static void chilledRecovery() {
        check(Rules.REWORK.recoveryTime(2, 2, 1) == 2, "Chill must delay the next recovery");
        check(Rules.REWORK.recoveryTime(3, 6, 4) == 5, "Rework skips every third tick");
        check(Rules.REWORK.recoveryTime(2, 1, 1) == 1, "Chill expired one tick too late");
        check(Rules.TACTICAL.recoveryTime(4, 8, 3) == 6, "Tactical still recovers on even ticks");
    }

    private static void escapeRoutes() {
        EnumSet<AttackShape> escaped = EnumSet.noneOf(AttackShape.class);
        for (Machine attacker : new Machine[] { CENTRIFUGE, WIRE, ARC, CRYO, MIXER }) {
            for (int seed = 0; seed < 8; seed++) {
                Duel d = new Duel(attacker, CUTTER, seed, Rules.REWORK);
                while (d.endedAt < 0) {
                    d.step();
                    for (Projectile p : d.left.shots) {
                        if (p.evaded) escaped.add(p.shape);
                    }
                    check(d.right.motion.evadeIn < 128, "Defense clock overflow");
                }
            }
        }
        check(escaped.containsAll(EnumSet.of(DISC_BACK, GRID, ELECTRIC, ICE, VORTEX)),
            "Missing threat response " + escaped);
    }

    private static void returningDisc() {
        Duel d = new Duel(CENTRIFUGE, HAMMER, 10, Rules.REWORK);
        Movement from = at(d.left.motion, -10, 0);
        Movement target = at(d.right.motion, 0, 0);
        AttackFactory factory = new AttackFactory(d.left, d.radius);
        Projectile out = factory.disc(target, 0, 0, 0);
        int turn = (int) out.duration;
        int contacts = samples(out, from, target, 0, turn);
        check(contacts == 1 && out.hit && out.finished < turn, "Disc must pierce and finish its path");
        factory.recall(out, turn);
        Projectile back = d.left.shots.get(1);
        check(back.x == out.atX(turn) && back.z == out.atZ(turn), "Disconnected return");
        check(samples(back, from, target, turn, (int) back.duration) == 1 && back.hit, "No second contact");
        factory.recall(out, turn);
        Projectile diverted = d.left.shots.get(2);
        at(from, -3, 16);
        check(samples(diverted, from, target, turn, (int) diverted.duration) == 1 && !diverted.hit,
            "Recall ignored owner movement");
    }

    private static int samples(Projectile shot, Movement owner, Movement target, int start, int count) {
        int n = 0;
        for (int i = 1; i <= count; i++) {
            if (shot.shape.sample(shot, owner, target, start + i)) n++;
        }
        return n;
    }

    private static void fields() {
        Duel d = new Duel(WIRE, LASER, 42, Rules.REWORK);
        Movement from = at(d.left.motion, -10, 0), target = at(d.right.motion, 0, 0);
        AttackFactory factory = new AttackFactory(d.left, d.radius);
        Projectile network = factory.field(GRID, 0, 160, 9.2, 0, 0);
        check(!touchesGrid(network, target) && GridHold.catches(network, target), "Enclosed without touching");
        at(target, postX(network, 0), postZ(network, 0));
        check(touchesGrid(network, target), "Network vertex");
        check(samples(network, from, target, 0, 159) == 16, "Grid pulse count");
        check(GRID.sample(network, from, target, 160) && !network.hit && network.finished == 160,
            "An unlatched grid must expire without dealing damage");
        Projectile ice = factory.field(ICE, 0, 60, 5, 0, 0);
        check(samples(ice, from, target, 0, 60) == 6 && !ice.hit, "Ice followed a moving victim");
        Projectile whirl = factory.field(VORTEX, 0, 80, 8, -10, 0);
        at(from, 3, 0);
        check(samples(whirl, from, target, 0, 80) == 10 && whirl.hit, "Vortex detached from rotor");
    }

    private static void overdrive() {
        Duel d = new Duel(CUTTER, CENTRIFUGE, 1491, Rules.REWORK);
        int active = 0;
        boolean used = false;
        int prior = 0;
        while (d.endedAt < 0) {
            int before = d.tick;
            d.step();
            if (d.tick == before) continue;
            if (d.left.kit.boost == Loadout.OVERDRIVE) {
                check(d.left.stats.skillDamage == prior && d.left.lastSpecial != d.tick, "Activation inflicted damage");
            }
            if (d.left.kit.boost > 0) {
                active++;
                used = true;
            } else if (used) break;
            for (Projectile s : d.left.shots) {
                check(s.shape != ECHO && s.shape != CROSS, "Overdrive must only enhance basic strikes");
            }
            prior = d.left.stats.skillDamage;
        }
        check(active == 120 && d.left.stats.skillDamage == 0, "Missing six-second enhanced cycle");
        check(CUTTER.kit.interval(120, 0) == 10 && CUTTER.kit.interval(0, 0) == 17, "Boost speed");
    }

    private static void comboAndInterruption() {
        Duel d = new Duel(HAMMER, LASER, 42, Rules.REWORK);
        Duel.Fighter victim = d.right;
        int[] ticks = { 20, 21, 33 };
        int[] amounts = { 95, 6, 8 };
        int[] expected = { 95, 101, 8 };
        FighterFrame frame = new FighterFrame();
        int total = 0;
        for (int i = 0; i < ticks.length; i++) {
            victim.damage = amounts[i];
            victim.kit.receive(ticks[i], d.left, total, total + amounts[i]);
            total += amounts[i];
            frame.capture(d, victim, 0, 0);
            int packed = frame.values[MachineEntity.DAMAGE];
            check((packed & 0xFFFF) == amounts[i] && (packed >>> 16) == expected[i], "Combo replaced a hit");
        }
        victim.casting = Duel.SPECIAL;
        victim.windup = 8;
        AttackFactory factory = new AttackFactory(victim, d.radius);
        factory.ray(ETCH, d.left.motion, 34, 1, 8, 1.24, 4);
        new AttackFactory(d.left, d.radius).site(SLAM, victim.motion, 28, 1, 10, 5.2, 0);
        int loss = d.left.kit.resolve(38, victim);
        victim.kit.receive(38, d.left, total, total + loss);
        check(victim.casting == Duel.NONE && victim.stun == 30 && victim.energy() == Duel.INTERRUPT_REFUND,
            "Hammer interrupt or refund");
        check(victim.shots.isEmpty() && victim.kit.resolve(42, d.left) == 0, "Cancelled beam still fired");
    }

    private static void castAndContact() {
        EnumSet<AttackShape> seen = EnumSet.noneOf(AttackShape.class);
        int earliest = Integer.MAX_VALUE, latest = 0;
        for (Machine kind : ROSTER) {
            Duel d = new Duel(kind, HAMMER, 241, Rules.REWORK);
            int lastRevision = -1;
            int first = -1;
            while (d.endedAt < 0) {
                d.step();
                Duel.Fighter f = d.left;
                if (first < 0 && f.castStart >= 0) first = f.castStart;
                check(f.energy() >= 0 && f.energy() <= 100, "Energy limits");
                if (lastRevision == f.shotRevision) continue;
                lastRevision = f.shotRevision;
                List<Projectile> copy = Projectile.decode(Projectile.encode(f.shots));
                check(copy.size() == f.shots.size(), "Lost simultaneous attacks");
                for (int i = 0; i < copy.size(); i++) {
                    Projectile original = f.shots.get(i), p = copy.get(i);
                    seen.add(p.shape);
                    check(p.shape == original.shape && p.variant == original.variant && p.contactTick == original.contactTick
                        && p.hit == original.hit && p.finished == original.finished
                        && Math.abs(p.radius - original.radius) < 0.0001, "Lost attack state");
                }
            }
            earliest = Math.min(earliest, first);
            latest = Math.max(latest, first);
            BattleStats report = d.left.stats;
            check(first > 0 && (kind == CUTTER ? report.skillDamage == 0 : report.skillDamage > 0)
                && report.skillDamage <= HAMMER.health - d.right.hp,
                "Invalid special damage " + kind);
            check(BattleStats.decode(report.encode()).skillDamage == report.skillDamage, "Invalid damage in report");
        }
        check(latest - earliest >= 160, "First casts synchronized");
        check(seen.equals(EnumSet.complementOf(EnumSet.of(LEGACY, ECHO, CROSS))), "Missing attack shape " + seen);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
