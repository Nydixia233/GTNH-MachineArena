package cn.aivideo.machinearena;

/** Fractions of firing range. Reaction and patience are measured in arena ticks. */
public enum Tactic {
    PRESS("近身压制", 0.34, 0.72, 0.67, 1.00, 2, 10),
    KITE("拉开距离", 0.42, 0.81, 0.77, 1.00, 2, 8),
    FLANK("侧翼绕切", 0.38, 0.83, 0.81, 1.04, 1, 7),
    GUARD("守住中场", 0.42, 0.88, 0.73, 1.00, 3, 12);

    public final String title;
    final double near, far, strafe, roam;
    final int reaction, patience;

    Tactic(String title, double near, double far, double strafe, double roam, int reaction, int patience) {
        this.title = title;
        this.near = near;
        this.far = far;
        this.strafe = strafe;
        this.roam = roam;
        this.reaction = reaction;
        this.patience = patience;
    }

    /** Only observe the last completed tick, before either fighter selects an action. */
    boolean opening(Duel.Fighter self, Duel.Fighter enemy, double gap) {
        if (self.motion.cruise != null) return self.motion.cruise.opening(gap);
        if (self.hp * 10 <= self.kind.health) return true;
        if (enemy.stun > 1 || enemy.chill > 1 || enemy.casting == Duel.SPECIAL) return true;
        if (enemy.motion.dodge > 2) return false;
        switch (this) {
            case PRESS: return gap < 13 || enemy.motion.evadeIn > 18;
            case KITE: return gap < 11 || enemy.motion.evadeIn > 15;
            case FLANK: return gap < 10 || enemy.motion.evadeIn > 17;
            case GUARD: return enemy.casting == Duel.NORMAL || enemy.motion.evadeIn > 20;
            default: throw new AssertionError(this);
        }
    }
}
