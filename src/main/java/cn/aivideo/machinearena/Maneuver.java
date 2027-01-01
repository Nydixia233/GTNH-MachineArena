package cn.aivideo.machinearena;

/** Telegraph followed by one committed, collision-limited translation. No immunity. */
final class Maneuver {
    static final int CUT_LEAD = 2, REEL_LEAD = 4, TRAVEL = 6;
    static final double CUT_DISTANCE = 8.5, REEL_DISTANCE = 7.5;
    private int launch, until;
    private double vx, vz;
    private Projectile pending;
    private int edge, post;

    void cut(Projectile grid, int edge, int post) {
        pending = grid;
        this.edge = edge;
        this.post = post;
    }

    // Both pilots see the same grid. The edge then goes dark before contact on this tick.
    void commitCut(Duel.Fighter fighter, int tick) {
        if (pending == null) return;
        pending.cutEdge = edge;
        pending.anchor = post;
        pending.cutAt = tick;
        fighter.shotRevision++;
        fighter.signal(CombatEvent.Type.REEL, tick, 0, AttackShape.postX(pending, post), AttackShape.postZ(pending, post));
        pending = null;
    }

    boolean active(int tick) {
        return tick < until;
    }

    void start(Duel.Fighter fighter, int tick, int lead, double x, double z) {
        launch = tick + lead;
        until = launch + TRAVEL;
        vx = x;
        vz = z;
        // The decision is made before release. An already flying attack is never recalled.
        fighter.casting = Duel.NONE;
        fighter.windup = 0;
    }

    void stopIfDue(Movement body, int tick, boolean interrupted) {
        if (until == 0 || tick < until && !interrupted) return;
        // Do not feed the last dash velocity into normal steering. Preserve external knockback.
        body.vx = body.vz = 0;
        until = 0;
    }

    void drive(Movement body, int tick) {
        body.vx = tick < launch ? 0 : vx;
        body.vz = tick < launch ? 0 : vz;
    }
}
