package cn.aivideo.machinearena;

import java.util.Locale;

import static cn.aivideo.machinearena.Machine.HAMMER;
import static cn.aivideo.machinearena.Machine.LASER;

/** Compare a single attack or exit with the live policy. Each branch plays the
 * same deterministic duel from spawn, including the original cooldown rolls. */
public final class TradeBranches {
    private static void play(int seed, int side, int start, int impact, int until, String branch) {
        Duel d = DecisionAudit.prefix(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, start - 1);
        Duel.Fighter l = side > 0 ? d.right : d.left;
        Duel.Fighter h = side > 0 ? d.left : d.right;
        Pilot pilot = l.motion.pilot;
        int laser = l.hp, hammer = h.hp;
        double gap = DecisionAudit.gap(d);
        int route = -1;
        Pilot.Order forcedAttack = null;
        switch (branch) {
            case "live": break;
            case "hold": DefenseChecks.control(l, h, -1, 0).holdThrough = impact; break;
            case "BASIC": case "SPECIAL":
                forcedAttack = Pilot.Order.valueOf(branch);
                pilot.replayAttack = forcedAttack;
                break;
            default:
                route = Integer.parseInt(branch);
                DefenseChecks.control(l, h, start, route);
        }
        int atLaser = -1, atHammer = -1, lastLaser = -1, lastHammer = -1;
        int through = -1, firstLoss = -1, firstFire = -1, firstHit = -1, firstBreak = -1;
        int selected = -1;
        Pilot.Order choice = null;
        StringBuilder exchanges = new StringBuilder();
        while (d.endedAt < 0) {
            int a = l.hp, b = h.hp;
            DecisionAudit.next(d);
            int t = d.tick;
            if (t == start) {
                choice = pilot.order;
                if (pilot.defense != null && pilot.defense.evaluated == t) selected = pilot.defense.selected;
                if (route >= 0 && selected != route || forcedAttack != null && choice != forcedAttack) {
                    throw new IllegalArgumentException("Unavailable " + branch + " at " + start + " in " + seed);
                }
            }
            if (t == impact) {
                atLaser = l.hp;
                atHammer = h.hp;
            }
            if (t <= until) {
                lastLaser = l.hp;
                lastHammer = h.hp;
                through = t;
                if (firstLoss < 0 && l.hp < a) firstLoss = t;
                if (firstFire < 0 && l.kit.lastFired == t) firstFire = t;
                if (firstHit < 0 && h.hp < b) firstHit = t;
                if (firstBreak < 0 && l.interrupted == t) firstBreak = t;
                if (l.hp < a || h.hp < b) {
                    if (exchanges.length() > 0) exchanges.append('|');
                    exchanges.append(t).append(':').append(a - l.hp).append(':').append(b - h.hp);
                }
            }
        }
        System.out.printf(Locale.ROOT, "%d,%d,%d,%s,%d,%d,%.7f,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%s%n",
            seed, side, start, branch, laser, hammer, gap, choice, selected, impact, atLaser, atHammer, until,
            through, lastLaser, lastHammer, firstLoss, firstFire, firstHit, firstBreak, d.tick, l.hp, h.hp,
            l.stats.casts, exchanges);
    }

    public static void main(String[] args) {
        System.out.println("seed,side,start,branch,laser,hammer,gap,order,exit,impact,atLaser,atHammer,"
            + "until,through,lastLaser,lastHammer,firstLoss,firstFire,firstHit,firstBreak,end,finalLaser,"
            + "finalHammer,casts,exchanges");
        for (String arg : args) {
            String[] p = arg.split("/");
            int seed = Integer.parseInt(p[0]), side = Integer.parseInt(p[1]);
            int start = Integer.parseInt(p[2]), impact = Integer.parseInt(p[3]), until = Integer.parseInt(p[4]);
            if (Math.abs(side) != 1 || start < 0 || impact < start || until < impact) {
                throw new IllegalArgumentException(arg);
            }
            play(seed, side, start, impact, until, "live");
            for (int i = 5; i < p.length; i++) play(seed, side, start, impact, until, p[i]);
        }
    }
}
