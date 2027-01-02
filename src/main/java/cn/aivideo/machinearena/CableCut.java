package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;

/** An ordinary outbound disc spends one cutting pass at its first live cable. */
final class CableCut {
    private CableCut() {}

    static void resolve(Duel.Fighter shooter, Duel.Fighter owner, int tick) {
        if (shooter.kind != Machine.CENTRIFUGE || owner.kind != Machine.WIRE) return;
        for (Projectile disc : shooter.shots) {
            int age = tick - disc.fired;
            if (disc.shape != DISC_OUT || disc.part != Projectile.BASIC || disc.spentCut
                    || disc.finished >= 0 || disc.intercepted || age <= 0 || age > disc.duration) continue;
            double x = disc.atX(age - 1), z = disc.atZ(age - 1);
            double dx = disc.atX(age) - x, dz = disc.atZ(age) - z;
            double casing = sweep(owner.motion, x, z, x + dx, z + dz, disc.radius);
            double first = casing < 0 ? Double.POSITIVE_INFINITY : casing;
            Projectile target = null;
            int edge = -1;
            double location = 0;
            for (Projectile grid : owner.shots) {
                if (grid.shape != GRID || grid.holding() || grid.cutEdge >= 0 || grid.finished >= 0
                        || grid.fired >= tick || tick > grid.fired + grid.duration) continue;
                for (int i = 0; i < 3; i++) {
                    double ax = postX(grid, i), az = postZ(grid, i);
                    double ux = postX(grid, i + 1) - ax, uz = postZ(grid, i + 1) - az;
                    double det = dx * uz - dz * ux;
                    if (Math.abs(det) < 1e-9) continue;
                    double t = ((ax - x) * uz - (az - z) * ux) / det;
                    double along = ((ax - x) * dz - (az - z) * dx) / det;
                    // Half-open edges assign a shared post to just one segment.
                    if (t >= 0 && t <= 1 && t < first && along >= 0 && along < 1) {
                        first = t;
                        target = grid;
                        edge = i;
                        location = along;
                    }
                }
            }
            if (target == null) continue;
            disc.spentCut = true;
            boolean sever = target.frayed(edge);
            if (sever) {
                target.cutEdge = edge;
                target.cutAt = tick;
            }
            target.markCable(edge, location);
            owner.shotRevision++;
            shooter.signal(sever ? CombatEvent.Type.SEVER : CombatEvent.Type.FRAY, tick, 0,
                x + first * dx, z + first * dz);
        }
    }
}
