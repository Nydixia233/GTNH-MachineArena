package cn.aivideo.machinearena;

import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** Natural small attack followed by a possible etch. Replay a single live
 * warning with a saved response, the lowest predicted dash, or a guard. */
public final class ReserveAudit {
    private enum Branch { LIVE, KEEP, DASH, GUARD, KEEP_BOTH }

    private static void replay(int seed, int side, int start, int beam, int route, Branch branch, StringBuilder out) {
        Duel d = DecisionAudit.prefix(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, start - 1);
        Duel.Fighter h = side > 0 ? d.left : d.right;
        Duel.Fighter l = side > 0 ? d.right : d.left;
        Pilot pilot = h.motion.pilot;
        DefensePlan plan = pilot.defense;
        if (plan == null) pilot.defense = plan = new DefensePlan(h, l);
        int hp = h.hp, other = l.hp, eu = l.energy();
        if (branch == Branch.KEEP || branch == Branch.KEEP_BOTH) plan.holdThrough = beam + 5;
        if (branch == Branch.DASH) DefenseChecks.control(h, l, start, route);
        if (branch == Branch.GUARD) DefenseChecks.control(h, l, start, 33);
        int index = -1, pulse = -1, after = -1, marks = -1, nextReady = -1;
        int charge = -1, lock = -1, cooldown = -1, paid = -1, impact = -1, damage = -1;
        int preLockHP = -1, preLockOther = -1;
        String move = "-", later = "-";
        while (d.endedAt < 0 && d.tick < start + 120) {
            if (branch == Branch.KEEP_BOTH && lock == d.tick) plan.holdThrough = lock + 8;
            int before = h.hp;
            DecisionAudit.next(d);
            if (d.tick == start) {
                if (plan.evaluated != start || plan.paths[0].first.fired != beam
                        || pilot.rival.energy != eu) throw new AssertionError("Different pulse prefix");
                index = plan.selected;
                DefensePlan.Path path = plan.paths[index];
                move = path.move.name();
                if (path.active()) nextReady = start + h.motion.evadeIn;
                if (branch == Branch.DASH && index != route || branch == Branch.GUARD && index != 33) {
                    throw new AssertionError("Missing defensive branch");
                }
            }
            if (d.tick == beam + 5) {
                pulse = before - h.hp;
                after = l.energy();
                marks = l.kit.stacks;
            }
            if (l.castStart == d.tick) charge = d.tick;
            if (charge > 0 && l.casting == Duel.SPECIAL && l.windup == 8) {
                lock = d.tick;
                cooldown = h.motion.evadeIn;
                preLockHP = h.hp;
                preLockOther = l.hp;
            }
            if (lock >= 0 && d.tick > lock && plan.evaluated == d.tick && plan.paths[plan.selected].active()) {
                paid = d.tick;
                later = plan.paths[plan.selected].move.name();
            }
            if (charge > 0 && l.casting != Duel.SPECIAL) {
                if (l.kit.lastFired == d.tick) {
                    impact = d.tick;
                    damage = before - h.hp;
                }
                break;
            }
        }
        out.append(seed).append(',').append(side).append(',').append(start).append(',').append(beam)
            .append(',').append(eu).append(',').append(hp).append(',').append(other).append(',').append(branch)
            .append(',').append(index).append(',').append(move).append(',').append(pulse).append(',').append(after)
            .append(',').append(marks).append(',').append(nextReady).append(',').append(charge).append(',').append(lock)
            .append(',').append(preLockHP).append(',').append(preLockOther).append(',').append(cooldown)
            .append(',').append(paid).append(',').append(later).append(',').append(impact).append(',').append(damage)
            .append(',').append(d.tick).append(',').append(h.hp).append(',').append(l.hp).append('\n');
    }

    private static String play(int seed, int side) {
        Duel d = DecisionAudit.prefix(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, -1);
        Duel.Fighter h = side > 0 ? d.left : d.right;
        StringBuilder result = new StringBuilder();
        int previous = -1;
        while (d.endedAt < 0) {
            DecisionAudit.next(d);
            DefensePlan plan = h.motion.pilot.defense;
            if (plan == null || plan.evaluated != d.tick || plan.count <= 17
                    || h.motion.pilot.rival.energy < 91) continue;
            Projectile shot = plan.paths[0].first;
            if (shot == null || shot.shape != AttackShape.BEAM || shot.fired == previous) continue;
            int free = Integer.MAX_VALUE, paid = Integer.MAX_VALUE, route = -1;
            for (int i = 0; i < plan.count; i++) {
                DefensePlan.Path path = plan.paths[i];
                int cost = path.direct + path.follow;
                if (!path.active()) free = Math.min(free, cost);
                if (path.move == DefensePlan.Move.DASH && cost < paid) {
                    paid = cost;
                    route = i;
                }
            }
            if (paid >= free) continue;
            previous = shot.fired;
            for (Branch branch : Branch.values()) replay(seed, side, d.tick, shot.fired, route, branch, result);
        }
        return result.toString();
    }

    public static void main(String[] args) {
        System.out.println("seed,side,start,beam,eu,hp,enemy,branch,index,move,pulse,after,marks,ready,"
            + "cast,lock,lockHp,lockEnemy,cooldown,paid,later,impact,damage,end,lastHp,lastEnemy");
        IntStream.range(0, 2 * Integer.parseInt(args[0])).parallel()
            .mapToObj(i -> play(i / 2, (i & 1) == 0 ? 1 : -1)).forEachOrdered(System.out::print);
    }
}
