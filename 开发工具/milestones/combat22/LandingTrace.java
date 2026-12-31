package cn.aivideo.machinearena;

import java.util.Locale;

import static cn.aivideo.machinearena.Machine.HAMMER;
import static cn.aivideo.machinearena.Machine.LASER;

/** Replays the first exit at a specified tick. The measured drive is logged only
 * after the tick, and is never supplied to either pilot. */
public final class LandingTrace {
    public static void main(String[] args) {
        System.out.println("seed,side,decision,exit,tick,actorX,actorZ,actorFaceX,actorFaceZ,"
            + "hammerX,hammerZ,driveX,driveZ,kickX,kickZ,forward,sideways,gap,room,margin,loss,"
            + "expected,edgeRisk,counter,expectedRoom,expectedGap");
        for (String arg : args) {
            String[] parts = arg.split("/");
            int seed = Integer.parseInt(parts[0]);
            int side = Integer.parseInt(parts[1]);
            int decision = Integer.parseInt(parts[2]);
            for (int i = 3; i < parts.length; i++) trace(seed, side, decision, Integer.parseInt(parts[i]));
        }
    }

    private static void trace(int seed, int side, int decision, int exit) {
        Duel d = DecisionAudit.prefix(side == 1 ? HAMMER : LASER, side == 1 ? LASER : HAMMER,
            seed, decision - 1);
        Duel.Fighter hammer = side == 1 ? d.left : d.right;
        Duel.Fighter laser = side == 1 ? d.right : d.left;
        int initial = laser.hp;
        Projectile target = hammer.shots.stream()
            .filter(p -> p.shape == AttackShape.SLAM && p.finished < 0).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No active warning for " + seed));
        DefensePlan plan = DefenseChecks.control(laser, hammer, decision, exit);
        Movement a = laser.motion, h = hammer.motion;
        int expected = -1;
        double edgeRisk = 0, counter = 0, expectedRoom = -1, expectedGap = -1;
        do {
            double forward = h.vx * h.faceX + h.vz * h.faceZ;
            double sideways = h.vz * h.faceX - h.vx * h.faceZ;
            double margin = AttackShape.distance(a, target.atX(target.duration), target.atZ(target.duration))
                - target.radius;
            System.out.printf(Locale.ROOT, "%d,%d,%d,%d,%d,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,"
                + "%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%d,%d,%.5f,%.5f,%.5f,%.5f%n",
                seed, side, decision, exit, d.tick, a.x, a.z, a.faceX, a.faceZ, h.x, h.z, h.vx, h.vz,
                h.kickX, h.kickZ, forward, sideways, DecisionAudit.gap(d), a.limit - Math.hypot(a.x, a.z),
                margin, initial - laser.hp, expected, edgeRisk, counter, expectedRoom, expectedGap);
            if (d.endedAt >= 0 || d.tick == target.fired + target.duration) break;
            DecisionAudit.next(d);
            if (d.tick == decision) {
                if (plan.evaluated != decision || plan.selected != exit) {
                    throw new AssertionError("Could not replay " + seed + " at " + decision + " with " + exit);
                }
                DefensePlan.Path path = plan.paths[exit];
                expected = path.direct;
                edgeRisk = path.edgeRisk;
                counter = path.counter;
                expectedRoom = path.room;
                expectedGap = path.gap;
            }
        } while (true);
    }
}
