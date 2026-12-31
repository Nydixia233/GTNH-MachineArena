package cn.aivideo.machinearena;

import java.util.Locale;
import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.HAMMER;
import static cn.aivideo.machinearena.Machine.LASER;

/** Each natural long charge has a row, including interrupted and unfinished
 * casts. The exact natural charge clock is an offline check, not pilot input. */
public final class OpeningAudit {
    private static String play(int seed, int side) {
        Duel d = DecisionAudit.prefix(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, -1);
        Duel.Fighter h = side > 0 ? d.left : d.right;
        Duel.Fighter l = side > 0 ? d.right : d.left;
        Pilot pilot = l.motion.pilot;
        StringBuilder rows = new StringBuilder();
        String charge = null;
        int firstFull = -1, waiting = 0, prior = -1, seenAt = -1;
        int noticed = -1, rush = -1, reserve = 0;
        int fullTicks = 0, fullWait = 0;
        String window = null;
        while (d.endedAt < 0) {
            int natural = Math.max(0, h.kit.naturalDelay() - 1);
            int previous = h.energy();
            int hp = l.hp;
            // Count the decision instant after natural gain but before this
            // tick's damage. The original waiting column only covers three orders.
            boolean charged = l.casting != Duel.SPECIAL && l.kit.naturalDelay() <= 1;
            double gap = DecisionAudit.gap(d);
            DecisionAudit.next(d);
            int tick = d.tick;
            if (previous != prior) seenAt = tick;
            prior = previous;
            if (charged) {
                fullTicks++;
                if ((l.attackState() & (1 << 26)) != 0) fullWait++;
            }
            if (l.energy() == Duel.MAX_EU && firstFull < 0) firstFull = tick;
            if (pilot.order == Pilot.Order.INTERRUPT_RISK || pilot.order == Pilot.Order.REPOSITION
                    || pilot.order == Pilot.Order.LOCKED_ATTACK) waiting++;
            if (l.castStart == tick) {
                Observation rival = pilot.rival;
                charge = String.format(Locale.ROOT, "%d,%d,%d,%.5f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d",
                    seed, side, tick, gap, hp, firstFull < 0 ? 0 : tick - firstFull, waiting, previous, tick - seenAt,
                    natural, rival.casting, rival.recovery, rival.guard, pilot.laser.margin);
                window = "," + fullTicks + "," + fullWait;
                fullTicks = fullWait = 0;
                firstFull = -1;
                waiting = reserve = 0;
                noticed = rush = -1;
            }
            if (charge == null) continue;
            HammerPlan hammer = h.motion.pilot.hammer;
            if (hammer.noticed == tick) noticed = tick;
            if (hammer.rest == 54 && hammer.mode == HammerPlan.Mode.PUNISH) rush = tick;
            if (h.motion.pilot.order == Pilot.Order.SAVE_SWING) reserve++;
            if (l.casting == Duel.SPECIAL && d.endedAt < 0) continue;
            String result;
            if (l.interrupted == tick) result = "INTERRUPTED";
            else if (l.kit.lastFired != tick) result = "UNFINISHED";
            else if (l.lastSpecial == tick) result = "HIT";
            else result = "MISS";
            int swing = h.castStart >= l.castStart ? h.castStart : -1;
            rows.append(charge).append(',').append(noticed).append(',').append(rush).append(',')
                .append(reserve).append(',').append(swing).append(',').append(tick).append(',')
                .append(result).append(',').append(l.hp).append(',').append(h.hp).append(window).append('\n');
            charge = null;
        }
        return rows.toString();
    }

    public static void main(String[] args) {
        int first = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        System.out.println("seed,side,tick,gap,hp,held,waiting,seenEU,age,natural,casting,recovery,"
            + "guard,margin,noticed,rush,reserve,swing,end,result,laserHP,hammerHP,fullTicks,decisionFullWait");
        IntStream.range(0, Integer.parseInt(args[0]) * 2).parallel()
            .mapToObj(i -> play(first + i / 2, (i & 1) == 0 ? 1 : -1)).forEachOrdered(System.out::print);
    }
}
