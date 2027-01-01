package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.MachineEntity.*;

/** Mutable on the server thread. Both fighters travel together as a single immutable watcher value. */
final class FighterFrame {
    private static final int[] FIELDS = { HP, TIME, ENERGY, CAST, WINDUP, STUN, CHILL, BREACH, STRIKE, SPECIAL,
        HIT, DAMAGE, RESULT, FINISH, POSE, CAST_START, PASSIVE, INTERRUPT, SLOW_FRAME, PROGRESS };

    final int[] values = new int[PROGRESS + 1];
    String shots = "";
    private int shotRevision;

    void capture(Duel duel, Duel.Fighter fighter, int budget, int elapsed) {
        Movement body = fighter.motion;
        int gridX = (int) Math.round(body.x * 256);
        int gridZ = (int) Math.round(body.z * 256);
        values[POSE] = gridX << 16 | gridZ & 0xFFFF;
        values[HP] = fighter.hp;
        values[TIME] = duel.tick;
        values[ENERGY] = fighter.energy();
        values[CAST] = fighter.attackState();
        if (body.ricochet) {
            int phase = duel.endedAt < 0 ? body.hydraulicPhase : 0;
            values[CAST] |= Integer.MIN_VALUE | phase << 28;
        }
        values[WINDUP] = fighter.windup | budget << 8;
        values[STUN] = fighter.stun | fighter.bound << 8 | (fighter.lastGraze + 1) << 16;
        values[CHILL] = fighter.chill | elapsed << 8;
        values[BREACH] = fighter.breach | (fighter.kit == null ? 0 : fighter.kit.boost << 8) | body.guard << 16;
        values[STRIKE] = fighter.lastStrike;
        values[SPECIAL] = fighter.lastSpecial;
        values[CAST_START] = fighter.castStart;
        values[PASSIVE] = fighter.lastPassive;
        values[INTERRUPT] = fighter.interrupted;
        values[SLOW_FRAME] = duel.slowFrame;
        values[PROGRESS] = fighter.passiveProgress() | fighter.released << 8
            | body.dodge << 16 | (fighter.hitCritical ? 1 << 24 : 0) | body.evadeIn << 25;
        if (shotRevision != fighter.shotRevision || (fighter.result != 0 && values[RESULT] == 0)) {
            shots = Projectile.encode(fighter.shots);
            if (fighter.result != 0) shots += "|" + fighter.stats.encode();
            shotRevision = fighter.shotRevision;
        }
        values[HIT] = fighter.lastHit;
        values[DAMAGE] = fighter.damage | (fighter.kit == null ? 0 : fighter.kit.displayedDamage() << 16);
        values[RESULT] = fighter.result;
        values[FINISH] = duel.endedAt;
    }

    // Projectiles use commas and semicolons, and the optional report starts with a vertical bar.
    // A colon delimits the four sections even at spawn, when both shot lists are empty.
    static String encode(FighterFrame gold, FighterFrame blue) {
        StringBuilder out = new StringBuilder(256 + gold.shots.length() + blue.shots.length());
        gold.append(out);
        out.append(':');
        blue.append(out);
        return out.toString();
    }

    private void append(StringBuilder out) {
        for (int field : FIELDS) out.append(values[field]).append(',');
        out.append(':').append(shots);
    }

    static void decode(String data, FighterFrame gold, FighterFrame blue) {
        String[] sections = data.split(":", -1);
        if (sections.length != 4) throw new IllegalArgumentException("Invalid duel frame");
        gold.read(sections[0], sections[1]);
        blue.read(sections[2], sections[3]);
    }

    private void read(String numbers, String projectiles) {
        String[] entries = numbers.split(",");
        if (entries.length != FIELDS.length) throw new IllegalArgumentException("Invalid machine frame");
        for (int i = 0; i < FIELDS.length; i++) values[FIELDS[i]] = Integer.parseInt(entries[i]);
        shots = projectiles;
    }
}
