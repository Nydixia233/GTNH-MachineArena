package cn.aivideo.machinearena;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.ToDoubleBiFunction;
import java.util.stream.IntStream;

/** CSV rows are ordered by roster, independent of worker scheduling. Statistics refer to the left slot. */
public final class BalanceAudit {
    private final int[] times;
    private int wins, draws, limit, noSkill, rightNoSkill, outside, overlap, heldTicks;
    private long basics, landed, skills, impacts, passives, dodges, ticks, frames;
    private double center, range;

    private BalanceAudit(int count) {
        times = new int[count];
    }

    static double roundClearance(Movement a, Movement b) {
        return a.kind.bodyRadius + b.kind.bodyRadius + 0.55;
    }

    private void run(Duel d, int index, ToDoubleBiFunction<Movement, Movement> contact) {
        Duel.Fighter fighter = d.left;
        Movement a = fighter.motion, b = d.right.motion;
        int wallTicks = -Duel.COUNTDOWN;
        while (d.endedAt < 0) {
            if (wallTicks > Duel.LIMIT * Duel.SLOW_RATE) {
                throw new IllegalStateException("Duel did not finish within the slow-motion bound");
            }
            int previous = d.tick;
            d.step();
            wallTicks++;
            if (d.tick == previous || d.tick < 0) continue;
            double clearance = contact.applyAsDouble(a, b);
            double distanceSq = Movement.square(a.x - b.x, a.z - b.z);
            double fromCenter = Movement.square(a.x, a.z);
            if (distanceSq + 1e-6 < clearance * clearance) overlap++;
            if (fromCenter > a.limit * a.limit + 1e-6 || Movement.square(b.x, b.z) > b.limit * b.limit + 1e-6) {
                outside++;
            }
            if ((fighter.attackState() & 1 << 26) != 0) heldTicks++;
            center += Math.sqrt(fromCenter) / a.limit;
            range += Math.sqrt(distanceSq) - (a.kind.depth + b.kind.depth) * 0.5;
            ticks++;
        }
        if (fighter.result == Duel.WIN) wins++;
        if (fighter.result == Duel.DRAW) draws++;
        if (d.endedAt == Duel.LIMIT) limit++;
        BattleStats stats = fighter.stats;
        if (stats.casts == 0) noSkill++;
        if (d.right.stats.casts == 0) rightNoSkill++;
        times[index] = d.endedAt;
        frames += wallTicks;
        basics += stats.basics;
        landed += stats.basicHits;
        skills += stats.parts;
        impacts += stats.partHits;
        passives += stats.passives;
        dodges += stats.dodges;
    }

    private void print(Machine a, Machine b, boolean extended) {
        Arrays.sort(times);
        int n = times.length;
        System.out.printf(Locale.ROOT, "%s,%s,%d,%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.3f,%.3f%s%n",
            a.key, b.key, n, wins, draws, 100.0 * wins / n, times[0] / 20.0,
            (times[(n - 1) / 2] + times[n / 2]) / 40.0, times[n - 1] / 20.0, frames / (n * 20.0),
            landed, basics, impacts, skills, passives, dodges, heldTicks, outside, overlap, limit, noSkill,
            center / ticks, range / ticks, extended ? "," + rightNoSkill : "");
    }

    public static void main(String[] args) {
        audit(args, BalanceAudit::roundClearance);
    }

    static void audit(String[] args, ToDoubleBiFunction<Movement, Movement> contact) {
        Rules rules = Rules.valueOf(args[0]);
        Machine[] machines = rules.roster();
        int size = machines.length;
        if (args.length == 2 && "--roster".equals(args[1])) {
            for (Machine machine : machines) System.out.println(machine.key);
            return;
        }
        int count = Integer.parseInt(args[1]);
        int first = args.length >= 3 ? Integer.parseInt(args[2]) : 0;
        if (count < 1 || first < 0 || first > Integer.MAX_VALUE - count + 1
            || args.length == 4 || args.length > 5) throw new IllegalArgumentException("Invalid seed range or pair");
        Machine[] left;
        Machine[] right;
        if (args.length == 5) {
            Machine a = Machine.byName(args[3]);
            Machine b = Machine.byName(args[4]);
            if (!rules.accepts(a) || !rules.accepts(b)) throw new IllegalArgumentException("Unknown machine");
            left = a == b ? new Machine[] { a } : new Machine[] { a, b };
            right = a == b ? new Machine[] { b } : new Machine[] { b, a };
        } else {
            left = new Machine[size * size];
            right = new Machine[size * size];
            for (int i = 0; i < left.length; i++) {
                left[i] = machines[i / size];
                right[i] = machines[i % size];
            }
        }
        BalanceAudit[] result = new BalanceAudit[left.length];
        IntStream.range(0, result.length).parallel().forEach(i -> {
            BalanceAudit row = new BalanceAudit(count);
            for (int seed = 0; seed < count; seed++) {
                row.run(new Duel(left[i], right[i], first + seed, rules), seed, contact);
            }
            result[i] = row;
        });
        boolean extended = args.length >= 3;
        System.out.println("left,right,games,wins,draws,win_pct,min_s,median_s,max_s,avg_s_with_slow,"
            + "hits,basics,skill_hits,parts,passives,dodges,wait_ticks,outside,overlap,timeout,no_skill,radial_ratio,gap"
            + (extended ? ",right_no_skill" : ""));
        for (int i = 0; i < result.length; i++) result[i].print(left[i], right[i], extended);
    }
}
