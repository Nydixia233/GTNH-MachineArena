package cn.aivideo.machinearena;

import java.util.Locale;
import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** Count all hammer impacts, including KO. In full mode re-run the unmodified
 * prefix for every legal first direction, then let the policies run normally.
 * Walking controls withhold active defense only until the tested impact. */
public final class SlamAudit {
    private final int seed, side;
    private final Machine gold, blue;
    private final boolean all;
    private int lock, impact, decision, selected, firstDash, hp, until;
    private int original, predicted, alternatives, free, paid, noDash, controlLoss;
    private int predictedFree, predictedPaid, bestIndex, controlThrough, unassisted;
    private double distance, casing, edgeRisk, counter;
    private int expectedImpact, riskierCounter;
    private int endedFirst;
    private int controlHp, controlRival;
    private final StringBuilder outcomes = new StringBuilder();
    private boolean hit, fatal;
    private int loss, continuingLoss;
    private String move;

    private SlamAudit(int seed, int side, boolean all) {
        this.seed = seed;
        this.side = side;
        this.all = all;
        gold = side == 1 ? HAMMER : LASER;
        blue = side == 1 ? LASER : HAMMER;
    }

    private Duel.Fighter victim(Duel d) { return side == 1 ? d.right : d.left; }

    private void reset(Projectile site, int initialHp) {
        lock = site.fired;
        impact = lock + (int) site.duration;
        decision = firstDash = selected = bestIndex = -1;
        original = predicted = noDash = controlLoss = controlThrough = unassisted = -1;
        free = paid = predictedFree = predictedPaid = Integer.MAX_VALUE;
        alternatives = endedFirst = riskierCounter = 0;
        expectedImpact = -1;
        edgeRisk = counter = 0;
        controlHp = controlRival = -1;
        outcomes.setLength(0);
        hp = initialHp;
        until = impact;
        move = "BUSY";
        fatal = hit = false;
        loss = continuingLoss = 0;
    }

    private Duel branch(int index, boolean hold) {
        Duel d = DecisionAudit.prefix(gold, blue, seed, decision - 1);
        Duel.Fighter l = victim(d);
        if (l.hp != hp) throw new AssertionError("Prefix health mismatch");
        Pilot pilot = l.motion.pilot;
        if (pilot.defense == null) pilot.defense = new DefensePlan(l, side == 1 ? d.left : d.right);
        if (hold) pilot.defense.holdThrough = impact;
        pilot.defense.forced = index;
        while (d.tick < impact && d.endedAt < 0) {
            // Zero means follow normal navigation without any defensive steering.
            if (index == 0 || index > 0 && d.tick < decision) l.motion.pilot.defense.forceAt = d.tick + 1;
            DecisionAudit.next(d);
            if (index >= 0 && d.tick == decision && l.motion.pilot.defense.selected != index) {
                throw new AssertionError("Control failed to take the requested route");
            }
        }
        return d;
    }

    private void compare(DefensePlan plan) {
        decision = plan.evaluated;
        selected = plan.selected;
        DefensePlan.Path chosen = plan.paths[selected];
        move = chosen.move.name();
        original = plan.paths[0].direct;
        predicted = chosen.direct;
        edgeRisk = chosen.edgeRisk;
        counter = chosen.counter;
        expectedImpact = predictedTick(chosen);
        alternatives = plan.count;
        for (int i = 0; i < plan.count; i++) {
            DefensePlan.Path option = plan.paths[i];
            if (option.direct == 0 && option.counter > 0 && option.edgeRisk > chosen.edgeRisk) riskierCounter++;
            if (option.active()) predictedPaid = Math.min(predictedPaid, option.direct);
            else predictedFree = Math.min(predictedFree, option.direct);
            if (!all) continue;
            Duel d = branch(i, !option.active());
            Duel.Fighter laser = victim(d), hammer = side == 1 ? d.left : d.right;
            if (i > 0) outcomes.append('|');
            outcomes.append(i).append(':').append(d.tick).append(':').append(laser.hp).append(':')
                .append(hammer.hp).append(':').append(laser.stun).append(':').append(hammer.lastSpecial == impact ? 1 : 0)
                .append(':').append(option.direct).append(':').append(predictedTick(option));
            if (d.tick < impact) {
                endedFirst++;
                continue;
            }
            int actual = hp - victim(d).hp;
            if (option.active()) {
                if (actual < paid) {
                    paid = actual;
                    bestIndex = i;
                }
            } else {
                if (i == 0) unassisted = actual;
                free = Math.min(free, actual);
            }
        }
    }

    private void finish(StringBuilder rows, Duel d) {
        if (decision >= 0) {
            Duel control = branch(-1, true);
            if (control.tick == impact) {
                noDash = hp - victim(control).hp;
                if (all) free = Math.min(free, noDash);
            }
            while (control.tick < until && control.endedAt < 0) DecisionAudit.next(control);
            controlThrough = control.tick;
            controlHp = victim(control).hp;
            controlRival = (side == 1 ? control.left : control.right).hp;
            controlLoss = hp - controlHp;
        }
        int walk = all ? free : predictedFree;
        int dash = all ? paid : predictedPaid;
        String group;
        if (decision < 0) group = "BUSY";
        else if (all && (free == Integer.MAX_VALUE || noDash < 0)) group = "EARLY_END";
        else if (all ? unassisted == 0 : original == 0) group = "CLEAR";
        else if (walk == 0) group = "WALK";
        else if (dash == 0) group = "ESCAPE";
        else if (dash == Integer.MAX_VALUE) group = alternatives == 1 ? "UNCHECKED" : "COOLDOWN";
        else if (dash < walk) group = "REDUCE";
        else if (all && walk == hp && dash == hp) group = "ALL_KO";
        else group = "NO_GAIN";
        rows.append(String.format(Locale.ROOT,
            "%d,%d,%d,%d,%d,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%s,%b,%b,%b,"
                + "%d,%d,%.5f,%.5f,%d,%d,%d,%d,%d,%s,%d,%.5f,%.5f,%d%n",
            seed, side, lock, impact, decision, move, selected, firstDash, alternatives, hp, original, predicted,
            missing(predictedFree), missing(predictedPaid), missing(free), missing(paid), bestIndex, noDash, loss,
            until, Math.min(d.tick, until), controlLoss, continuingLoss, d.tick < until ? 1 : 0, group, hit, fatal, all,
            controlThrough, unassisted, distance, casing, endedFirst, victim(d).hp,
            (side == 1 ? d.left : d.right).hp, controlHp, controlRival, outcomes, expectedImpact, edgeRisk, counter, riskierCounter));
    }

    private int predictedTick(DefensePlan.Path option) {
        return option.first == null ? -1 : decision + option.delay - 1;
    }

    private static int missing(int value) { return value == Integer.MAX_VALUE ? -1 : value; }

    private String run() {
        Duel d = DecisionAudit.prefix(gold, blue, seed, -1);
        Duel.Fighter l = victim(d), h = side == 1 ? d.left : d.right;
        StringBuilder rows = new StringBuilder();
        Projectile active = null;
        while (d.endedAt < 0) {
            int before = l.hp;
            int cooldown = l.motion.evadeIn;
            DecisionAudit.next(d);
            if (h.casting == Duel.SPECIAL && h.windup == 8) {
                for (Projectile p : h.shots) {
                    if (p.shape != AttackShape.SLAM || p.fired != d.tick) continue;
                    if (active != null) throw new AssertionError("Overlapping measurements");
                    active = p;
                    reset(p, l.hp);
                }
            }
            if (active == null || d.tick <= lock) continue;
            if (d.tick <= impact) {
                DefensePlan plan = l.motion.pilot.defense;
                if (decision < 0 && plan != null && plan.evaluated == d.tick) {
                    if (plan.paths[0].first != null && plan.paths[0].first != active) {
                        throw new AssertionError("Unrelated attack in measurement");
                    }
                    hp = before;
                    compare(plan);
                }
                // Finishing a match clears pose flags on the fatal tick.
                if (l.motion.evadeIn > cooldown) {
                    firstDash = d.tick;
                    until = d.tick + l.motion.evadeIn;
                }
                if (d.tick == impact) {
                    double x = active.atX(active.duration), z = active.atZ(active.duration);
                    distance = Math.hypot(l.motion.x - x, l.motion.z - z);
                    casing = AttackShape.distance(l.motion, x, z);
                    hit = active.hit;
                    fatal = l.hp == 0;
                    loss = before - l.hp;
                }
            }
            if (d.tick < until && d.endedAt < 0) continue;
            if (active.finished == impact) {
                continuingLoss = hp - l.hp;
                finish(rows, d);
            }
            active = null;
        }
        return rows.toString();
    }

    public static void main(String[] args) {
        boolean all = args.length > 1 && args[1].equals("all");
        int first = args.length > 2 ? Integer.parseInt(args[2]) : 0;
        System.out.println("seed,side,lock,impact,decision,move,index,dash,count,hp,original,predicted,predictedFree,"
            + "predictedPaid,bestFree,bestPaid,bestIndex,noDash,loss,until,observedThrough,controlLoss,liveLoss,"
            + "shortened,group,hit,fatal,all,controlThrough,unassisted,centerDistance,rectDistance,endedFirst,"
            + "liveHp,liveRival,controlHp,controlRival,outcomes,expectedImpact,edgeRisk,counter,riskierCounter");
        IntStream.range(0, Integer.parseInt(args[0]) * 2).parallel()
            .mapToObj(i -> new SlamAudit(first + i / 2, (i & 1) == 0 ? 1 : -1, all).run())
            .forEachOrdered(System.out::print);
    }
}
