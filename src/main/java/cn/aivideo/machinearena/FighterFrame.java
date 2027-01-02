package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.MachineEntity.*;

/** Mutable on the server thread. Both fighters travel together as a single immutable watcher value. */
final class FighterFrame {
    private static final int[] FIELDS = { HP, TIME, ENERGY, CAST, WINDUP, STUN, CHILL, BREACH, STRIKE, SPECIAL,
        HIT, DAMAGE, RESULT, FINISH, POSE, CAST_START, PASSIVE, INTERRUPT, SLOW_FRAME, PROGRESS };

    final int[] values = new int[PROGRESS + 1];
    ContactPath path;
    String shots = "";
    CombatEvent[] events = CombatEvent.EMPTY;
    private int shotRevision;

    void capture(Duel duel, Duel.Fighter fighter, int budget, int elapsed) {
        Movement body = fighter.motion;
        events = fighter.events;
        int gridX = (int) Math.round(body.x * 256);
        int gridZ = (int) Math.round(body.z * 256);
        values[POSE] = gridX << 16 | gridZ & 0xFFFF;
        values[HP] = fighter.hp;
        values[TIME] = duel.tick;
        values[ENERGY] = fighter.energy();
        values[CAST] = fighter.attackState();
        path = null;
        if (body.ricochet) values[CAST] |= Integer.MIN_VALUE;
        if (duel.endedAt < 0) values[CAST] |= body.hydraulicPhase << 28;
        if (body.path != null && body.path.count >= 2 && duel.tick >= 0) {
            Movement other = (fighter == duel.left ? duel.right : duel.left).motion;
            if (sendPath(body, other)) path = body.path;
        }
        values[WINDUP] = fighter.windup | budget << 8;
        // A 16-bit film budget leaves one byte for the independent technique clock.
        if (body.cruise != null && duel.tick >= 0) {
            values[WINDUP] |= (body.cruise.techniqueCooldown(duel.tick) + 1) << 24;
        }
        values[STUN] = fighter.stun | fighter.bound << 8 | (fighter.lastGraze + 1) << 16;
        values[CHILL] = fighter.chill | elapsed << 8;
        values[BREACH] = fighter.breach | (fighter.kit == null ? 0 : fighter.kit.boost << 8) | body.guard << 16;
        if (body.ricochet) values[BREACH] |= fighter.kit.clash.cue(duel.tick).ordinal() << 24;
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

    private static boolean sendPath(Movement body, Movement other) {
        if (body.path.needsDetail() || other.path.needsDetail()) return true;
        // The usual 1/256-block grid can move a near miss inside the feet. Keep both centres exact
        // whenever the last straight step could have reached the envelope, including rounding error.
        double dx = body.x - other.x, dz = body.z - other.z;
        double travel = Math.hypot(dx - (body.prevX - other.prevX), dz - (body.prevZ - other.prevZ));
        if (nearRail(body) || nearRail(other)) return true;
        double bound = MachineHull.contact(body.kind, other.kind, 0) + travel + 2.0 / 256;
        return dx * dx + dz * dz <= bound * bound;
    }

    private static boolean nearRail(Movement m) {
        double safe = m.arenaRadius - m.kind.hull.radius - 0.05;
        return Movement.square(m.x, m.z) > safe * safe || Movement.square(m.prevX, m.prevZ) > safe * safe;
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
        if (path != null) path.append(out);
        out.append(':').append(shots);
        for (CombatEvent event : events) {
            if (event.tick + CombatEvent.KEEP > values[TIME]) event.write(out);
        }
    }

    static void decode(String data, FighterFrame gold, FighterFrame blue) {
        String[] sections = data.split(":", -1);
        if (sections.length != 4) throw new IllegalArgumentException("Invalid duel frame");
        gold.read(sections[0], sections[1]);
        blue.read(sections[2], sections[3]);
    }

    private void read(String numbers, String projectiles) {
        String[] entries = numbers.split(",");
        if (entries.length < FIELDS.length) throw new IllegalArgumentException("Invalid machine frame");
        for (int i = 0; i < FIELDS.length; i++) values[FIELDS[i]] = Integer.parseInt(entries[i]);
        path = entries.length == FIELDS.length ? null : ContactPath.read(entries, FIELDS.length);
        int marker = projectiles.indexOf('~');
        shots = marker < 0 ? projectiles : projectiles.substring(0, marker);
        events = marker < 0 ? CombatEvent.EMPTY : CombatEvent.read(projectiles.substring(marker + 1));
    }
}
