package cn.aivideo.machinearena;

import java.util.Locale;

import static cn.aivideo.machinearena.Machine.*;

/** Compare the same shot after damage has been committed. Only the pilot's
 * memory of the launch is removed, never the projectile or the recovery. */
public final class ShiftAudit {
    private static Projectile launched(Duel.Fighter laser, int fire) {
        for (Projectile shot : laser.shots) {
            if (shot.shape == AttackShape.BEAM && shot.fired == fire) return shot;
            if (shot.shape == AttackShape.ETCH && shot.finished == fire) return shot;
        }
        throw new IllegalArgumentException("Missing laser attack at " + fire);
    }

    private static void trace(int seed, int side, int fire, boolean remember) {
        Duel d = DecisionAudit.prefix(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, fire);
        Duel.Fighter h = side > 0 ? d.left : d.right;
        Duel.Fighter l = side > 0 ? d.right : d.left;
        LaserPlan laser = l.motion.pilot.laser;
        Movement m = l.motion;
        double x = m.x, z = m.z, dx = h.motion.x - x, dz = h.motion.z - z;
        double length = Math.hypot(dx, dz);
        if (l.kit.lastFired != fire) throw new AssertionError("Not the release tick " + fire);
        Projectile shot = launched(l, fire);
        if (!remember) l.kit.lastFired = -1000;
        int reroute = -1;
        do {
            if (laser.changed > fire && reroute < 0) reroute = laser.changed;
            double sx = m.x - x, sz = m.z - z;
            System.out.printf(Locale.ROOT, "%d,%d,%d,%b,%d,%b,%d,%.6f,%.6f,%.6f,%.6f,%.6f,%d,%d,%d,%d,%s,%d,%d,%b%n",
                seed, side, fire, remember, d.tick, laser.shifting, reroute, m.x, m.z,
                Math.hypot(sx, sz), (dx * sz - dz * sx) / length, DecisionAudit.gap(d),
                m.dodge, l.stun, l.hp, h.hp, shot.shape, shot.fired, shot.finished, shot.hit);
            if (d.tick == fire + 17 || d.endedAt >= 0) break;
            DecisionAudit.next(d);
        } while (true);
    }

    public static void main(String[] args) {
        System.out.println("seed,side,fire,remember,tick,shift,change,x,z,distance,lateral,gap,dodge,stun,hp,other,shape,marker,settled,hit");
        for (String arg : args) {
            String[] parts = arg.split("/");
            int seed = Integer.parseInt(parts[0]), side = Integer.parseInt(parts[1]), fire = Integer.parseInt(parts[2]);
            trace(seed, side, fire, true);
            trace(seed, side, fire, false);
        }
    }
}
