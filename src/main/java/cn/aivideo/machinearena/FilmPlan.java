package cn.aivideo.machinearena;

import java.util.BitSet;

/** Map server frames to ordinary Duel.step calls without skipping combat events. */
public final class FilmPlan {
    public static final int TARGET = 88 * 20;
    public static final int CEILING = 90 * 20;
    public static final int TAIL = 170;
    public static final int OUTRO = 50;
    private static final int LEAD = 5;
    private static final int HOLD = 10;

    public final int seed, natural, frames, battleTicks, slow, protectedFrames;
    public final int result, remaining, comeback, grazes, interrupts, clashes;
    public final int speedLimit;
    private final byte[] extraSteps;

    public FilmPlan(Machine gold, Machine blue, int seed, Rules rules) {
        this.seed = seed;
        Duel duel = new Duel(gold, blue, seed, rules);
        Duel.Fighter a = duel.left, b = duel.right;
        BitSet realTime = new BitSet();
        realTime.set(0, Duel.COUNTDOWN);
        int[] tail = new int[TAIL + 1];
        int frame = 0, escapes = 0, simultaneous = 0;
        int maxGoldLead = 0, maxBlueLead = 0;
        while (duel.endedAt < 0 || duel.tick < duel.endedAt + OUTRO) {
            int prev = duel.tick;
            duel.step();
            int tick = duel.tick;
            if (duel.slowFrame >= 0) realTime.set(frame);
            if (tick >= 0 && prev != tick && (duel.endedAt < 0 || tick == duel.endedAt)) {
                tail[tick % tail.length] = frame;
                if (a.lastGraze == tick) escapes++;
                if (b.lastGraze == tick) escapes++;
                if (a.lastSpecial == tick && b.lastSpecial == tick) simultaneous++;
                if (a.lastHit == tick || b.lastHit == tick) {
                    int lead = (int) Math.round(100.0 * a.hp / gold.health - 100.0 * b.hp / blue.health);
                    maxGoldLead = Math.max(maxGoldLead, lead);
                    maxBlueLead = Math.max(maxBlueLead, -lead);
                }
                if (skill(a, tick) || skill(b, tick)) realTime.set(frame);
            }
            frame++;
        }

        battleTicks = duel.endedAt;
        natural = frame;
        slow = natural - Duel.COUNTDOWN - battleTicks - OUTRO;
        int start = tail[Math.max(0, battleTicks - TAIL) % tail.length];
        realTime.set(start, natural);
        // Preserve a little air before and after skills when the 90 second budget permits.
        // Only these extra handles can be surrendered. A cast or flight is never shortened.
        BitSet padded = new BitSet();
        for (int from = 0; from >= 0; ) {
            int until = realTime.nextClearBit(from);
            padded.set(Math.max(0, from - LEAD), Math.min(natural, until + HOLD));
            from = realTime.nextSetBit(until);
        }
        if (natural - capacity(padded, 2) <= CEILING) realTime = padded;
        protectedFrames = realTime.cardinality();
        speedLimit = natural - capacity(realTime, 2) <= CEILING ? 2 : 3;
        extraSteps = new byte[natural];
        frames = schedule(realTime);
        grazes = escapes;
        clashes = simultaneous;
        interrupts = a.stats.interrupts + b.stats.interrupts;
        result = a.result;
        remaining = result == Duel.DRAW ? 0 : result == Duel.WIN ? a.hp : b.hp;
        comeback = result == Duel.DRAW ? 0 : result == Duel.WIN ? maxBlueLead : maxGoldLead;
    }

    private static boolean skill(Duel.Fighter fighter, int tick) {
        if (fighter.casting == Duel.SPECIAL || fighter.interrupted == tick) return true;
        for (CombatEvent event : fighter.events) {
            if (tick - event.tick <= 3) return true;
        }
        for (Projectile shot : fighter.shots) {
            if (shot.intercepted && shot.shape == AttackShape.DISC_BACK && tick <= shot.fired + shot.duration) return true;
            if (shot.shape.protectsFilm(shot, tick)) return true;
        }
        return false;
    }

    private int capacity(BitSet realTime, int limit) {
        int capacity = 0;
        for (int from = realTime.nextClearBit(0); from < natural; ) {
            int end = realTime.nextSetBit(from);
            int length = end - from;
            capacity += length - (length + limit - 1) / limit;
            from = realTime.nextClearBit(end);
        }
        return capacity;
    }

    // Very long fights may need a few three-step frames after removing the extra handles.
    // The client can observe events up to two steps old, so never advance by more than three.
    private int schedule(BitSet realTime) {
        if (natural <= TARGET) return natural;
        int capacity = capacity(realTime, speedLimit);
        int target = speedLimit == 2 ? TARGET : CEILING - 20;
        int reductions = Math.min(capacity, natural - target);
        if (reductions == 0) return natural;
        int error = capacity / 2, output = 0;
        for (int source = 0; source < natural; ) {
            if (realTime.get(source)) {
                source++;
                output++;
                continue;
            }
            int end = realTime.nextSetBit(source);
            int length = end - source;
            int available = length - (length + speedLimit - 1) / speedLimit;
            error += available * reductions;
            int merges = error / capacity;
            error %= capacity;
            int count = length - merges;
            // Spread the merged steps over this interval instead of jumping at one end.
            int carry = count / 2;
            for (int i = 0; i < count; i++) {
                carry += merges;
                extraSteps[output + i] = (byte) (carry / count);
                carry %= count;
            }
            output += count;
            source = end;
        }
        return output;
    }

    public int steps(int frame) {
        return 1 + extraSteps[frame];
    }

    public static String seconds(int frames) {
        int hundredths = frames % 20 * 5;
        return frames / 20 + (hundredths < 10 ? ".0" : ".") + hundredths;
    }

    /** Keep the ranking public and deterministic. A draw has no surviving winner. */
    public int score() {
        int finish = result == Duel.DRAW ? 310 : Math.max(0, 300 - remaining * 2);
        return finish + Math.min(30, comeback) * 5 + 45 * interrupts + 24 * grazes
            + 90 * clashes - Math.max(0, frames - CEILING);
    }

    public static FilmPlan best(Machine gold, Machine blue, Rules rules, int first, int count) {
        if (count < 1 || count > 512) throw new IllegalArgumentException("每次筛选 1～512 个种子");
        FilmPlan best = null;
        for (int i = 0; i < count; i++) {
            if (Thread.currentThread().isInterrupted()) return null;
            FilmPlan candidate = new FilmPlan(gold, blue, first + i, rules);
            if (best == null || candidate.betterThan(best)) best = candidate;
        }
        return best;
    }

    private boolean betterThan(FilmPlan current) {
        boolean fits = frames <= CEILING;
        if (fits != (current.frames <= CEILING)) return fits;
        if (score() != current.score()) return score() > current.score();
        return frames < current.frames;
    }
}
