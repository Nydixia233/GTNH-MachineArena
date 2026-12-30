package cn.aivideo.machinearena;

/** Server-side, per fighter. Only resolved attacks enter the accuracy denominator. */
public final class BattleStats {
    public int basics, basicHits, criticals, casts, parts, partHits;
    public int dodges, passives, interrupts, biggestHit, skillDamage, absorbed;

    void resolve(Projectile shot) {
        if (shot.part == Projectile.BASIC) {
            basics++;
            if (shot.hit) {
                basicHits++;
                if (shot.critical) criticals++;
            }
        } else if (shot.part > 0) {
            parts++;
            if (shot.hit) partHits++;
        }
    }

    public String encode() {
        return basics + "," + basicHits + "," + criticals + "," + casts + "," + parts + "," + partHits
            + "," + dodges + "," + passives + "," + interrupts + "," + biggestHit
            + (skillDamage == 0 && absorbed == 0 ? "" : "," + skillDamage)
            + (absorbed == 0 ? "" : "," + absorbed);
    }

    public static BattleStats decode(String value) {
        String[] fields = value.split(",");
        BattleStats stats = new BattleStats();
        stats.basics = Integer.parseInt(fields[0]);
        stats.basicHits = Integer.parseInt(fields[1]);
        stats.criticals = Integer.parseInt(fields[2]);
        stats.casts = Integer.parseInt(fields[3]);
        stats.parts = Integer.parseInt(fields[4]);
        stats.partHits = Integer.parseInt(fields[5]);
        stats.dodges = Integer.parseInt(fields[6]);
        stats.passives = Integer.parseInt(fields[7]);
        stats.interrupts = Integer.parseInt(fields[8]);
        stats.biggestHit = Integer.parseInt(fields[9]);
        if (fields.length > 10) stats.skillDamage = Integer.parseInt(fields[10]);
        if (fields.length > 11) stats.absorbed = Integer.parseInt(fields[11]);
        return stats;
    }
}
