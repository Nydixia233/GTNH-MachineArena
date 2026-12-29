package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.MachineEntity;

final class ArcEffects {
    private static final int PLASMA = 0xA893FF;
    private static final int CORONA = 0x6741E9;

    private static Vec3 electrode(MachineEntity actor, int index) {
        return local(actor, -3 + index, 9.38, index == 1 ? 2.56 : 4.56);
    }

    static void charge(MachineEntity actor, double time, double ready) {
        for (int i = 0; i < 3; i++) {
            Vec3 start = electrode(actor, i);
            flash(start, 0.53 + ready * 0.91, PLASMA, 0.96);
            bolt(start, electrode(actor, (i + 1) % 3), time, i * 19, 0.044, 0.42, 0.83, null);
        }
        if (ready > 0.53) leakage(actor, time, smooth((ready - 0.53) / 0.47));
    }

    static void spark(Vec3 start, Vec3 head, double time, double alpha, boolean feedback) {
        double size = feedback ? 0.74 : 1;
        bolt(start, head, time, 313, 0.13 * size, 0.78, alpha, null);
        bolt(start, head, time, 781, 0.059 * size, 1.22, alpha * 0.8, null);
        glow(head, 2.4 * size, CORONA, alpha);
        flash(head, 0.94 * size, PLASMA, alpha);
        for (int i = 0; i < 5; i++) {
            Vec3 edge = polar(head, i * TAU / 5 + time * 0.51, 0.92 * size, Math.sin(time + i) * 0.43);
            bolt(head, edge, time, 13 * i, 0.063 * size, 0.45, alpha, null);
        }
    }

    static void discharge(MachineEntity actor, Vec3 origin, Vec3 head, Vec3 side, double age,
                          double time, double alpha) {
        double attached = 1 - smooth((age - 2) / 6);
        if (attached > 0) leakage(actor, time, alpha * attached);
        for (int i = 0; i < 3; i++) {
            double phase = i * TAU / 3 + age * 0.22;
            double offset = Math.cos(phase);
            double rise = Math.sin(phase);
            Vec3 start = along(origin.addVector(side.xCoord * offset, rise, side.zCoord * offset),
                electrode(actor, i), attached);
            Vec3 target = head.addVector(side.xCoord * offset * 0.81, rise * 0.81, side.zCoord * offset * 0.81);
            Vec3 bow = point(side.xCoord * offset * 2.8, 1.29 + rise * 2.35, side.zCoord * offset * 2.8);
            double pulse = (0.86 + 0.14 * Math.cos(age * 1.21 - i * 0.88)) * alpha;
            bolt(start, target, time, 219 * i + 37, 0.145, 1.13, pulse, bow);
            corona(target, time, i, 1.58, pulse);
            if (attached > 0) corona(start, time, i + 3, 1.34, pulse * attached);
            blend(GL_ONE);
            glow(start, 2.1, CORONA, pulse * 0.64);
            flash(start, 1.02, 0xA88AFF, pulse * 0.81);
            glow(target, 3.34, CORONA, pulse * 0.42);
            flash(target, 1.41, 0xBD98FF, pulse * 0.77);
            blend(GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    private static void leakage(MachineEntity actor, double time, double power) {
        int near = -actor.value(MachineEntity.SIDE);
        for (int i = 0; i < 6; i++) {
            double angle = (i - 2.5) * Math.PI / 6;
            double x = -2 + near * 6.57 * Math.cos(angle), z = 3 + 6.57 * Math.sin(angle);
            Vec3 top = local(actor, x, 4.61 + random(i + 15), z);
            Vec3 joint = local(actor, x + near * 0.31, 2.59, z - 0.42);
            Vec3 bottom = local(actor, x + near * 0.58, 0.19, z + 0.42);
            double alpha = power * (0.67 + 0.26 * Math.sin(i * 2.4 + time * 0.62));
            bolt(top, joint, time, 164 + i, 0.047, 0.61, alpha, null);
            bolt(joint, bottom, time, 83 + i, 0.044, 0.65, alpha, null);
            glow(joint, 1.04, 0xA97BFF, alpha);
            glow(bottom, 1.53, PLASMA, alpha);
        }
        Vec3 frame = local(actor, 6, 8.19, -3.4);
        bolt(electrode(actor, 2), frame, time, 46, 0.064, 1.32, power * 0.79, point(0, 1.76, 0));
        bolt(frame, local(actor, 7.41, 0.66, -2.54), time, 81, 0.042, 0.76, power * 0.86, null);
    }

    private static void corona(Vec3 center, double time, int group, double radius, double alpha) {
        for (int i = 0; i < 8; i++) {
            int seed = group * 63 + i;
            double angle = i * 2.4 + group;
            double r = (0.48 + 1.07 * random(seed + 47)) * radius;
            Vec3 tip = polar(center, angle, r, r * (random(seed + 6) * 2.64 - 1.11));
            bolt(center, tip, time, seed, 0.042, 0.53, 0.89 * alpha, null);
        }
    }

    // Fractal offsets live in world space. Interpolate successive shapes instead of re-rolling every frame.
    private static double field(int seed, double x) {
        int i = (int) Math.floor(x);
        return mix(random(seed + i), random(seed + i + 1), x - i) * 2 - 1;
    }

    private static double noise(int seed, double t, double time) {
        double base = t * 5 + time * 0.27;
        return field(seed, base) + 0.47 * field(seed + 240, t * 13 - time * 0.34)
            + 0.25 * field(seed + 519, t * 31 + time * 0.56) + 0.093 * field(seed + 800, t * 81 - time * 0.59);
    }

    private static void bolt(Vec3 a, Vec3 b, double time, int seed, double width, double spread,
                             double alpha, Vec3 bow) {
        if (alpha <= 0.01 || width <= 0) return;
        Vec3 prior = a;
        boolean branched = bow != null;
        int n = branched ? 61 : (int) Math.min(20, 6 + a.distanceTo(b) * 2.4);
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n;
            double arc = Math.sin(t * Math.PI);
            double scale = spread * arc;
            Vec3 p = along(a, b, t).addVector(scale * noise(seed, t, time),
                scale * 0.71 * noise(seed + 93, t, time), scale * noise(seed + 182, t, time));
            if (branched) {
                double lift = 1.68 * (1 - t) * (1 - t);
                p = p.addVector(arc * bow.xCoord, arc * (bow.yCoord + lift), arc * bow.zCoord);
            }
            double w = width * (0.81 + 0.38 * random(seed + i));
            if (!branched) w *= (1 - 0.78 * t);
            beam(prior, p, w, PLASMA, alpha);
            if (branched) {
                glow(p, w * 9.16, CORONA, 0.19 * alpha);
                stroke(prior, p, w * 0.63, w * 0.63, WHITE, alpha);
                if (i % 10 == 4 && i < n - 3) {
                    int branch = seed * 31 + i;
                    double angle = branch * 2.4;
                    Vec3 tip = polar(along(p, b, 0.18), angle, spread * 1.83,
                        (random(branch) - 0.5) * spread * 3.2);
                    bolt(p, tip, time, branch, w * 0.44, spread * 0.48, alpha * 0.96, null);
                }
            }
            prior = p;
        }
    }
}
