package cn.aivideo.machinearena;

/** One fighter's resources in the hammer/laser ricochet matchup. All timers use combat ticks. */
public final class Clash {
    public enum Cue {
        NONE(""), BRACE("冲锋格挡"), STORED("蓄压待返"), RIPOSTE("反压锤"),
        PRISM("折光护盾"), REFRACT("折光卸力"), AIM("定线狙击"), SNIPE("狙击命中"), MISS("狙击落空");

        private static final Cue[] VALUES = values();
        public final String label;

        Cue(String label) { this.label = label; }

        static Cue decode(int value) { return value < VALUES.length ? VALUES[value] : NONE; }
    }

    public static final int LEAD = 4;
    private static final int SHIELD_TICKS = 12;
    private static final int RETURN_TICKS = 28;
    private static final double COUNTER_POWER = 1.25;
    private static final double FOCUS_POWER = 1.50;
    private static final double PRISM_REDUCTION = 0.35;
    private static final double BRACE_REDUCTION = 0.50;
    private static final double NEAR = Machine.HAMMER.bodyRadius + Machine.LASER.bodyRadius
        + 0.55 + Ricochet.HAMMER_REACH + 2;

    private final Duel.Fighter owner;
    private boolean ready, braced;
    private int shieldUntil, counterUntil, flashUntil;
    private Cue flash = Cue.NONE;
    private Projectile sight;

    Clash(Duel.Fighter owner) {
        this.owner = owner;
    }

    // Movement has finished and neither attack has resolved. A hit this tick cannot pay for a shield.
    void prepare(int tick, Movement target, AttackFactory attacks) {
        Movement body = owner.motion;
        if (owner.kind == Machine.HAMMER) {
            if (body.hydraulicPhase != 7) braced = false;
            return;
        }

        boolean near = Movement.square(body.x - target.x, body.z - target.z) <= NEAR * NEAR;
        if (near) ready = true;
        Observation hammer = body.pilot.rival;
        boolean incoming = hammer.casting == Duel.NORMAL || hammer.malletInFlight
            || hammer.casting == Duel.NONE && hammer.recovery <= SHIELD_TICKS - DefensePlan.basicTime(Loadout.HAMMER);
        if (owner.kit.stacks < 3 || owner.stun > 0 || owner.casting == Duel.SPECIAL) return;
        // Preserve the full mark multiplier for the upcoming ultimate.
        if (body.cruise != null && owner.energy() >= 65) return;
        if (body.path.touch >= 0 && tick >= shieldUntil && incoming) {
            owner.kit.stacks = 0;
            shieldUntil = tick + SHIELD_TICKS;
        } else if (!near && ready && owner.casting == Duel.NORMAL && owner.windup == LEAD) {
            owner.kit.stacks = 0;
            ready = false;
            sight = attacks.ray(AttackShape.BEAM, target, tick, 0, LEAD + 5, 0.34, 2);
            sight.variant = Projectile.FOCUSED;
        }
    }

    Projectile releaseSight() {
        Projectile shot = sight;
        sight = null;
        return shot;
    }

    void interrupt() {
        if (sight == null) return;
        owner.shots.remove(sight);
        owner.shotRevision++;
        sight = null;
    }

    void swing(Projectile shot, int tick) {
        if (tick >= counterUntil) return;
        // The extra pressure is spent on the swing, including misses.
        counterUntil = 0;
        shot.variant = Projectile.COUNTER;
        show(Cue.RIPOSTE, tick);
    }

    double counterPower(double base, int release) {
        return release < counterUntil ? base * COUNTER_POWER : base;
    }

    static double power(Projectile shot, double base) {
        if (shot.focused()) return base * FOCUS_POWER;
        if (shot.counter()) return base * COUNTER_POWER;
        return base;
    }

    int shieldDamage(int amount, int tick) {
        return tick < shieldUntil ? reduce(amount, PRISM_REDUCTION) : amount;
    }

    int defend(Projectile shot, int amount, int tick) {
        if (shot.shape == AttackShape.BEAM && !shot.focused() && canBrace()) {
            braced = true;
            counterUntil = tick + RETURN_TICKS + 1;
            return reduce(amount, BRACE_REDUCTION);
        }
        if (shot.shape == AttackShape.MALLET && tick < shieldUntil) {
            int reduced = shieldDamage(amount, tick);
            shieldUntil = 0;
            show(Cue.REFRACT, tick);
            return reduced;
        }
        return amount;
    }

    private boolean canBrace() {
        return owner.motion.hydraulicPhase == 7 && !braced;
    }

    private static int reduce(int amount, double fraction) {
        return Math.max(1, (int) Math.round(amount * (1 - fraction)));
    }

    void resolved(Projectile shot, int tick) {
        if (shot.focused()) show(shot.hit ? Cue.SNIPE : Cue.MISS, tick);
    }

    private void show(Cue cue, int tick) {
        flash = cue;
        flashUntil = tick + 10;
    }

    Cue cue(int tick) {
        if (tick < 0 || owner.result != 0) return Cue.NONE;
        if (canBrace()) return Cue.BRACE;
        if (tick < counterUntil) return Cue.STORED;
        if (tick < shieldUntil) return Cue.PRISM;
        for (Projectile shot : owner.shots) {
            if (shot.focused() && shot.finished < 0) return Cue.AIM;
        }
        return tick < flashUntil ? flash : Cue.NONE;
    }
}
