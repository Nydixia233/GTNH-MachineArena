package cn.aivideo.machinearena;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.stream.Stream;

import static cn.aivideo.machinearena.Machine.*;

/** Pair each credited dash or guard against the same tick without route credit or the offensive hold.
 * Takes ThreatAudit's counters.csv. All branches use the original response deadline. */
public final class CounterBranches {
    private final int seed, side, tick, windowStart, deadline, defenseEnd;
    private final Machine kind, rival;
    private final String shape, move;

    private CounterBranches(String[] row) {
        kind = row[0].equals("hammer") ? HAMMER : LASER;
        rival = kind == HAMMER ? LASER : HAMMER;
        seed = Integer.parseInt(row[2]);
        side = Integer.parseInt(row[3]);
        shape = row[4];
        move = row[5];
        tick = Integer.parseInt(row[6]);
        windowStart = Integer.parseInt(row[7]);
        deadline = Integer.parseInt(row[9]);
        defenseEnd = Integer.parseInt(row[row.length - 1]);
    }

    private String run(String branch) {
        Duel d = DecisionAudit.prefix(side > 0 ? kind : rival, side > 0 ? rival : kind, seed, tick - 1);
        Duel.Fighter a = side > 0 ? d.left : d.right, b = side > 0 ? d.right : d.left;
        Pilot pilot = a.motion.pilot;
        if (pilot.defense == null) pilot.defense = new DefensePlan(a, b);
        DefensePlan plan = pilot.defense;
        if (branch.equals("FLIP_WAIT")) plan.flipWaitAt = tick;
        if (branch.equals("NO_BONUS")) plan.ignoreCounterAt = tick;
        int hp = a.hp, other = b.hp, stacks = a.kit.stacks;
        int start = -1, fired = -1, hit = -1, special = -1, layers = -1, direct = -1;
        int option = -1, incoming = -1, lost = 0, dealt = 0, ownHit = -1, ended = -1;
        double gap = -1, estimated = -1, credit = -1, attackGap = -1;
        boolean spentStack = false;
        int expectedHit = -1;
        String action = "-";
        Projectile basic = null;
        while (d.endedAt < 0 && d.tick < tick + 60) {
            double before = DecisionAudit.gap(d);
            int priorStacks = a.kit.stacks, previous = b.hp;
            DecisionAudit.next(d);
            if (d.tick == tick) {
                if (plan.evaluated != tick) throw new IllegalStateException("Lost defense prefix");
                option = plan.selected;
                DefensePlan.Path p = plan.paths[option];
                action = p.move.name();
                estimated = p.gap;
                credit = p.counter;
                attackGap = p.attackGap;
                spentStack = p.spentStack;
                if (credit > 0) expectedHit = tick + p.strike;
                incoming = p.beforeAttack;
                if (branch.equals("LIVE") && (credit <= 0 || !action.equals(move) ||
                        defenseEnd != tick + p.duration || deadline != tick + p.reply || !plan.paths[0].first.shape.name().equals(shape))) {
                    throw new IllegalStateException("Mismatch with ThreatAudit at " + seed + "/" + tick);
                }
            }
            if (ownHit < 0 && a.hp < hp) ownHit = d.tick;
            if (pilot.order == Pilot.Order.SPECIAL && special < 0) special = d.tick;
            if ((pilot.order == Pilot.Order.BASIC || pilot.order == Pilot.Order.FINISH) && start < 0) {
                start = d.tick;
                layers = priorStacks;
                gap = before;
            }
            if (start >= 0 && fired < 0 && ended < 0) {
                for (Projectile shot : a.shots) {
                    if (shot.part != Projectile.BASIC || shot.fired != d.tick) continue;
                    basic = shot;
                    fired = d.tick;
                }
                if (basic == null && a.casting != Duel.NORMAL) ended = d.tick;
            }
            if (basic != null && basic.finished == d.tick && basic.hit) {
                hit = d.tick;
                direct = previous - b.hp;
            }
            if (d.tick < deadline) {
                lost = hp - a.hp;
                dealt = other - b.hp;
            }
        }
        return String.format(Locale.ROOT,
            "%s,%d,%d,%s,%s,%d,%d,%d,%s,%s,%d,%.3f,%.2f,%d,%d,%d,%d,%d,%d,%d,%.3f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.3f,%b,%d%n",
            kind.key, seed, side, shape, move, tick, windowStart, deadline, branch, action, option, estimated,
            credit, hp, other, incoming, stacks, ownHit, start, layers, gap, fired, hit, direct, special, lost, dealt,
            d.tick, hp - a.hp, other - b.hp, a.hp, b.hp, defenseEnd, attackGap, spentStack, expectedHit);
    }

    private static String compare(String[] row) {
        CounterBranches duel = new CounterBranches(row);
        return duel.run("LIVE") + duel.run("FLIP_WAIT") + duel.run("NO_BONUS");
    }

    public static void main(String[] args) throws IOException {
        System.out.println("actor,seed,side,shape,move,tick,windowStart,deadline,branch,action,option,projectedGap,credit,"
            + "hp,other,incoming,stacks,hurt,start,layers,gap,fired,hit,damage,special,lost,dealt,end,loss60,dealt60,finalHp,otherHp,defenseEnd,attackGap,spentStack,expectedHit");
        try (Stream<String> data = Files.readAllLines(Paths.get(args[0])).parallelStream()) {
            data.skip(1).map(line -> line.split(","))
                .filter(r -> r[0].equals("hammer") || r[1].equals("hammer"))
                .filter(r -> !r[5].equals("WALK"))
                .map(CounterBranches::compare).forEachOrdered(System.out::print);
        }
    }
}
