package cn.aivideo.machinearena;

import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** Attack gaps include the opening and the final unfinished interval. Measure
 * combat ticks, so a slow-motion frame never counts as another opportunity. */
public final class TempoAudit {
    private static final class Clock {
        int first = -1, last = -1, count, gapStart = -1, longest;

        void sample(int tick, boolean event) {
            if (event) {
                if (first < 0) first = tick;
                last = tick;
                count++;
            } else if (tick - last > longest) {
                longest = tick - last;
                gapStart = last + 1;
            }
        }

        String columns() {
            return count + "," + first + "," + last + "," + gapStart + "," + longest;
        }
    }

    private final Duel.Fighter actor, opponent;
    private final Clock fires = new Clock(), hits = new Clock(), charges = new Clock();
    private int release, specials, behind = -1, deficitTicks, hp, otherHp;

    private TempoAudit(Duel.Fighter actor, Duel.Fighter opponent) {
        this.actor = actor;
        this.opponent = opponent;
    }

    private void before() {
        // These four kits release in one step. Both fire() calls precede
        // damage. An interrupt or KO may already have cleared the final pose.
        release = actor.windup == 1 && actor.stun <= 1 ? actor.casting : Duel.NONE;
    }

    private void sample(Duel duel) {
        int tick = duel.tick;
        if (release == Duel.SPECIAL) specials++;
        fires.sample(tick, release != Duel.NONE);
        hits.sample(tick, actor.lastStrike == tick);
        charges.sample(tick, actor.castStart == tick);
        if (tick < 60 || duel.endedAt >= 0) return;
        double own = (double) actor.hp / actor.kind.health;
        double other = (double) opponent.hp / opponent.kind.health;
        if (own <= 0.20 && other - own >= 0.10) {
            deficitTicks++;
            if (behind < 0) {
                behind = tick;
                hp = actor.hp;
                otherHp = opponent.hp;
            }
        }
    }

    private String row(int seed, int end) {
        return actor.kind.key + "," + opponent.kind.key + "," + seed + "," + actor.direction
            + "," + end + "," + fires.columns() + "," + specials + "," + hits.columns() + "," + charges.columns()
            + "," + behind + "," + deficitTicks + "," + hp + "," + otherHp
            + "," + actor.hp + "," + opponent.hp + "," + actor.result
            + "," + actor.lastSpecial + "," + actor.interrupted;
    }

    private static String play(Machine melee, int seed, boolean reverse) {
        Duel duel = new Duel(reverse ? LASER : melee, reverse ? melee : LASER, seed, Rules.REWORK);
        TempoAudit left = new TempoAudit(duel.left, duel.right);
        TempoAudit right = new TempoAudit(duel.right, duel.left);
        while (duel.endedAt < 0) {
            left.before();
            right.before();
            DecisionAudit.next(duel);
            if (duel.tick >= 0) {
                left.sample(duel);
                right.sample(duel);
            }
        }
        return left.row(seed, duel.endedAt) + "\n" + right.row(seed, duel.endedAt);
    }

    public static void main(String[] args) {
        int seeds = Integer.parseInt(args[0]);
        System.out.println("actor,opponent,seed,side,end,fires,firstFire,lastFire,fireGapStart,fireGap,specials,"
            + "hitTicks,firstHit,lastHit,hitGapStart,hitGap,charges,firstCharge,lastCharge,chargeGapStart,chargeGap,"
            + "behind,deficitTicks,hpBehind,otherBehind,hp,otherHp,result,lastSpecialHit,lastInterrupted");
        for (Machine melee : new Machine[] { HAMMER, CUTTER, MIXER }) {
            IntStream.range(0, seeds * 2).parallel()
                .mapToObj(i -> play(melee, i / 2, i % 2 != 0)).forEachOrdered(System.out::println);
        }
    }
}
