package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.AttackShape.*;
import static cn.aivideo.machinearena.CombatEvent.Type.*;
import static cn.aivideo.machinearena.Machine.*;

/** Test the normal REWORK entry and both seating orders; no injected rolls or pilot choices. */
final class RosterChecks {
    private RosterChecks() {}

    static void run() {
        for (boolean reverse : new boolean[] {false, true}) {
            replay(WIRE, CENTRIFUGE, 156, REEL, RECALL, reverse);
            replay(CRYO, MIXER, 79, VENT, LOCK, reverse);
            replay(LASER, HAMMER, 467, CALIBRATE, RUSH, reverse);
            replay(CUTTER, ARC, 15, GLIDE, SHIELD, reverse);
        }
    }

    private static void replay(Machine first, Machine second, int seed, CombatEvent.Type firstAction,
                               CombatEvent.Type secondAction, boolean reverse) {
        Duel d = new Duel(reverse ? second : first, reverse ? first : second, seed, Rules.REWORK);
        Duel.Fighter a = reverse ? d.right : d.left;
        Duel.Fighter b = reverse ? d.left : d.right;
        int firstUses = 0, secondUses = 0, freezes = 0, fractures = 0, chargedBolts = 0;
        int freezeTick = -1;
        boolean enhancedHit = false, trail = false, recovered = false;
        while (d.endedAt < 0) {
            int before = d.tick;
            d.step();
            if (d.tick == before || d.tick < 0) continue;
            for (CombatEvent event : a.events) {
                if (event.tick != d.tick) continue;
                if (event.type == firstAction) firstUses++;
                if (event.type == BRITTLE) {
                    freezes++;
                    freezeTick = d.tick;
                }
                if (event.type == FRACTURE) {
                    check(freezeTick >= 0 && d.tick > freezeTick, "Shatter needs a prior freeze");
                    fractures++;
                    freezeTick = -1;
                }
            }
            for (CombatEvent event : b.events) {
                if (event.tick != d.tick) continue;
                if (event.type == secondAction) secondUses++;
                if (event.type == DISCHARGE) {
                    check(event.saved > 0 && b.kit.stacks == 0, "Stored charge spent twice");
                    chargedBolts++;
                }
            }
            for (Projectile p : a.shots) {
                if (p.shape == ICE && p.part == Projectile.RETURN) trail = true;
                if (p.shape == SWEEP && p.contactTick == d.tick && a.kit.boost > 0) enhancedHit = true;
            }
            if (second == CENTRIFUGE && b.kit.stacks > 0) recovered = true;
        }
        check(firstUses > 0 && secondUses > 0, "Missing technique for " + first + " / " + second);
        check(a.stats.basicHits > 0 && b.stats.basicHits > 0 && a.stats.casts > 0 && b.stats.casts > 0,
            "An action crowded out the normal attack or ultimate");
        if (first == CRYO) check(trail && freezes >= fractures && fractures > 0, "Missing frost sequence");
        if (first == WIRE) check(recovered && b.stats.casts > a.stats.casts, "Broken return cycle");
        if (first == CUTTER) {
            check(enhancedHit && a.stats.skillDamage == 0, "Overdrive must boost the blade only");
            check(chargedBolts > 0, "Missing charged third strike");
        }
        if (first == LASER) check(a.stats.skillDamage > 0 && b.stats.skillDamage > 0, "Missing burst");
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
