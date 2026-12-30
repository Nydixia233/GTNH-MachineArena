package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.MachineEntity;

final class ArcEffects {
    private static final int PLASMA = 0xA893FF;
    private static final int CORONA = 0x6741E9;

    private static Vec3 electrode(MachineEntity actor, int index, double time) {
        return local(actor, -3 + index, 9.38 + Mechanism.electrodeShift(actor, index, time), index == 1 ? 2.56 : 4.56);
    }

    static void charge(MachineEntity actor, double time, double ready) {
        for (int i = 0; i < 3; i++) {
            Vec3 start = electrode(actor, i, time);
            flash(start, 0.53 + ready * 0.91, PLASMA, 0.96);
            bolt(start, electrode(actor, (i + 1) % 3, time), time, i * 19, 0.044, 0.42, 0.83, null);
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
                electrode(actor, i, time), attached);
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

    static void pulse(Vec3 start, Vec3 head, double time, double fade, boolean feedback) {
        spark(start, head, time, fade, feedback);
        Arsenal.begin(GL_ONE);
        Arsenal.FORK.flare(head, feedback ? 1.53 : 2.26, time * 0.21, 0xD4B5FF, 0.96 * fade);
        Arsenal.end();
    }

    static void strike(MachineEntity actor, Vec3 site, int phase, double age, double time, double radius) {
        double charge = smooth((age + 10) / 10);
        double tail = 1 - smooth((age - 2) / 9);
        double strength = phase == 3 ? 1.36 : 1;
        Vec3 cloud = site.addVector(0, 15 + phase * 1.1, 0);
        Vec3 core = site.addVector(0, 0.46, 0);
        double field = tail * charge;
        for (int i = 0; i < 7; i++) {
            double a = TAU * i / 7 + time * 0.035;
            Vec3 vapor = polar(cloud, a, 2.7 * strength, Math.sin(a * 2) * 0.59);
            sprite(MIST, vapor, 2.9 * strength, 1.52 * strength, 0.21 * i, 0x7B66CB, 0.30 * field);
        }
        ring(cloud, 2.2 * strength, 0.095, PLASMA, 0.83 * field);
        glow(cloud, 4.1 * strength, PLASMA, 0.45 * field);
        if (age < 0) {
            double warning = smooth((age + 10.8) / 3);
            ground(HALO, site, radius * 1.43, 0, CORONA, 0.48 * warning);
            ring(site, radius, 0.16, PLASMA, warning);
            ring(site, radius * (1 - charge), 0.095, LIGHT, 0.8 * warning);
            for (int i = 0; i < 3; i++) {
                double angle = i * TAU / 3 + charge * 0.68;
                band(site, radius + 0.35, 0.18, angle, 1.1, 0x9153FF, warning);
                Vec3 rim = polar(site, angle, radius, 0.18);
                bolt(rim, rim.addVector(0, 0.45 + charge * 2.15, 0), time, i + 19, 0.052, 0.38, warning, null);
            }
            stroke(core, cloud, 0.047, 0.019, PLASMA, 0.78 * charge);
            glow(cloud, 4.5, CORONA, charge * 0.48);
            Vec3 terminal = electrode(actor, phase - 1, time);
            bolt(terminal, cloud, time, phase * 101, 0.056, 1.03, charge * 0.84, point(0, 3.2, 0));
            flash(terminal, 1.24, PLASMA, charge);
            leakage(actor, time, 0.74 * charge);
            return;
        }
        if (tail < 0.01) return;
        double blast = 1 - smooth((age - 1.4) / 5.3);
        ground(CHAR, site, radius * 1.19, phase, 0x2A124B, 0.76 * tail);
        Arsenal.begin(GL_ONE);
        Arsenal.FORK.disc(site, radius * 1.25, phase, 0.47 + 0.53 * smooth(age / 2.8), WHITE, tail);
        Arsenal.FORK.flare(cloud, strength * 5.3, phase * 1.13, 0xCAA8FF, 0.87 * blast);
        Arsenal.end();
        if (blast > 0) {
            Vec3 terminal = electrode(actor, phase - 1, time);
            Vec3 channel = along(cloud, core, 0.31);
            bolt(terminal, channel, time, phase * 131, 0.118 * strength, 1.04, blast, point(0, 3.41, 0));
            flash(terminal, 1.78, PLASMA, blast);
            stroke(channel, core, 0.46 * strength, 1.33 * strength, CORONA, 0.36 * blast);
            stroke(channel, core, 0.14 * strength, 0.29 * strength, 0xE2B9FF, 0.74 * blast);
            for (int i = 0; i < 10; i++) {
                double a = i * 2.4 + phase;
                Vec3 rim = polar(site, a, radius * (0.63 + 0.32 * random(74 + i)), 0.15);
                Vec3 tip = polar(rim, a, 0.82, strength * (1.24 + random(i + 44) * 3.91));
                bolt(rim, tip, time, 302 + i, 0.061, 0.86, blast, null);
                glow(rim, 1.18, PLASMA, blast);
            }
        }
        leakage(actor, time, blast);
        for (int i = 0; i < 3 && blast > 0; i++) {
            double angle = i * TAU / 3 + phase;
            Vec3 start = polar(cloud, angle, 1.5 * strength, 0);
            flash(start, 0.72, PLASMA, 0.86 * blast);
            Vec3 end = polar(core, angle, 0.43 * strength, 0);
            Vec3 bow = polar(point(0, 0, 0), angle, strength * 1.2, 0);
            bolt(start, end, time, phase * 79 + i * 19, (i == 0 ? 0.185 : 0.103) * strength,
                1.28 * strength, blast, bow);
        }
        corona(core, time, phase, radius * 0.7, tail);
        ring(site, radius * (0.36 + 0.95 * smooth(age / 9)), 0.26 * tail, PLASMA, tail);
        flash(core, 2.35 * strength, PLASMA, blast);
        ground(HALO, site, radius * 1.75, 0, CORONA, 0.77 * tail);
        sparks(core, PLASMA, phase == 3 ? 34 : 18, radius * 1.2, clamp(age / 11));
    }

    static void electricField(Vec3 site, double time, double radius, double fade) {
        Arsenal.begin(GL_ONE);
        Arsenal.FORK.disc(site, radius * 1.06, 3, 1, 0xDEB2FF, fade * (0.72 + 0.17 * Math.cos(time * 0.84)));
        Arsenal.end();
        for (int i = 0; i < 6; i++) {
            double angle = i * TAU / 6 + time * 0.045;
            Vec3 arc = polar(site, angle, radius, 0.36);
            Vec3 next = polar(site, angle + TAU / 6, radius, 0.36);
            bolt(arc, next, time, 21 + i * 7, 0.077, 0.46, fade, null);
            bolt(arc, site, time, 62 + i * 13, 0.047, 0.75, fade * 0.68, null);
            glow(arc, 1.45, PLASMA, 0.63 * fade);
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
        bolt(electrode(actor, 2, time), frame, time, 46, 0.064, 1.32, power * 0.79, point(0, 1.76, 0));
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

    static void bolt(Vec3 a, Vec3 b, double time, int seed, double width, double spread,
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
