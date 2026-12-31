package cn.aivideo.machinearena;

import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** Same clock and geometry on the two dev jars. Include the fatal tick for
 * attacks and damage, but exclude it for the historical distance fractions. */
public final class Engagements {
    private static final Machine[] RIVALS = { HAMMER, CUTTER, MIXER };
    private final Duel duel;
    private final Duel.Fighter laser, melee;
    private int samples, far, rim, wall, edgeRun, longest, escapes, rangeRun, longShots, longHits;
    private int casts, close, conflict, hold, run, maxHold, late, caught, simultaneous, interrupted;
    private int production, released, whiff, distant, near, incoming, damage, stuns;
    private int firstCast = -1;
    private boolean inReach, shootingFar;

    private Engagements(Machine rival, int seed, boolean reverse) {
        duel = new Duel(reverse ? LASER : rival, reverse ? rival : LASER, seed, Rules.REWORK);
        laser = reverse ? duel.left : duel.right;
        melee = reverse ? duel.right : duel.left;
    }

    private void movement(double gap) {
        samples++;
        double margin = laser.motion.limit - Math.sqrt(Movement.square(laser.motion.x, laser.motion.z));
        if (margin <= 1) wall++;
        if (margin <= 4.5) {
            rim++;
            longest = Math.max(longest, ++edgeRun);
        } else edgeRun = 0;
        if (gap <= melee.kind.kit.reach) {
            inReach = true;
            near++;
        }
        if (gap >= 8) {
            far++;
            if (++rangeRun == 4 && inReach) {
                escapes++;
                inReach = false;
            }
        } else rangeRun = 0;
    }

    private void actions(int previousHp, double before, double gap) {
        int tick = duel.tick;
        if ((laser.attackState() & (1 << 26)) != 0) {
            hold++;
            maxHold = Math.max(maxHold, ++run);
        } else run = 0;
        if (laser.castStart == tick) {
            casts++;
            if (firstCast < 0) firstCast = tick;
            if (before <= melee.kind.kit.reach) close++;
            if (laser.motion.dodge > 0 || laser.motion.guard > 0) conflict++;
            if (melee.kind == HAMMER && melee.castStart + HAMMER.kit.windup >= tick
                    && melee.castStart < tick) late++;
        }
        if (laser.interrupted == tick) {
            interrupted++;
            if (melee.castStart > laser.castStart) caught++;
        }
        for (Projectile p : laser.shots) {
            if (p.shape == AttackShape.BEAM && p.fired == tick) {
                production++;
                shootingFar = tick >= 60 && gap >= 8;
                if (shootingFar) longShots++;
            }
            if (p.finished != tick) continue;
            if (p.shape == AttackShape.BEAM && p.hit && shootingFar) longHits++;
            if (p.shape == AttackShape.ETCH) {
                released++;
                if (!p.hit) whiff++;
                if (gap >= 8) distant++;
                if (melee.kind == HAMMER && melee.castStart + HAMMER.kit.windup == tick) simultaneous++;
            }
        }
        for (Projectile p : melee.shots) {
            if (p.shape != AttackShape.SLAM || p.finished != tick) continue;
            incoming++;
            damage += previousHp - laser.hp;
            if (p.hit) stuns++;
        }
    }

    private String play(int seed) {
        while (duel.endedAt < 0) {
            int hp = laser.hp;
            double before = DecisionAudit.gap(duel);
            DecisionAudit.next(duel);
            if (duel.tick < 0) continue;
            double gap = DecisionAudit.gap(duel);
            if (duel.tick >= 60 && duel.endedAt < 0) movement(gap);
            actions(hp, before, gap);
        }
        return melee.kind.key + "," + seed + "," + melee.direction + "," + duel.endedAt + ","
            + laser.hp + "," + melee.hp + "," + (laser.result == Duel.WIN ? 1 : laser.result == Duel.DRAW ? 0.5 : 0)
            + "," + samples + "," + far + "," + near + "," + rim + "," + wall + "," + longest + "," + escapes
            + "," + production + "," + longShots + "," + longHits + "," + firstCast + "," + casts + "," + close
            + "," + hold + "," + maxHold + "," + conflict + "," + late + "," + interrupted + "," + caught
            + "," + simultaneous + "," + released + "," + whiff + "," + distant + "," + incoming + "," + stuns
            + "," + damage;
    }

    public static void main(String[] args) {
        boolean fixed = args[0].equals("fixed");
        int first = !fixed && args.length > 1 ? Integer.parseInt(args[1]) : 0;
        System.out.println("opponent,seed,meleeSide,endTick,laserHp,enemyHp,laserScore,samples,far,near,rim,wall,"
            + "longestRim,escapes,basics,farShots,farHits,firstCast,casts,closeCasts,wait,maxWait,defenseConflict,"
            + "afterHammer,interrupted,laterHammer,sameRelease,released,missed,farRelease,slams,stuns,slamTickLoss");
        for (Machine rival : RIVALS) {
            int count = fixed ? (rival == HAMMER ? 31 : 10) : Integer.parseInt(args[0]);
            IntStream.range(0, count * 2).parallel().mapToObj(i -> {
                int seed = fixed && i / 2 == 30 ? 467 : first + i / 2;
                return new Engagements(rival, seed, (i & 1) != 0).play(seed);
            }).forEachOrdered(System.out::println);
        }
    }
}
