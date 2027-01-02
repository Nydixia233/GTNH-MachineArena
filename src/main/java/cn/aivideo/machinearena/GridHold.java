package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;

/** A grid latches once. Firing remains possible, including a multi-part special. */
final class GridHold {
    private GridHold() {}

    static void catchTarget(Projectile grid, Duel.Fighter victim, int tick) {
        if (grid.finished >= 0 || grid.caughtAt >= 0 || tick <= grid.fired
                || tick > grid.fired + grid.duration || victim.net != null) return;
        if (!catches(grid, victim.motion)) return;
        grid.caughtAt = tick;
        victim.net = grid;
        victim.motion.anchored = true;
        victim.bound = 6;
        victim.motion.dodge = 0;
        victim.motion.kickX = victim.motion.kickZ = 0;
        victim.kit.maneuver.stopIfDue(victim.motion, tick, true);
        victim.signal(CombatEvent.Type.SNARE, tick, 0);
    }

    static boolean catches(Projectile grid, Footprint body) {
        if (touchesGrid(grid, body)) return true;
        if (grid.cutEdge >= 0) return false;
        // The three outward normals are opposite the posts, one inradius from the centre.
        for (int i = 0; i < 3; i++) {
            double dot = (body.x - grid.x) * gridX(grid, i) + (body.z - grid.z) * gridZ(grid, i);
            if (dot < -grid.radius * 0.5) return false;
        }
        return true;
    }

    static void settle(Duel.Fighter victim, Duel.Fighter owner, int tick) {
        Projectile grid = victim.net;
        if (grid == null) return;
        if (tick > grid.caughtAt && victim.kit.lastFired == tick) grid.struggles++;
        if (victim.lastHit == tick) grid.loss += victim.damage;
        if (victim.lastHit == tick || victim.kit.lastFired == tick) owner.shotRevision++;
        if (victim.hp > 0 && owner.hp > 0 && grid.struggles < Projectile.BREAK_ATTACKS
                && grid.loss < Projectile.BREAK_LOSS) return;
        grid.finished = tick;
        owner.shotRevision++;
        victim.bound = 0;
        victim.net = null;
        victim.motion.anchored = false;
        victim.motion.kickX = victim.motion.kickZ = 0;
        if (victim.hp > 0 && owner.hp > 0) victim.signal(CombatEvent.Type.ESCAPE, tick, 0);
    }
}
