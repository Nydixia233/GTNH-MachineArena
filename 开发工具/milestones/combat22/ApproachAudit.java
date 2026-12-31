package cn.aivideo.machinearena;

import java.util.Locale;
import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.HAMMER;
import static cn.aivideo.machinearena.Machine.LASER;

/** One row per opening, including failures. Observe before the range series starts at tick 60. */
public final class ApproachAudit implements LaserPlan.Review {
    private final Duel duel;
    private final Duel.Fighter laser, hammer;
    private final LaserPlan plan;
    private int plus, minus, blocked;
    private int warning = -1, planned = -1, moved = -1, near = -1, firstHit = -1, farAgain = -1;
    private int firstLoss, farRun, initialLane;
    private double eta, before, dx, dz, sideTravel, room, atMove;
    private String exits = "-1,-1,-1";
    private boolean initial = true;

    private ApproachAudit(Duel duel) {
        this.duel = duel;
        this.laser = duel.left.kind == LASER ? duel.left : duel.right;
        this.hammer = laser == duel.left ? duel.right : duel.left;
        this.plan = laser.motion.pilot.laser;
        plan.review = this;
    }

    @Override
    public void route(double x, double z, double range, double exit, double fire, double center,
                      double flow, double score) {
        if (score < 0) blocked++;
        else if (z > 0.05) plus++;
        else if (z < -0.05) minus++;
    }

    private void observe() {
        Movement body = laser.motion;
        double gap = DecisionAudit.gap(duel);
        double x = body.x, z = body.z;
        boolean driven = body.dodge == 0 && Math.hypot(body.kickX, body.kickZ) < 1e-6;
        plus = minus = blocked = 0;
        DecisionAudit.next(duel);
        int tick = duel.tick;
        if (tick < 0) return;
        double after = DecisionAudit.gap(duel);
        if (warning < 0 && plan.mode == LaserPlan.Mode.WITHDRAW) {
            warning = tick;
            eta = plan.contact;
        }
        // The initial approach is along world X. Count only deliberate diagonal routes,
        // not a late bounce off the hammer or displacement after the first hit.
        if (near < 0 && after <= 3.6) near = tick;
        if (firstHit < 0 && laser.hp < LASER.health) {
            firstHit = tick;
            firstLoss = LASER.health - laser.hp;
        }
        boolean diagonal = near < 0 && firstHit < 0 && plan.mode == LaserPlan.Mode.WITHDRAW
            && plan.dx * hammer.direction > 0.05 && Math.abs(plan.dz) > 0.05;
        if (planned < 0 && diagonal) {
            planned = tick;
            before = gap;
            dx = plan.dx;
            dz = plan.dz;
            exits = minus + "," + plus + "," + blocked;
        }
        if (moved < 0 && diagonal && driven && body.dodge == 0 && plan.dz * dz > 0
                && (body.x - x) * plan.dx > 0 && (body.z - z) * plan.dz > 0) {
            moved = tick;
            atMove = after;
            room = body.limit - Math.hypot(body.x, body.z);
        }
        if (initial && after < 8) initial = false;
        if (initial) initialLane++;
        if (near < 0) sideTravel = Math.max(sideTravel, Math.abs(body.z));
        if (near >= 0) {
            farRun = after >= 8 ? farRun + 1 : 0;
            if (farRun == 4 && farAgain < 0) farAgain = tick - 3;
        }
    }

    private String play(int seed) {
        while (duel.tick < 120 && duel.endedAt < 0) observe();
        return String.format(Locale.ROOT, "%d,%d,%d,%.3f,%d,%.3f,%.3f,%.3f,%s,%d,%.3f,%.3f,%d,%d,%.3f,%d,%d,%d",
            seed, hammer.direction, warning, eta, planned, before, dx, dz, exits, moved, atMove, room,
            initialLane, near, sideTravel, firstHit, firstLoss, farAgain);
    }

    private static void control(int hazard, boolean spent, boolean charged, boolean mirror, boolean ready) {
        Duel d = TacticalChecks.approach(hazard, spent, charged, mirror, ready);
        Movement m = d.right.motion;
        int cooldown = m.evadeIn, dash = -1, landed = -1;
        ApproachAudit audit = new ApproachAudit(d);
        for (int tick = 0; tick <= 20; tick++) {
            audit.observe();
            LaserPlan plan = audit.plan;
            if (dash < 0 && m.dodge > 0) dash = tick;
            if (dash >= 0 && landed < 0 && m.dodge == 0) landed = tick;
            if (tick == 0 || tick == 6 || tick == 20 || tick == dash || tick == landed || tick == audit.firstHit) {
                System.out.printf(Locale.ROOT,
                    "%d,%b,%b,%b,%d,%d,%s,%.3f,%d,%d,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%d,%d,%d,%d,%d,%.3f%n",
                    hazard, spent, charged, mirror, cooldown, tick, plan.mode, plan.contact,
                    audit.minus, audit.plus, audit.blocked, plan.dx, plan.dz, m.x, m.z, DecisionAudit.gap(d),
                    d.right.hp, dash, landed, audit.firstHit, audit.firstLoss, m.limit - Math.hypot(m.x, m.z));
            }
        }
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            System.out.println("hazard,recent,charged,mirror,cooldown,tick,mode,eta,minus,plus,blocked,dx,dz,x,z,"
                + "gap,hp,dash,landed,firstHit,firstLoss,room");
            control(0, false, false, false, false);
            control(0, true, false, false, false);
            for (boolean mirror : new boolean[] { false, true }) {
                control(0, false, true, mirror, false);
                for (int sign : new int[] { -1, 1 }) {
                    control(4 * sign, false, true, mirror, false);
                    control(5 * sign, false, true, mirror, false);
                    control(5 * sign, false, true, mirror, true);
                }
            }
            return;
        }
        System.out.println("seed,side,warning,eta,plan,gap,dx,dz,minus,plus,blocked,move,atMove,room,"
            + "lane,near,sideTravel,firstHit,firstLoss,farAgain");
        IntStream.range(0, Integer.parseInt(args[0]) * 2).parallel().mapToObj(i -> {
            Duel d = i % 2 == 0 ? new Duel(HAMMER, LASER, i / 2, Rules.REWORK)
                : new Duel(LASER, HAMMER, i / 2, Rules.REWORK);
            return new ApproachAudit(d).play(i / 2);
        }).forEachOrdered(System.out::println);
    }
}
