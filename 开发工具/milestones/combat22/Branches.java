package cn.aivideo.machinearena;

import java.util.Locale;

import static cn.aivideo.machinearena.Machine.*;

/** Rebuild the full prefix. Disable exactly one decision in the indicated
 * interval, leaving positions, aim, cooldowns and random streams intact. */
public final class Branches {
    private static void replay(int seed, int side, int start, int end, String change) {
        Duel d = DecisionAudit.prefix(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, start - 1);
        Duel.Fighter h = side > 0 ? d.left : d.right;
        Duel.Fighter l = side > 0 ? d.right : d.left;
        HammerPlan hammer = h.motion.pilot.hammer;
        LaserPlan laser = l.motion.pilot.laser;
        switch (change) {
            case "pursue": hammer.intercept = false; break;
            case "straight":
                hammer.intercept = false;
                hammer.direct = true;
                break;
            case "ignore": hammer.readFocus = false; break;
            case "live": break;
            default: throw new IllegalArgumentException(change);
        }
        while (d.endedAt < 0 && d.tick < end) {
            double gap = DecisionAudit.gap(d);
            int hp = l.hp;
            DecisionAudit.next(d);
            double room = l.motion.limit - Math.sqrt(Movement.square(l.motion.x, l.motion.z));
            System.out.printf(Locale.ROOT, "%d,%d,%d,%s,%d,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%s,%d,%d,%.5f,%.5f,"
                    + "%s,%d,%.5f,%.5f,%d,%d,%d,%d,%d,%d,%d,%d,%s,%d,%d,%d,%d%n",
                seed, side, start, change, d.tick, gap, l.motion.x, l.motion.z, h.motion.x, h.motion.z, room,
                hammer.mode, hammer.cutAt, hammer.lead, hammer.targetX, hammer.targetZ, laser.mode, laser.changed,
                laser.dx, laser.dz, l.castStart, h.castStart, hammer.noticed, hammer.rest, h.energy(), h.recoveryLeft(),
                hammer.eta, hammer.advantage, h.motion.pilot.order, l.interrupted, hp - l.hp, l.stun, l.lastSpecial);
        }
    }

    public static void main(String[] args) {
        System.out.println("seed,side,start,branch,tick,gap,lx,lz,hx,hz,room,hammer,cutAt,lead,targetX,targetZ,"
            + "mode,rerouted,dx,dz,laserStart,hammerStart,noticed,rest,energy,recovery,eta,advantage,order,"
            + "interrupted,loss,stun,laserHit");
        for (String group : args) {
            String[] p = group.split("/");
            if (p.length != 5) throw new IllegalArgumentException("seed/hammerSide/from/to/pursue|straight|ignore");
            int seed = Integer.parseInt(p[0]), side = Integer.parseInt(p[1]);
            int start = Integer.parseInt(p[2]), end = Integer.parseInt(p[3]);
            if (Math.abs(side) != 1 || start < 0 || end < start) throw new IllegalArgumentException(group);
            replay(seed, side, start, end, "live");
            replay(seed, side, start, end, p[4]);
        }
    }
}
