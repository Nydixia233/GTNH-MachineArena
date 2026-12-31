package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

import java.util.Locale;
import java.util.stream.IntStream;

/** H15. Natural starts count actual charge orders. Deadline setups separately
 * compare a single forced order, with the real battle clock and hit rules. */
public final class FinishAudit {
    private static String natural(int seed, int side) {
        Duel d = new Duel(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, Rules.REWORK);
        Duel.Fighter laser = side > 0 ? d.right : d.left;
        Duel.Fighter hammer = side > 0 ? d.left : d.right;
        Pilot p = laser.motion.pilot;
        int casts = 0, normal = 0, first = 0, close = 0, lethal = 0, late = 0;
        int riskTick = -1, riskHp = -1, riskWind = -1;
        int riskyPulses = 0, firstPulse = -1;
        boolean raised = false;
        while (d.endedAt < 0) {
            boolean lifting = hammer.casting == Duel.NORMAL;
            boolean loaded = laser.kit.naturalDelay() <= 1 && laser.casting == Duel.NONE;
            int hp = laser.hp;
            int windup = hammer.windup;
            boolean danger = lifting && !raised && laser.kit.malletLethal(d.tick + windup + 2, hammer.passiveProgress());
            DecisionAudit.next(d);
            boolean opening = lifting && !raised;
            if (opening && p.rival.basicAge != 1) throw new AssertionError("Mallet observation");
            boolean near = opening && p.laser.contact <= windup + 1;
            if (p.order == Pilot.Order.SPECIAL) {
                casts++;
                if (d.tick + Loadout.LASER.windup > Duel.LIMIT) late++;
                if (lifting) normal++;
                if (opening) first++;
                if (near) close++;
                if (near && danger) {
                    lethal++;
                    riskTick = d.tick;
                    riskHp = hp;
                    riskWind = windup;
                }
            }
            if (near && danger && p.order == Pilot.Order.BASIC && loaded) {
                riskyPulses++;
                if (firstPulse < 0) firstPulse = d.tick;
            }
            raised = lifting;
        }
        return seed + "," + side + "," + casts + "," + normal + "," + first + "," + close + ","
            + lethal + "," + late + "," + riskTick + "," + riskHp + "," + riskWind + ","
            + d.tick + "," + laser.hp + "," + hammer.hp + "," + riskyPulses + "," + firstPulse;
    }

    private static void deadline(int side, int tick, int health, int guard, int stun, String branch) {
        Duel d = new Duel(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, 81, Rules.REWORK, () -> 0);
        d.tick = tick - 1;
        double half = (8 + HAMMER.bodyRadius + LASER.bodyRadius + 0.55) / 2;
        d.left.motion.x = d.left.motion.prevX = -half;
        d.right.motion.x = d.right.motion.prevX = half;
        Duel.Fighter laser = side > 0 ? d.right : d.left;
        Duel.Fighter hammer = side > 0 ? d.left : d.right;
        laser.hp = 100;
        hammer.hp = health;
        hammer.motion.guard = guard;
        hammer.motion.evadeIn = laser.motion.evadeIn = 0;
        hammer.stun = stun;
        if (stun == 0) hammer.recover(26);
        for (int i = 0; i < 1300 && laser.energy() < Duel.MAX_EU; i++) laser.kit.advance(i, 0);
        Pilot pilot = laser.motion.pilot;
        if (!branch.equals("live")) pilot.replayAttack = Pilot.Order.valueOf(branch);
        Pilot.Order first = null;
        int fired = -1, hit = -1, hurt = -1, lock = -1, release = -1;
        while (d.endedAt < 0) {
            DecisionAudit.next(d);
            if (d.tick == tick) first = pilot.order;
            if (fired < 0 && laser.kit.lastFired == d.tick) fired = d.tick;
            if (hit < 0 && hammer.hp < health) hit = d.tick;
            if (hurt < 0 && laser.hp < 100) hurt = d.tick;
            if (release < 0 && laser.released > 0) release = d.tick;
            for (Projectile shot : laser.shots) if (shot.shape == AttackShape.ETCH) lock = shot.fired;
        }
        if (!branch.equals("live") && !branch.equals(first.name())) throw new AssertionError("Illegal override");
        System.out.printf(Locale.ROOT, "%d,%d,%d,%d,%d,%s,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
            side, tick, health, guard, stun, branch, first, fired, lock, release,
            hit, hurt, d.tick, laser.hp, hammer.hp, laser.result);
    }

    public static void main(String[] args) {
        if (args.length > 0) {
            System.out.println("seed,side,casts,normal,first,close,lethal,late,riskTick,riskHp,riskWind,"
                + "end,laser,hammer,riskyPulses,firstPulse");
            IntStream.range(0, 2 * Integer.parseInt(args[0])).parallel()
                .mapToObj(i -> natural(i / 2, i % 2 == 0 ? 1 : -1)).forEachOrdered(System.out::println);
            return;
        }
        System.out.println("side,tick,health,guard,stun,branch,first,fired,lock,release,hit,hurt,end,laser,hammer,result");
        for (int side : new int[] { 1, -1 }) {
            for (String branch : new String[] { "live", "BASIC", "SPECIAL" }) {
                for (int tick : new int[] { 2964, 2965, 2986, 2987, 2988 }) {
                    for (int health : new int[] { 130, 145, 159, 160, 180, 205 }) {
                        deadline(side, tick, health, 0, 0, branch);
                    }
                    deadline(side, tick, 260, 0, 40, branch);
                }
                for (int guard : new int[] { 14, 15 }) deadline(side, 2964, 145, guard, 0, branch);
            }
        }
    }
}
