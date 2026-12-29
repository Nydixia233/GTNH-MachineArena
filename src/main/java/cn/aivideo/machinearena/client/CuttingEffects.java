package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.MachineEntity;

final class CuttingEffects {
    private static final int GREEN = 0x7AFF44;

    private static Vec3 blade(MachineEntity actor) {
        return local(actor, 0.5, 1.11, 1.58);
    }

    static void spin(MachineEntity actor, double time, double alpha) {
        Vec3 hub = blade(actor);
        blend(GL_ONE);
        glow(hub, 2.74, 0x44FA36, 0.32 * alpha);
        for (int i = 0; i < 3; i++) {
            Vec3 previous = null;
            for (int j = 0; j <= 22; j++) {
                double angle = 0.06 + j * 0.138;
                double r = 0.62 + i * 0.33;
                Vec3 p = offset(hub, local(actor, r * Math.cos(angle), r * Math.sin(angle), 0.013));
                if (previous != null) {
                    double tooth = Math.sin(time * 1.35 - angle * 9 + i * 1.5);
                    stroke(previous, p, 0.047, 0.047, 0x4FFB35, (0.62 + 0.32 * tooth) * alpha);
                    if (i == 2 && tooth > 0) {
                        Vec3 tip = offset(hub, local(actor, 1.59 * Math.cos(angle - 0.13),
                            1.59 * Math.sin(angle - 0.13), 0.03));
                        stroke(p, tip, 0.079, 0, GREEN, alpha);
                    }
                }
                previous = p;
            }
        }
        blend(GL_ONE_MINUS_SRC_ALPHA);
    }

    static void wave(Vec3 head, Vec3 axis, Vec3 side, int part, double age, double alpha) {
        double tilt = part == 0 ? 0.3 * Math.sin(age * 0.61) : (part - 2) * 0.76;
        double size = part == 0 ? 1.36 : 2.45;
        double depth = part == 0 ? 1.03 : 2.44;
        Vec3 across = scaled(side, Math.cos(tilt) * size).addVector(0, Math.sin(tilt) * size, 0);
        Vec3 last = null, lastTail = null;
        double lastPower = 0;
        for (int i = 0; i <= 24; i++) {
            double t = i / 12.0 - 1;
            double power = (1 - t * t) * alpha;
            Vec3 edge = offset(offset(head, scaled(across, t)), scaled(axis, -t * t * depth));
            Vec3 tail = offset(edge, scaled(axis, -depth * (0.32 + power * 0.51)));
            if (i > 0) {
                ribbon(SLASH, last, lastTail, edge, tail, (i - 1) / 24.0, i / 24.0, WHITE, lastPower, power);
                beam(last, edge, 0.067 + 0.068 * size * power, GREEN, 0.96 * alpha);
                stroke(lastTail, tail, 0.035, 0.035, 0x9EFF84, power * 0.8);
            }
            last = edge;
            lastTail = tail;
            lastPower = power;
        }
        glow(head, size * 1.51, 0x4FFB35, 0.63 * alpha);
        if (part > 0) flash(head, 0.89, GREEN, 0.92 * alpha);
    }

    static void impact(MachineEntity actor, Vec3 target, Vec3 side, int part, double age) {
        double fade = 1 - smooth((age - 2) / 9);
        double slope = part > 0 ? (part - 2) * 1.64 : 0.68;
        Vec3 cut = scaled(side, slope).addVector(0, 1.72, 0);
        Vec3 top = offset(target, cut), foot = offset(target, scaled(cut, -1));
        beam(top, foot, 0.14 * fade, 0xFF5C14, fade);
        blend(GL_ONE);
        glow(target, 3.48, 0xFF6008, fade * 0.52);
        flash(target, 1.23, 0xFF9A20, fade * 0.83);
        beam(top, foot, 0.068 * fade, 0xFFBD27, fade);
        blend(GL_ONE_MINUS_SRC_ALPHA);
        if (part > 0) shavings(actor, target, part, age);
    }

    private static void shavings(MachineEntity actor, Vec3 contact, int index, double age) {
        for (int i = 0; i < 54; i++) {
            int seed = index * 127 + i;
            double p = (age - random(seed) * 1.61) / (6.2 + random(seed + 12) * 8.3);
            if (p <= 0 || p >= 1) continue;
            double k = p * (2 - p);
            double length = 1.31 + random(seed + 18) * 4.68;
            double turn = (random(seed + 43) - 0.43) * 3.65;
            double z = -Math.cos(turn) * length;
            double y = Math.sin(turn) * length;
            double x = -actor.value(SIDE) * (0.86 + 1.95 * random(seed + 27) + Math.abs(z) * 0.61);
            Vec3 head = offset(contact, local(actor, x * k, y * k - 2.74 * p * p, z * k));
            if (head.yCoord < 0.07) continue;
            Vec3 tail = offset(head, local(actor, -x * 0.22 * (1 - p), -y * 0.22 * (1 - p) + 0.52 * p,
                -z * 0.22 * (1 - p)));
            double width = 0.021 + random(seed + 26) * 0.045;
            if (i % 5 == 0) {
                fleck(head, 2.61 * width, turn + p * 5, 0x44291B, 1 - p * p);
                fleck(head, 1.52 * width, turn + p * 5, 0xFF7826, 1 - p);
            } else {
                glow(head, width * 8, 0xFF5C0B, 1 - p);
                stroke(head, tail, width, 0, 0xFF7F18, 1 - p * p);
                stroke(head, tail, width * 0.46, 0, 0xFFE783, 1 - p * p);
            }
        }
    }
}
