package cn.aivideo.machinearena;

/** Public rival state at the end of the previous combat tick. Positions and
 * existing warnings stay fixed until both pilots have submitted their orders. */
final class Observation {
    private static final int HISTORY = 5;
    private final double[] historyX = new double[HISTORY], historyZ = new double[HISTORY];
    private int samples, cursor;
    int casting, windup, energy, recovery, stun, guard, dodge, castAge, stacks;
    int rushSeen = -1000;
    int basicAge, boost, lastFreeEnergy;
    boolean malletInFlight;
    int lockUntil;
    double vx, vz;

    void read(Duel.Fighter rival, int tick) {
        if (rival.casting == Duel.NORMAL) basicAge++;
        else if (casting != Duel.NORMAL) basicAge = 0;
        casting = rival.casting;
        windup = rival.windup;
        energy = rival.energy();
        // Spending the meter must not turn an imminent heavy strike into a
        // safe opening before its wind-up has been recognized.
        if (casting != Duel.SPECIAL) lastFreeEnergy = energy;
        stun = rival.stun;
        guard = rival.motion.guard;
        dodge = rival.motion.dodge;
        castAge = casting == Duel.SPECIAL ? tick - rival.castStart : 0;
        recovery = Rules.REWORK.recoveryTime(tick - 1, rival.chill, rival.recoveryLeft());
        stacks = rival.passiveProgress();
        boost = rival.kit.boost;
        lockUntil = rival.kit.lockUntil;
        malletInFlight = false;
        if (rival.kind == Machine.HAMMER) {
            for (Projectile shot : rival.shots) {
                if (shot.shape == AttackShape.MALLET && shot.fired < tick && shot.finished < 0) {
                    malletInFlight = true;
                    break;
                }
            }
        }
        Movement m = rival.motion;
        if (samples > 0) {
            int start = samples == HISTORY ? cursor : 0;
            vx = (m.x - historyX[start]) / samples;
            vz = (m.z - historyZ[start]) / samples;
        }
        historyX[cursor] = m.x;
        historyZ[cursor] = m.z;
        cursor = (cursor + 1) % HISTORY;
        if (samples < HISTORY) samples++;
        // Infer a recent surge from visible displacement, never from the other pilot's timer.
        if (rival.kind == Machine.HAMMER && tick - rushSeen > 40 && dodge == 0
                && Movement.square(vx, vz) > 0.54 * 0.54) rushSeen = tick;
    }

    boolean charging(int reaction) {
        return casting == Duel.SPECIAL && castAge >= reaction;
    }
}
