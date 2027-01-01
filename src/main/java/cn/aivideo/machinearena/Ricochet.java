package cn.aivideo.machinearena;

import java.util.SplittableRandom;

public final class Ricochet {
    // Change the wait after firing. The eight-tick wind-up and skill recovery use the original loadout.
    public static final int BASIC_INTERVAL = 21;
    // The intercepting pair also scales damage. Other rework opponents use the original loadout.
    static final int HAMMER_POWER = 40;
    static final double HAMMER_REACH = 5.6;

    public static boolean applies(Machine first, Machine second, Rules rules) {
        return rules == Rules.REWORK && (first == Machine.HAMMER && second == Machine.LASER
            || first == Machine.LASER && second == Machine.HAMMER);
    }

    public static double multiplier(int tick) {
        // Preserve the full first minute. Reach the existing 7x ceiling after five seconds.
        double elapsed = Math.max(0, tick - Duel.OVERCLOCK);
        return 1.0 + Math.min(6.0, elapsed * 6.0 / (20.0 * 5.0));
    }

    public static double scale(Loadout source, boolean basic) {
        if (source == Loadout.HAMMER) return basic ? 0.525 : 0.72;
        return basic ? 0.58 : 0.65;
    }

    static double speed(Machine kind) {
        return kind.speed * 1.35;
    }

    static void launch(Duel.Fighter a, Duel.Fighter b, long seed) {
        SplittableRandom headings = new SplittableRandom(seed);
        start(a.kind == Machine.HAMMER ? a : b, headings.nextDouble());
        start(a.kind == Machine.LASER ? a : b, headings.nextDouble());
    }

    private static void start(Duel.Fighter fighter, double turn) {
        Movement m = fighter.motion;
        double angle = turn * 2 * Math.PI;
        m.vx = fighter.direction * speed(m.kind) * StrictMath.cos(angle);
        m.vz = speed(m.kind) * StrictMath.sin(angle);
        m.ricochet = true;
        fighter.kit.clash = new Clash(fighter);
        m.evadeIn = 0;
    }
}
