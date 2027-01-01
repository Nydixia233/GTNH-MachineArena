package cn.aivideo.machinearena;

import java.util.Arrays;

public final class TuningChecks {
    public static void main(String[] args) {
        ArenaLab lab = ArenaLab.open(new String[]{"lab","new","cutter","arc","15","d"});
        double before = lab.duel.left.motion.vx;
        LabTuning[] profiles = LabTuning.parse(Arrays.asList("g.hp=2500", "b.hp=3100", "g.damage=1.5",
            "g.interval=14", "g.windup=4", "g.speed=1.1", "g.turn=1.4", "g.evade=42", "g.reaction=0",
            "g.charge=2", "g.knockback=1.3", "g.color=56EAFB", "g.size=1.2", "g.lifetime=1.5",
            "g.volume=0.6", "g.pitch=1.1"));
        profiles[0].apply(lab.duel.left);
        profiles[1].apply(lab.duel.right);
        Duel.Fighter gold = lab.duel.left;
        LabChecks.check(gold.maxHp() == 2500 && lab.duel.right.maxHp() == 3100);
        LabChecks.check(gold.motion.evadeIn == 42 && gold.kit.basicInterval() == 14);
        LabChecks.check(gold.motion.vx == before * 1.1 && gold.motion.tuning.reaction == 0);
        gold.beginAttack(0, false);
        LabChecks.check(gold.windup == 4);
        LabTuning.bind(12, profiles[0]);
        LabChecks.check(LabTuning.visual(12).tint == 0x56EAFB && LabTuning.visual(12).pitch == 1.1f);
        LabTuning.remove(12);
        LabChecks.check(LabTuning.visual(12).size == 1 && LabTuning.visual(12).volume == 1);
        for (String invalid : new String[]{"g.hp=0","g.speed=NaN","g.no=5","g.color=Z12345","x.hp=40"}) {
            try {
                LabTuning.parse(Arrays.asList(invalid));
                throw new AssertionError(invalid);
            } catch (IllegalArgumentException expected) {
                // Invalid profiles must never become active.
            }
        }
        System.out.println("profile range, application, timing and isolation passed");
    }
}
