package cn.aivideo.machinearena;

import java.util.Locale;
import java.util.stream.IntStream;

public final class DefenseBreakdown {
    private static final int SEEDS = 1250;
    private static final String[] RESPONSES = {"normal", "evade", "guard"};

    private static final class Outcome {
        int attacks, hits, damage, blocked, center, outer;

        void add(Projectile shot, Duel.Fighter defender, int dealt, int saved) {
            attacks++;
            if (!shot.hit) {
                if (dealt != 0 || saved != 0) throw new AssertionError("Damage on miss");
                return;
            }
            hits++;
            damage += dealt;
            blocked += saved;
            if (shot.shape == AttackShape.SLAM) {
                double dx = shot.atX(shot.duration) - defender.motion.x;
                double dz = shot.atZ(shot.duration) - defender.motion.z;
                if (Math.hypot(dx, dz) <= 2.4) center++;
                else outer++;
            }
        }
    }

    private static void watch(Machine weapon, Machine target, int seed, boolean swap, Outcome[] records) {
        Duel game = new Duel(swap ? target : weapon, swap ? weapon : target, seed, Rules.REWORK);
        Duel.Fighter attacker = swap ? game.right : game.left;
        Duel.Fighter defender = swap ? game.left : game.right;
        AttackShape shape = weapon == Machine.HAMMER ? AttackShape.SLAM : AttackShape.ETCH;
        Projectile evasion = null;
        while (game.endedAt < 0) {
            int tick = game.tick;
            int before = attacker.stats.skillDamage;
            int blocked = defender.stats.absorbed;
            game.step();
            if (tick == game.tick || game.tick < 0 || game.tick == game.endedAt) continue;
            for (Projectile shot : attacker.shots) {
                if (shot.shape != shape) continue;
                if (shot.evaded) evasion = shot;
                if (shot.finished != game.tick) continue;
                int reaction = defender.motion.guard > 0 ? 2 : shot == evasion ? 1 : 0;
                records[reaction].add(shot, defender, attacker.stats.skillDamage - before,
                    defender.stats.absorbed - blocked);
            }
        }
    }

    private static void pair(Machine weapon, Machine target) {
        if (weapon == target) return;
        Outcome[] responses = {new Outcome(), new Outcome(), new Outcome()};
        for (int seed = 0; seed < SEEDS; seed++) {
            watch(weapon, target, seed, false, responses);
            watch(weapon, target, seed, true, responses);
        }
        for (int i = 0; i < responses.length; i++) {
            Outcome result = responses[i];
            if (result.attacks == 0) continue;
            System.out.printf(Locale.ROOT, "%s,%s,%s,%d,%d,%d,%d,%d,%d,%d%n",
                weapon.key,target.key,RESPONSES[i],target.health,result.attacks,result.hits,result.damage,
                result.blocked,result.center,result.outer);
        }
    }

    public static void main(String[] args) {
        Machine[] roster = Machine.ROSTER;
        System.out.println("attacker,target,reaction,health,shots,hits,damage,blocked,center,outer");
        IntStream.range(0,roster.length*2).parallel().forEach(index ->
            pair(index < roster.length ? Machine.HAMMER : Machine.LASER,roster[index % roster.length]));
    }
}
