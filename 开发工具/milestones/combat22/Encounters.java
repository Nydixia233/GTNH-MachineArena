package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

import java.util.Locale;
import java.util.stream.IntStream;

/** Find candidate exchanges without modifying the sampled fights. For each
 * later interrupt replay the most recent diversion and the focus response
 * separately. -1 indicates the event was absent in the specified interval. */
public final class Encounters {
    private final int seed, side;
    private final Duel duel;
    private final Duel.Fighter h, l;
    private final HammerPlan hammer;
    private final LaserPlan laser;
    private int withdrawal = -1, cut = -1, change = -1, lastEarly = -1, priorEarly = -1;
    private int attention, rush, approach, slack, reserve;
    private double angle, room, margin, gap, nextX, nextZ;

    private Encounters(int seed, int side, int tick) {
        this.seed = seed;
        this.side = side;
        duel = DecisionAudit.prefix(side == 1 ? HAMMER : LASER, side == 1 ? LASER : HAMMER, seed, tick);
        h = side == 1 ? duel.left : duel.right;
        l = side == 1 ? duel.right : duel.left;
        hammer = h.motion.pilot.hammer;
        laser = l.motion.pilot.laser;
    }

    private static double angle(double ax, double az, double bx, double bz) {
        return Math.toDegrees(Math.abs(Math.atan2(ax * bz - az * bx, ax * bx + az * bz)));
    }

    private void record(int tick, double before, double oldX, double oldZ) {
        Movement m = l.motion;
        double forward = laser.dx * m.prevFaceX + laser.dz * m.prevFaceZ;
        double across = laser.dz * m.prevFaceX - laser.dx * m.prevFaceZ;
        double reach = HAMMER.kit.reach + (m.pilot.rival.stacks > 0 ? 2 : 0);
        if (hammer.cutAt == tick) priorEarly = lastEarly;
        if (before > reach && laser.contact <= 19 && forward < -0.05 && Math.abs(across) > 0.08
                && l.casting != Duel.SPECIAL && m.dodge == 0 && l.stun == 0) lastEarly = tick;
        if (laser.diverted == tick && tick - hammer.cutAt >= 2 && tick - hammer.cutAt <= 20
                && hammer.cutAt >= 0 && l.casting != Duel.SPECIAL) {
            change = tick;
            cut = hammer.cutAt;
            withdrawal = priorEarly;
            room = m.limit - Math.sqrt(Movement.square(m.x, m.z));
            nextX = laser.dx;
            nextZ = laser.dz;
            angle = angle(oldX, oldZ, laser.dx, laser.dz);
        }
        if (l.castStart == tick) {
            gap = before;
            margin = laser.margin;
            attention = rush = -1;
            reserve = 0;
        }
        if (hammer.noticed == tick) {
            attention = tick;
            approach = hammer.eta;
            slack = hammer.advantage;
        }
        if (hammer.rest == 54 && hammer.mode == HammerPlan.Mode.PUNISH) rush = tick;
        if (h.motion.pilot.order == Pilot.Order.SAVE_SWING) reserve++;
    }

    private String examine() {
        double direct = -1, difference = -1;
        int directChange = -1, silentInterrupt = -1, silentHit = -1;
        if (change >= 0) {
            Encounters branch = new Encounters(seed, side, cut - 1);
            branch.hammer.intercept = false;
            while (branch.duel.tick < change - 1 && branch.duel.endedAt < 0) DecisionAudit.next(branch.duel);
            double oldX = branch.laser.dx, oldZ = branch.laser.dz;
            if (branch.duel.endedAt < 0) DecisionAudit.next(branch.duel);
            direct = angle(oldX, oldZ, branch.laser.dx, branch.laser.dz);
            difference = angle(nextX, nextZ, branch.laser.dx, branch.laser.dz);
            directChange = Math.max(-1, branch.laser.diverted);
        }
        if (attention >= l.castStart) {
            Encounters branch = new Encounters(seed, side, attention - 1);
            branch.hammer.readFocus = false;
            int end = l.castStart + LASER.kit.windup;
            while (branch.duel.tick < end && branch.duel.endedAt < 0) DecisionAudit.next(branch.duel);
            if (branch.l.interrupted >= l.castStart) silentInterrupt = branch.l.interrupted;
            if (branch.l.lastSpecial >= l.castStart) silentHit = branch.l.lastSpecial;
        }
        return String.format(Locale.ROOT,
            "%d,%d,%d,%d,%d,%.2f,%.1f,%.1f,%.1f,%d,%d,%.2f,%.0f,%d,%d,%d,%d,%d,%d,%d,%d,%d",
            seed, side, withdrawal, cut, change, room, angle, direct, difference, directChange, l.castStart,
            gap, margin, attention, rush, approach, slack, reserve, h.castStart, l.interrupted,
            silentInterrupt, silentHit);
    }

    private String sample() {
        StringBuilder rows = new StringBuilder();
        while (duel.endedAt < 0) {
            double before = DecisionAudit.gap(duel);
            double x = laser.dx, z = laser.dz;
            DecisionAudit.next(duel);
            record(duel.tick, before, x, z);
            if (l.interrupted == duel.tick && h.castStart > l.castStart) {
                rows.append(examine()).append('\n');
            }
        }
        return rows.toString();
    }

    public static void main(String[] args) {
        System.out.println("seed,side,withdraw,cut,change,room,turn,directTurn,directionDifference,directChange,"
            + "laserStart,gap,margin,noticed,rush,earliest,slack,saved,hammerStart,impact,ignoreInterrupt,ignoreHit");
        int first = args.length < 2 ? 0 : Integer.parseInt(args[1]);
        IntStream.range(0, Integer.parseInt(args[0]) * 2).parallel()
            .mapToObj(i -> new Encounters(first + i / 2, (i & 1) == 0 ? 1 : -1, -1).sample())
            .forEachOrdered(System.out::print);
    }
}
