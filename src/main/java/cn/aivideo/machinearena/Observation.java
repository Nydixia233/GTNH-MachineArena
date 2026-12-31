package cn.aivideo.machinearena;

/** Public rival state at the end of the previous combat tick. Positions and
 * existing warnings stay fixed until both pilots have submitted their orders. */
final class Observation {
    int casting, windup, energy, recovery, stun, guard, dodge, castAge;

    void read(Duel.Fighter rival, int tick) {
        casting = rival.casting;
        windup = rival.windup;
        energy = rival.energy();
        stun = rival.stun;
        guard = rival.motion.guard;
        dodge = rival.motion.dodge;
        castAge = casting == Duel.SPECIAL ? tick - rival.castStart : 0;
        recovery = Rules.REWORK.recoveryTime(tick - 1, rival.chill, rival.recoveryLeft());
    }

    boolean charging(int reaction) {
        return casting == Duel.SPECIAL && castAge >= reaction;
    }
}
