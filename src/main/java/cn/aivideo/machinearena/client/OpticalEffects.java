package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;

final class OpticalEffects {
    private static final int RUBY = 0xFF2248;
    private static final int HOT = 0xFFA153;

    private OpticalEffects() {}

    static void windup(MachineEntity actor, double ready, double time) {
        Vec3 lens = local(actor, 0, 2.06, 2.63);
        Vec3 side = local(actor, 1, 0, 0);
        Vec3 focus = local(actor, 0, 2.06, 5.38 - 1.65 * ready);
        double radius = 2.49 - 1.42 * smooth(ready);
        aperture(lens, side, radius, time * 0.078, ready);
        aperture(focus, side, radius * 0.53, -time * 0.12, ready);
        for (int i = 0; i < 4; i++) {
            double a = i * TAU / 4 + time * 0.078;
            Vec3 edge = radial(lens, side, a, radius);
            Vec3 diode = local(actor, i % 2 == 0 ? -1.7 : 1.7, i < 2 ? 0.76 : 3.48, 2.58);
            stroke(diode, edge, 0.05, 0.033, RUBY, 0.86 * ready);
            beam(edge, focus, 0.028 + 0.043 * ready, RUBY, 0.83 * ready);
            glow(edge, 0.62, RUBY, ready);
        }
        flash(focus, 0.52 + 1.1 * ready, RUBY, ready);
    }

    private static Vec3 radial(Vec3 center, Vec3 side, double a, double radius) {
        return offset(center, scaled(side, Math.cos(a) * radius)).addVector(0, Math.sin(a) * radius, 0);
    }

    private static void aperture(Vec3 center, Vec3 side, double radius, double phase, double alpha) {
        if (alpha < 0.01) return;
        Vec3 across = radial(point(0, 0, 0), side, phase, radius * 1.53);
        Vec3 up = radial(point(0, 0, 0), side, phase + Math.PI / 2, radius * 1.53);
        Vec3 left = offset(center, scaled(across, -1)), right = offset(center, across);
        Arsenal.contacts(GL_ONE);
        Arsenal.LENS.panel(offset(left, up), offset(left, scaled(up, -1)), offset(right, up),
            offset(right, scaled(up, -1)), 0, 1, WHITE, alpha);
        Arsenal.end();
        for (int i = 0; i < 4; i++) {
            double a = phase + i * TAU / 4;
            stroke(radial(center, side, a, radius * 0.76), radial(center, side, a, radius * 1.14),
                0.051, 0.026, LIGHT, 0.67 * alpha);
        }
    }

    static void laser(MachineEntity actor, Vec3 start, Vec3 end, Vec3 side, Projectile shot, double age, double time) {
        boolean ultimate = shot.shape == AttackShape.ETCH;
        double after = age - shot.duration;
        double fade = 1 - smooth(after / (ultimate ? 11 : 4));
        if (fade <= 0) return;
        Vec3 root = start.addVector(0, 1.95, 0), tip = end.addVector(0, 1.95, 0);
        if (after < 0) {
            double power = smooth(age / shot.duration);
            if (shot.focused()) {
                Vec3 lens = local(actor, 0, 2.06, 2.63);
                beam(lens, root, 0.068, RUBY, 0.68);
                stroke(root, tip, 0.115, 0.079, RUBY, 0.88);
                aperture(root, side, 1.36 - 0.77 * power, time * 0.16, 0.83);
                for (int i = 1; i <= 3; i++) {
                    Vec3 pulse = along(root, tip, (i + power) * 0.235);
                    glow(pulse, 0.65, HOT, 0.85);
                }
            }
            for (int i = -1; i <= 1; i += 2) {
                Vec3 edge = scaled(side, i * shot.radius);
                stroke(offset(start, edge), offset(end, edge), 0.046, 0.046, RUBY, 0.74 * power);
            }
            stroke(root, tip, ultimate ? 0.039 : 0.019, 0.027, 0xFF92AD, 0.89);
            if (ultimate) {
                Vec3 lens = local(actor, 0, 2.06, 2.63);
                beam(lens, root, 0.086, RUBY, power);
                aperture(along(root, tip, 0.34 - 0.21 * power), side, shot.radius, time * 0.21, power);
                flash(root, 1.31, RUBY, power);
            }
            return;
        }
        double pulse = 1 - smooth(after / (ultimate ? 6.7 : 3.6));
        double width = (ultimate ? 0.36 : shot.focused() ? 0.23 : 0.096) * (0.32 * fade + 0.68 * pulse);
        Vec3 shoulder = along(root, tip, 0.85);
        Vec3 normal = screenNormal(root, tip);
        // Keep the white core narrow. Taper the outer sheath as the beam meets the arena rail.
        stroke(root, shoulder, width * 1.78, width * 1.19, 0xD50932, 0.53 * fade);
        stroke(shoulder, tip, width * 1.19, 0, 0xD50932, 0.53 * fade);
        stroke(root, shoulder, width * 0.55, width * 0.39, WHITE, fade);
        stroke(shoulder, tip, width * 0.39, 0, WHITE, fade);
        Arsenal.begin(GL_ONE);
        Arsenal.RAY.ribbon(root, tip, normal, width * 9.1, 0.049, 0.985, WHITE, fade);
        Arsenal.RAY.ribbon(start, end, side, shot.radius * 1.36, 0.065, 0.982, 0xFF7048, 0.72 * fade);
        if (ultimate) {
            Arsenal.RAY.ribbon(root, tip, side, width * 6.7, 0.052, 0.984, 0xFF624E, pulse);
        }
        Arsenal.end();
        flash(root, ultimate ? 2.4 : 0.68, RUBY, fade);
        glow(tip, ultimate ? 1.76 : 0.68, RUBY, pulse);
        if (!ultimate) return;

        for (int i = 1; i <= 3; i++) {
            double p = 0.083 * i + 0.106 * after;
            if (p < 1) aperture(along(root, tip, p), side, 2.46 - 0.97 * p, time * 0.27, pulse);
        }
        for (int i = -1; i <= 1; i += 2) {
            Vec3 edge = scaled(side, i * shot.radius);
            Vec3 lead = offset(root, edge);
            Vec3 tail = offset(shoulder, scaled(edge, 0.78));
            stroke(lead, tail, 0.054, 0.031, 0xFFA46C, pulse);
            stroke(tail, tip, 0.031, 0, 0xFFA46C, pulse);
        }
        // The kerf remains on the original shot line even as both machines walk away.
        stroke(start, end, 0.49, 0.027, 0x2F1723, 0.79 * fade);
        stroke(start, end, 0.17, 0.023, HOT, fade);
        for (int i = 0; i < 27; i++) {
            double p = (i + 0.5) / 27;
            double t = clamp((after - 1.45 * p) / 8.5);
            Vec3 at = along(start, end, p);
            Vec3 lift = scaled(side, (random(i) - 0.5) * 5.1 * t);
            Vec3 ember = offset(at, lift).addVector(0, t * (1 - t) * (3.4 + random(83 + i) * 8), 0);
            stroke(along(at, ember, 0.41 + 0.47 * t), ember, 0.012, 0.074, HOT, (1 - t) * fade);
            glow(at, 1.14, 0xFF4227, 0.61 * fade);
        }
    }

    static void etch(Vec3 at, Vec3 side, double age) {
        double energy = 1 - smooth(age / 9);
        double radius = 3.6 + 4.1 * (1 - Math.pow(1 - age / 9, 3));
        Arsenal.contacts(GL_ONE);
        Arsenal.MELT.flare(at, radius, 0.43, WHITE, energy);
        Arsenal.end();
        for (int i = 0; i < 3; i++) {
            double angle = i * TAU / 3 + age * 0.14;
            Vec3 start = radial(at, side, angle, 0.53 + 0.28 * age);
            Vec3 end = radial(at, side, angle + 0.19, 3.96 + 0.28 * age);
            stroke(start, end, 0.22 * energy, 0, HOT, energy);
            stroke(start, end, 0.083 * energy, 0, LIGHT, energy);
        }
        flash(at, 2.12, RUBY, energy);
        sparks(at, HOT, 37, 5.1, age / 9);
    }
}
