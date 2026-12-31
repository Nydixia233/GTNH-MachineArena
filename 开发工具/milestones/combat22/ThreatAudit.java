package cn.aivideo.machinearena;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** First prediction on the route actually selected, one row of counts per
 * incoming shape. Unseen and concurrent attacks stay outside the error rates.
 * With a fourth argument "all", the third file contains every comparable
 * settlement instead of only incorrect first predictions.
 * Counter windows use only the first new basic attack, never one already flying. */
public final class ThreatAudit {
    private static final class Totals {
        int samples, overlapped, unseen, hit, miss, extra, missed, errors, absolute, max;
        int dash, blocked, walked, opportunities, ready, started, fired, landed, safe, dealt, lost;

        void add(Totals t) {
            samples += t.samples;
            overlapped += t.overlapped;
            unseen += t.unseen;
            hit += t.hit;
            miss += t.miss;
            extra += t.extra;
            missed += t.missed;
            errors += t.errors;
            absolute += t.absolute;
            max = Math.max(max, t.max);
            dash += t.dash;
            blocked += t.blocked;
            walked += t.walked;
            opportunities += t.opportunities;
            ready += t.ready;
            started += t.started;
            fired += t.fired;
            landed += t.landed;
            safe += t.safe;
            dealt += t.dealt;
            lost += t.lost;
        }

        void print(Machine actor, Machine source, AttackShape shape, String move) {
            System.out.println(actor.key + "," + source.key + "," + shape + "," + move + "," + samples + "," + overlapped
                + "," + unseen + "," + hit + "," + miss + "," + extra + "," + missed + "," + errors
                + "," + absolute + "," + max + "," + dash + "," + blocked + "," + walked + ","
                + opportunities + "," + ready + "," + started + "," + fired + "," + landed + ","
                + safe + "," + dealt + "," + lost);
        }
    }

    private static final class Warning {
        final Projectile shot;
        final Totals totals;
        boolean shared, evaluated;
        int estimated = -1;
        int firstTick, firstOriginal, firstIndex;
        int lastTick, lastOriginal, lastIndex, lastEstimate;
        DefensePlan.Move move;

        Warning(Projectile shot, Totals totals) {
            this.shot = shot;
            this.totals = totals;
        }

        void read(int tick, DefensePlan plan) {
            if (plan == null || plan.evaluated != tick) return;
            DefensePlan.Path original = plan.paths[0];
            DefensePlan.Path selected = plan.paths[plan.selected];
            lastTick = tick;
            lastOriginal = original.first == shot ? tick + original.delay - 1 : -1;
            lastEstimate = selected.first == shot ? tick + selected.delay - 1 : -1;
            lastIndex = plan.selected;
            if (evaluated) return;
            evaluated = true;
            move = selected.move;
            firstTick = tick;
            firstOriginal = lastOriginal;
            firstIndex = lastIndex;
            estimated = lastEstimate;
        }

        boolean settle(int tick, boolean includeCorrect) {
            boolean record = false;
            totals.samples++;
            if (shared) totals.overlapped++;
            else if (!evaluated) totals.unseen++;
            else {
                if (move == DefensePlan.Move.DASH) totals.dash++;
                if (move == DefensePlan.Move.GUARD) totals.blocked++;
                if (move == DefensePlan.Move.WALK) totals.walked++;
                boolean predicted = estimated >= 0 && (shot.shape.period == 0 || estimated <= tick);
                record = includeCorrect || shot.hit != predicted;
                if (shot.hit && predicted) {
                    totals.hit++;
                    int error = Math.abs(estimated - tick);
                    if (error > 0) totals.errors++;
                    totals.absolute += error;
                    totals.max = Math.max(totals.max, error);
                } else if (shot.hit) totals.missed++;
                else if (predicted) totals.extra++;
                else totals.miss++;
            }
            shared = evaluated = false;
            return record;
        }

        // Paths are reused. Keep the first and last pre-impact estimates as values.
        String prediction(int seed, int tick, Duel.Fighter actor, Duel.Fighter source, int lost) {
            return actor.kind.key + "," + source.kind.key + "," + seed + "," + actor.direction + ","
                + shot.shape + "," + shot.fired + "," + tick + "," + shot.hit + "," + move + ","
                + firstTick + "," + firstIndex + "," + firstOriginal + "," + estimated + ","
                + lastTick + "," + lastIndex + "," + lastOriginal + "," + lastEstimate + ","
                + actor.motion.x + "," + actor.motion.z + "," + source.motion.x + "," + source.motion.z + ","
                + shot.radius + "," + lost;
        }
    }

    // Record the first legal attack decision and its projectile, even if the
    // battle ends in the same tick. Track the next exchange beyond the predicted
    // window separately, so a late hit cannot turn into an on-time counter.
    private static final class Reply {
        static final String HEADER = "actor,source,seed,actorSide,shape,move,tick,windowStart,expectedHit,deadline,"
            + "ready,firstOrder,special,start,order,fired,cancelled,settled,hit,shotDamage,damageToHit,lossToHit,"
            + "firstLoss,newEnemyShot,newEnemyHit,end,hp,enemyHp,lost,dealt,result,defenseEnd";

        final Totals totals;
        final int begin, from, defenseEnd, expected, deadline, hp, enemyHp;
        final AttackShape shape;
        final DefensePlan.Move move;
        int ready = -1, special = -1, start = -1, fire = -1, cancelled = -1, impact = -1;
        int firstLoss = -1, response = -1, incoming = -1;
        int shotDamage = -1, toHit = -1, cost = -1;
        Pilot.Order first, order;
        Projectile basic;

        Reply(Totals totals, int tick, AttackShape shape, DefensePlan.Path p, int hp, int enemyHp) {
            this.totals = totals;
            this.hp = hp;
            this.enemyHp = enemyHp;
            this.shape = shape;
            move = p.move;
            begin = tick;
            // A guard can strike before it drops. Keep the physical end separately.
            defenseEnd = tick + p.duration;
            from = p.move == DefensePlan.Move.DASH ? defenseEnd : tick;
            expected = tick + p.strike;
            deadline = tick + p.reply;
            totals.opportunities++;
        }

        void read(int tick, Duel.Fighter actor, Duel.Fighter enemy, int before) {
            if (firstLoss < 0 && hp > actor.hp) firstLoss = tick;
            for (Projectile p : enemy.shots) {
                if (p.fired <= begin) continue;
                if (response < 0) response = p.fired;
                if (incoming < 0 && hitNow(p, tick)) incoming = tick;
            }
            if (tick < from) return;
            Pilot.Order decision = actor.motion.pilot.order;
            if (ready < 0 && decision != Pilot.Order.BUSY) {
                ready = tick;
                first = decision;
            }
            if (special < 0 && decision == Pilot.Order.SPECIAL) special = tick;
            if (start < 0 && (decision == Pilot.Order.BASIC || decision == Pilot.Order.FINISH)) {
                start = tick;
                order = decision;
            }
            if (start < 0 || cancelled >= 0 || impact >= 0) return;
            if (fire < 0) {
                if (actor.kit.lastFired == tick) {
                    fire = tick;
                    for (Projectile p : actor.shots) {
                        if (p.fired == tick && p.part == Projectile.BASIC) basic = p;
                    }
                } else if (actor.casting != Duel.NORMAL) {
                    cancelled = tick;
                }
            }
            if (basic == null || basic.finished != tick) return;
            impact = tick;
            if (!basic.hit) return;
            toHit = enemyHp - enemy.hp;
            cost = hp - actor.hp;
            shotDamage = before - enemy.hp;
            for (Projectile p : actor.shots) {
                if (p != basic && hitNow(p, tick)) shotDamage = -1;
            }
        }

        private static boolean hitNow(Projectile p, int tick) {
            if (!p.hit || p.fired >= tick) return false;
            if (p.finished == tick) return true;
            return p.finished < 0 && p.shape.period > 0 && (tick - p.fired - 1) % p.shape.period == 0;
        }

        private boolean timely(int tick) {
            return tick >= from && tick < deadline;
        }

        String finish(int seed, int tick, Duel.Fighter actor, Duel.Fighter enemy) {
            if (timely(ready)) totals.ready++;
            if (timely(start)) totals.started++;
            if (timely(fire)) totals.fired++;
            if (timely(impact) && toHit >= 0) {
                totals.landed++;
                if (cost == 0) totals.safe++;
                totals.dealt += toHit;
                totals.lost += cost;
            }
            return actor.kind.key + "," + enemy.kind.key + "," + seed + "," + actor.direction + ","
                + shape + "," + move + "," + begin + "," + from + "," + expected + "," + deadline + ","
                + ready + "," + first + "," + special + "," + start + "," + order + "," + fire + ","
                + cancelled + "," + impact + "," + (toHit >= 0) + "," + shotDamage + "," + toHit + ","
                + cost + "," + firstLoss + "," + response + "," + incoming + "," + tick + "," + actor.hp
                + "," + enemy.hp + "," + (hp - actor.hp) + "," + (enemyHp - enemy.hp) + "," + actor.result + "," + defenseEnd;
        }
    }

    private final List<String> exchanges = new ArrayList<>();
    private final EnumMap<AttackShape, Totals> results = new EnumMap<>(AttackShape.class);
    private final EnumMap<AttackShape, Totals> guards = new EnumMap<>(AttackShape.class);
    private final EnumMap<AttackShape, Totals> walks = new EnumMap<>(AttackShape.class);
    private final List<String> predictions = new ArrayList<>();
    private final List<Warning> warnings = new ArrayList<>();
    private final List<Reply> replies = new ArrayList<>();

    private Totals group(AttackShape shape) {
        return results.computeIfAbsent(shape, key -> new Totals());
    }

    private void run(Machine kind, Machine source, int seed, boolean left, boolean trace, boolean includeCorrect) {
        Duel d = DecisionAudit.prefix(left ? kind : source, left ? source : kind, seed, -1);
        Duel.Fighter actor = left ? d.left : d.right, other = left ? d.right : d.left;
        while (d.endedAt < 0) {
            int hp = actor.hp, enemyHp = other.hp;
            DecisionAudit.next(d);
            DefensePlan plan = actor.motion.pilot.defense;
            int active = warnings.size();
            for (int i = active - 1; i >= 0; i--) {
                Warning w = warnings.get(i);
                w.shared |= active > 1;
                w.read(d.tick, plan);
                Projectile p = w.shot;
                if (p.finished == d.tick || p.shape.period > 0 && (d.tick - p.fired - 1) % p.shape.period == 0) {
                    if (w.settle(d.tick, includeCorrect) && trace) {
                        predictions.add(w.prediction(seed, d.tick, actor, other, hp - actor.hp));
                    }
                }
                if (p.finished >= 0 || !other.shots.contains(p)) warnings.remove(i);
            }
            for (Projectile p : other.shots) {
                if (p.fired == d.tick && p.finished < 0) warnings.add(new Warning(p, group(p.shape)));
            }
            if (plan != null && plan.evaluated == d.tick) {
                DefensePlan.Path selected = plan.paths[plan.selected];
                if (selected.counter > 0) {
                    AttackShape shape = plan.paths[0].first.shape;
                    EnumMap<AttackShape, Totals> byShape = results;
                    if (selected.move == DefensePlan.Move.GUARD) byShape = guards;
                    if (selected.move == DefensePlan.Move.WALK) byShape = walks;
                    Totals counters = byShape.computeIfAbsent(shape, key -> new Totals());
                    replies.add(new Reply(counters, d.tick, shape, selected, hp, enemyHp));
                }
            }
            for (int i = replies.size() - 1; i >= 0; i--) {
                Reply reply = replies.get(i);
                reply.read(d.tick, actor, other, enemyHp);
                if (d.endedAt >= 0 || d.tick >= Math.max(reply.deadline, reply.begin + 90)) {
                    exchanges.add(reply.finish(seed, d.tick, actor, other));
                    replies.remove(i);
                }
            }
        }
    }

    private void merge(ThreatAudit other) {
        exchanges.addAll(other.exchanges);
        predictions.addAll(other.predictions);
        other.results.forEach((shape, counts) -> group(shape).add(counts));
        other.walks.forEach((shape, counts) -> walks.computeIfAbsent(shape, key -> new Totals()).add(counts));
        other.guards.forEach((shape, counts) -> guards.computeIfAbsent(shape, key -> new Totals()).add(counts));
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args.length > 4 || (args.length == 4 && !args[3].equals("all"))) {
            throw new IllegalArgumentException("count [counters.csv [predictions.csv [all]]]");
        }
        boolean includeCorrect = args.length == 4;
        List<String> log = new ArrayList<>();
        log.add(Reply.HEADER);
        List<String> predictions = new ArrayList<>();
        predictions.add("actor,source,seed,actorSide,shape,fired,settled,hit,firstMove,firstTick,firstIndex,"
            + "firstOriginal,firstSelected,lastTick,lastIndex,lastOriginal,lastSelected,"
            + "x,z,sourceX,sourceZ,radius,tickLoss");
        System.out.println("actor,source,shape,counterMove,samples,overlap,unassessed,TP,TN,FP,FN,timeErrors,absTicks,maxTicks,"
            + "dash,guard,walk,counterCredit,eligible,started,fired,landed,unhurt,dealtToHit,lostToHit");
        int count = Integer.parseInt(args[0]);
        for (Machine source : new Machine[] { HAMMER, CUTTER, MIXER, LASER }) {
            Machine actor = source == LASER ? HAMMER : LASER;
            ThreatAudit total = IntStream.range(0, count * 2).parallel().mapToObj(i -> {
                ThreatAudit one = new ThreatAudit();
                one.run(actor, source, i / 2, (i & 1) == 0, args.length > 2, includeCorrect);
                return one;
            }).collect(ThreatAudit::new, ThreatAudit::merge, ThreatAudit::merge);
            total.results.forEach((shape, counts) -> counts.print(actor, source, shape, "DASH"));
            total.guards.forEach((shape, counts) -> counts.print(actor, source, shape, "GUARD"));
            total.walks.forEach((shape, counts) -> counts.print(actor, source, shape, "WALK"));
            log.addAll(total.exchanges);
            predictions.addAll(total.predictions);
        }
        if (args.length > 1) Files.write(Paths.get(args[1]), log, StandardOpenOption.CREATE_NEW);
        if (args.length > 2) Files.write(Paths.get(args[2]), predictions, StandardOpenOption.CREATE_NEW);
    }
}
