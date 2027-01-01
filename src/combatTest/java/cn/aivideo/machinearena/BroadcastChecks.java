package cn.aivideo.machinearena;

import java.util.Arrays;
import java.util.EnumSet;

import static cn.aivideo.machinearena.Machine.*;

/** The recorded duel runs through the same calls as the live server. */
public final class BroadcastChecks {
    static void run() {
        verify(CUTTER, HAMMER, 1491, Rules.CLASSIC);
        verify(CRYO, ARC, 296, Rules.CLASSIC);
        verify(HAMMER, HAMMER, 142, Rules.CLASSIC);
        verify(ARC, HAMMER, 215, Rules.CLASSIC);
        pairedFrames(CUTTER, HAMMER, 1491, Rules.CLASSIC);
        pairedFrames(CRYO, ARC, 296, Rules.CLASSIC);
        pairedFrames(MIXER, CENTRIFUGE, 900, Rules.TACTICAL);
        pairedFrames(LASER, WIRE, 152, Rules.TACTICAL);
        check(new FilmPlan(ARC, HAMMER, 215, Rules.CLASSIC).speedLimit == 3, "Long duel fallback");
        for (Machine gold : ROSTER) {
            for (Machine blue : ROSTER) {
                verify(gold, blue, 351, Rules.TACTICAL);
                verify(gold, blue, 351, Rules.REWORK);
            }
        }
        pairedFrames(CUTTER, HAMMER, 1491, Rules.REWORK);
        pairedFrames(ARC, CENTRIFUGE, 3371, Rules.REWORK);
        pairedFrames(WIRE, LASER, 152, Rules.REWORK);
        pairedFrames(CRYO, MIXER, 296, Rules.REWORK);
        FilmPlan choice = FilmPlan.best(CUTTER, HAMMER, Rules.CLASSIC, 1488, 12);
        FilmPlan again = FilmPlan.best(CUTTER, HAMMER, Rules.CLASSIC, 1488, 12);
        check(choice.seed == again.seed && choice.score() == again.score(), "Seed search changed");
        check(choice.frames <= FilmPlan.CEILING, "No short candidate");
        check(FilmPlan.best(CRYO, ARC, Rules.CLASSIC, 296, 1).clashes >= 1, "Simultaneous casts");
        for (int seed : new int[] { -1, 0, 2, Integer.MAX_VALUE }) {
            bracket(Rules.CLASSIC, 4, seed);
            bracket(Rules.TACTICAL, 4, seed);
            bracket(Rules.TACTICAL, 8, seed);
            bracket(Rules.REWORK, 8, seed);
        }
    }

    private static void verify(Machine gold, Machine blue, int seed, Rules rules) {
        Duel regular = new Duel(gold, blue, seed, rules);
        Duel recorded = new Duel(gold, blue, seed, rules);
        FilmPlan plan = new FilmPlan(gold, blue, seed, rules);
        int calls = 0;
        for (int frame = 0; frame < plan.frames; frame++) {
            int count = plan.steps(frame);
            check(count >= 1 && count <= plan.speedLimit && plan.speedLimit <= 3, "Invalid speed");
            for (int i = 0; i < count; i++) {
                recorded.step();
                if (count > 1) {
                    check(recorded.tick > 0 && recorded.tick < plan.battleTicks - FilmPlan.TAIL, "Compressed finale");
                    check(recorded.slowFrame < 0 && !active(recorded.left, recorded.tick)
                        && !active(recorded.right, recorded.tick), "Compressed ultimate");
                }
            }
            calls += count;
        }
        while (regular.endedAt < 0 || regular.tick < regular.endedAt + FilmPlan.OUTRO) regular.step();
        check(calls == plan.natural && recorded.endedAt == plan.battleTicks && recorded.tick == regular.tick,
            "Film playback length mismatch");
        check((plan.frames - plan.protectedFrames) * plan.speedLimit >= plan.natural - plan.protectedFrames,
            "Protected frames");
        int minimum = rules == Rules.REWORK ? Math.min(plan.natural, 1700) : 1700;
        check(plan.frames >= minimum && plan.frames <= FilmPlan.CEILING, "Preview outside target");
        check(recorded.left.result == plan.result && regular.left.result == plan.result, "Wrong verdict");
        if (regular.left.motion.x != recorded.left.motion.x || regular.right.motion.x != recorded.right.motion.x)
            System.err.println("Divergence " + gold + "/" + blue + " seed=" + seed + " rule=" + rules);
        compare(regular.left, recorded.left);
        compare(regular.right, recorded.right);
    }

    // Each snapshot must stand alone even when a spectator joins mid-cast or misses earlier frames.
    private static void pairedFrames(Machine gold, Machine blue, int seed, Rules rules) {
        Duel duel = new Duel(gold, blue, seed, rules);
        FilmPlan plan = new FilmPlan(gold, blue, seed, rules);
        FighterFrame a = new FighterFrame(), b = new FighterFrame();
        for (int i = 0; i <= plan.frames; i++) {
            a.capture(duel, duel.left, plan.frames, i);
            b.capture(duel, duel.right, plan.frames, i);
            String packet = FighterFrame.encode(a, b);
            check(packet.length() < 32767, "Duel frame exceeds the watcher limit");
            FighterFrame first = new FighterFrame(), second = new FighterFrame();
            FighterFrame.decode(packet, first, second);
            check(Arrays.equals(first.values, a.values) && Arrays.equals(second.values, b.values)
                && first.shots.equals(a.shots) && second.shots.equals(b.shots), "Inconsistent pair");
            check(first.values[MachineEntity.TIME] == duel.tick && second.values[MachineEntity.TIME] == duel.tick
                && first.values[MachineEntity.HP] == duel.left.hp && second.values[MachineEntity.HP] == duel.right.hp,
                "Out of step with combat");
            if (i < plan.frames) {
                for (int step = 0; step < plan.steps(i); step++) duel.step();
            }
        }
        check(a.shots.endsWith("|" + duel.left.stats.encode()) && b.shots.endsWith("|" + duel.right.stats.encode()),
            "Missing spectator report");
    }

    private static boolean active(Duel.Fighter f, int tick) {
        if (f.casting == Duel.SPECIAL || f.interrupted == tick) return true;
        for (Projectile p : f.shots) {
            if (p.part <= 0) continue;
            if (p.shape.field()) {
                if (tick <= p.fired + 5) return true;
            } else if (p.shape.disc()) {
                if (tick <= p.fired + p.duration) return true;
            } else if (p.finished < 0 || p.finished == tick) return true;
        }
        return false;
    }

    private static void compare(Duel.Fighter a, Duel.Fighter b) {
        check(a.hp == b.hp && a.motion.x == b.motion.x && a.motion.z == b.motion.z
            && a.stats.encode().equals(b.stats.encode()), "Recorded result diverged " + a.kind
                + " HP " + a.hp + "/" + b.hp + " X " + a.motion.x + "/" + b.motion.x
                + " Z " + a.motion.z + "/" + b.motion.z + " stats " + a.stats.encode() + "/" + b.stats.encode());
    }

    private static void bracket(Rules rules, int size, int seed) {
        Tournament cup = new Tournament(rules, size, seed);
        Tournament duplicate = new Tournament(rules, size, seed);
        EnumSet<Machine> entrants = EnumSet.noneOf(Machine.class);
        for (int i = size; i < 2 * size; i++) {
            check(cup.slot(i) == duplicate.slot(i) && entrants.add(cup.slot(i)), "Draw not reproducible");
        }
        Machine a = cup.gold(), b = cup.blue();
        cup.start();
        cup.finish(Duel.DRAW);
        check(cup.draws() == 1 && cup.gold() == b && cup.blue() == a && cup.bout() == 0
            && cup.matchSeed() == seed + 1 && cup.slot(size / 2) == null, "Draw must swap and replay");
        while (cup.winner() == null) {
            cup.start();
            cup = Tournament.restore(cup.snapshot());
            check(cup.playing() && cup.gold() != cup.blue() && cup.rules == rules, "Broken live bracket");
            Duel d = new Duel(cup.gold(), cup.blue(), cup.matchSeed(), rules);
            while (d.endedAt < 0) d.step();
            int parent = cup.round() / 2 + cup.bout();
            Machine winner = d.left.result == Duel.WIN ? cup.gold() : cup.blue();
            cup.finish(d.left.result);
            check(!cup.playing() && cup.slot(parent) == (d.left.result == Duel.DRAW ? null : winner), "Bad advance");
            check(cup.played() < 50, "Bracket stalled");
        }
        check(entrants.contains(cup.winner()) && cup.played() >= size, "Invalid champion");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
