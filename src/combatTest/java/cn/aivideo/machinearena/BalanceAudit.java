package cn.aivideo.machinearena;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.IntStream;

/** CSV rows are ordered by roster, independent of worker scheduling. Statistics refer to the left slot. */
public final class BalanceAudit {
    private final int[] times;
    private int wins, draws, limit, noSkill, outside, overlap, heldTicks;
    private long basics, landed, skills, impacts, passives, dodges, ticks, frames;
    private double center, range;

    private BalanceAudit(int count) {
        times = new int[count];
    }

    private void run(Duel d, int index) {
        Duel.Fighter fighter = d.left;
        Movement a = fighter.motion, b = d.right.motion;
        double clearance = a.kind.bodyRadius + b.kind.bodyRadius + 0.55;
        int wallTicks = -Duel.COUNTDOWN;
        while (d.endedAt < 0) {
            int previous = d.tick;
            d.step();
            wallTicks++;
            if (d.tick == previous || d.tick < 0) continue;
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
        times[index] = d.endedAt;
        frames += wallTicks;
        basics += stats.basics;
        landed += stats.basicHits;
        skills += stats.parts;
        impacts += stats.partHits;
        passives += stats.passives;
        dodges += stats.dodges;
    }

    private void print(Machine a, Machine b) {
        Arrays.sort(times);
        int n = times.length;
        System.out.printf(Locale.ROOT, "%s,%s,%d,%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.3f,%.3f%n",
            a.key, b.key, n, wins, draws, 100.0 * wins / n, times[0] / 20.0,
            (times[(n - 1) / 2] + times[n / 2]) / 40.0, times[n - 1] / 20.0, frames / (n * 20.0),
            landed, basics, impacts, skills, passives, dodges, heldTicks, outside, overlap, limit, noSkill,
            center / ticks, range / ticks);
    }

    public static void main(String[] args) {
        Rules rules = Rules.valueOf(args[0]);
        int count = Integer.parseInt(args[1]);
        Machine[] machines = rules.roster();
        int size = machines.length;
        BalanceAudit[] result = new BalanceAudit[size * size];
        IntStream.range(0, result.length).parallel().forEach(i -> {
            BalanceAudit row = new BalanceAudit(count);
            for (int seed = 0; seed < count; seed++) {
                row.run(new Duel(machines[i / size], machines[i % size], seed, rules), seed);
            }
            result[i] = row;
        });
        System.out.println("left,right,games,wins,draws,win_pct,min_s,median_s,max_s,avg_s_with_slow,"
            + "hits,basics,skill_hits,parts,passives,dodges,wait_ticks,outside,overlap,timeout,no_skill,radial_ratio,gap");
        for (int i = 0; i < result.length; i++) result[i].print(machines[i / size], machines[i % size]);
    }
}
