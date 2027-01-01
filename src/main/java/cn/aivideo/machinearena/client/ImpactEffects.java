package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Rules;

final class ImpactEffects {
    private static final int GOLD = 0xFFAB32;
    private static final int HOT = 0xFFF9B2;

    static void windup(Vec3 floor, double ready, double time) {
        double power = smooth(ready);
        coils(time, 1.15 * (1 - ready), 0.35 + power * 0.65);
        glow(point(0, 3.2, 0), 2.45, GOLD, 0.25 + 0.52 * power);
        for (int i = 0; i < 21; i++) {
            double angle = i * 2.4;
            double height = (ready * 5 + random(i) * 3) % 3;
            Vec3 head = polar(floor, angle, 1.8 + random(i + 4), height);
            stroke(head, head.addVector(0, -height * 0.68, 0), 0.028, 0, GOLD, 0.93 - height * 0.22);
        }
    }

    private static void coils(double time, double lift, double alpha) {
        if (alpha <= 0) return;
        for (int i = 0; i < 2; i++) {
            double r = i == 0 ? 1.37 : 2.76;
            Vec3 center = point(0, 3.5 + lift + i * 0.73, 0);
            ring(center, r + 0.104, 0.26, GOLD, alpha * 0.52);
            ring(center, r, 0.088, HOT, alpha);
            for (int j = 0; j < 3; j++) {
                double a = time * 0.33 + i * 1.45 + j * TAU / 3;
                band(center, r + 0.045, 0.11, a, 0.42, LIGHT, alpha);
                glow(polar(center, a, r, 0), 0.46, GOLD, alpha);
            }
        }
        for (int i = 0; i < 8; i++) {
            double a = time * 0.19 + i * TAU / 8;
            Vec3 rim = polar(point(0, 4.22 + lift, 0), a, 1.44, 0);
            Vec3 tip = polar(point(0, 2.18, 0), a + 0.31, 0.4, 0);
            stroke(rim, tip, 0.029, 0.007, HOT, alpha * 0.86);
        }
    }

    static void warning(Vec3 base, double t, double radius) {
        double alpha = smooth(t * 6);
        ring(base, radius, radius, 0xFF451F, (0.10 + t * 0.13) * alpha);
        ring(base, radius, 0.12, 0xFF602A, 0.95 * alpha);
        ring(base, radius * (1 - t), 0.17, 0xFFCE6B, alpha);
        for (int i = 0; i < 8; i++) {
            double theta = i * TAU / 8;
            band(base, radius + 0.14, 0.28, theta - 0.22, 0.44, 0xFFB63F, alpha);
            stroke(polar(base, theta, radius - 0.7, 0), polar(base, theta, radius + 0.46, 0),
                0.075, 0.075, HOT, alpha);
        }
    }

    static void falling(Vec3 base, Vec3 head, double t, double time) {
        warning(base, t, Machine.Skill.SLAM.radius);
        Vec3 foot = point(head.xCoord, base.yCoord, head.zCoord);
        ground(HALO, foot, 3.5, 0, 0xFF7822, 0.58);
        ring(foot, 1.24, 0.064, 0xFFAD50, 0.7);
        // A heavy, rotating octagonal ram. Its ground shadow is the projection of the actual arc.
        double phase = time * 0.17;
        for (int i = 0; i < 8; i++) {
            double a = phase + TAU * i / 8;
            double b = a + TAU / 8;
            Vec3 l = polar(head, a, 1.29, -0.5), r = polar(head, b, 1.29, -0.5);
            Vec3 u = polar(head, a, 1.12, 1.37), v = polar(head, b, 1.12, 1.37);
            color(i % 2 == 0 ? 0xA45424 : 0x552D23, 1);
            vertex(l); vertex(r); vertex(v);
            vertex(v); vertex(u); vertex(l);
            color(i % 2 == 0 ? 0xFED77F : 0xFF9A30, 1);
            vertex(u); vertex(v); vertex(head.addVector(0, 1.38, 0));
            beam(l, r, 0.094, 0xFF8A1C, 1);
            stroke(u, l, 0.056, 0.056, 0xFFF3AC, 1);
        }
        ring(head, 1.83, 0.16, GOLD, 0.95);
        ring(head.addVector(0, 0.96, 0), 1.58, 0.092, HOT, 0.91);
        glow(head, 3.7, 0xFF8936, 0.41);
        flash(head.addVector(0, 1.49, 0), 1.02, GOLD, 0.97);
    }

    static void slam(Vec3 base, double age, boolean hit) {
        double heat = 1 - smooth((age - 7) / 20);
        double blast = 1 - smooth((age - 4.5) / 9);
        double wave = clamp(age / 16);
        double radius = 1.05 + 8.65 * (1 - (1 - wave) * (1 - wave));
        Vec3 anvil = base.addVector(0, 1.57, 0);
        ground(MAGMA, base, 7.86, 0.12, 0xFFF2ED, heat * smooth((age + 0.5) / 4));
        ground(HALO, base, 5.3, 0, 0xFF7009, 0.64 * blast);
        if (wave < 1) {
            double fade = 1 - smooth((wave - 0.46) / 0.54);
            shockwave(base, radius, fade);
            for (int i = 0; i < 31; i++) {
                double angle = i * 2.4;
                Vec3 puff = polar(base, angle, radius * (0.63 + 0.32 * random(i)), 0.42 + random(i + 8) * 1.28);
                sprite(MIST, puff, 1.8, 0.78 + wave, angle, 0xD6B6A0, 0.24 * fade);
            }
        }
        if (blast > 0) {
            // Even a miss leaves a crater and a spray of molten material at the locked point.
            for (int i = 0; i < 31; i++) {
                double angle = i * 2.4;
                double travel = 0.38 + 0.62 * smooth((age + random(i) * 2) / 7);
                double height = (1.21 + 4.88 * random(i + 11)) * travel;
                double spread = (2.36 + 3.65 * random(i + 23)) * travel;
                Vec3 tip = polar(anvil, angle, spread, height);
                Vec3 start = along(anvil, tip, 0.44 * smooth(age / 11));
                double width = (0.04 + random(i + 14) * 0.24) * blast;
                stroke(start, tip, width, 0, i % 2 == 0 ? 0xEF380B : GOLD, 0.78 * blast);
                stroke(start, along(start, tip, 0.68), width * 0.49, 0, HOT, 0.79 * blast);
            }
            blend(GL_ONE);
            shockwave(base, radius, 0.39 * blast);
            glow(anvil, 4.12, 0xFF6712, 0.83 * blast);
            flash(anvil, 1.63, GOLD, 0.88 * blast);
            glow(anvil.addVector(0, 0.3, 0), 2.26, 0xFFF59A, 0.82 * blast);
            for (int i = 0; i < 8; i++) {
                Vec3 contact = polar(anvil, i * TAU / 8, 1.07, 0.11);
                glow(contact, 1.32, 0xFF841B, blast * 0.69);
            }
            if (hit) flash(anvil, 1.37, GOLD, blast * 0.64);
            blend(GL_ONE_MINUS_SRC_ALPHA);
        }
        if (hit) sparks(anvil, 0xFFBE36, 22, 3.6, age / 12);
        embers(anvil, age, 81, 6.7);
    }

    private static void shockwave(Vec3 base, double radius, double fade) {
        for (int i = 0; i < 5; i++) {
            ring(base, radius + 0.132 * i, 0.21 + 0.264 * i, GOLD, fade * (0.239 - 0.043 * i));
        }
        ring(base, radius, 0.077, 0xFFF1B6, fade * 0.87);
        ring(base, radius * 0.72, 0.064, 0xFF7836, fade * 0.53);
        for (int i = 0; i < 11; i++) {
            band(base, radius * 1.13, 0.073, i * 2.4, 0.34, GOLD, fade * 0.63);
        }
    }

    // The failure starts at the working part. These short fragments have no hit volume.
    private static void failure(MachineEntity actor, Vec3 base, double age, double radius) {
        double t = clamp(age / 18);
        double alpha = 1 - smooth((t - 0.52) / 0.48);
        int tint = actor.kind().color;
        switch (actor.kind()) {
            case HAMMER:
                Vec3 anvil = local(actor, 0, 5.1 - 4.5 * smooth(age / 6), 0);
                ring(anvil, 1.69, 0.34, 0xFFBA52, alpha);
                for (int i = 0; i < 6; i++) {
                    Vec3 pin = polar(anvil, i * TAU / 6, 1.6, 0.1);
                    stroke(pin, polar(pin, i * TAU / 6, t * 4.3, 2.3), 0.17, 0.074, LIGHT, alpha);
                }
                break;
            case LASER:
                for (int i = 0; i < 3; i++) {
                    double split = smooth((age - i * 2) / 9);
                    Vec3 lens = local(actor, 0, 1.6 + i * 1.13, 1);
                    for (int j = 0; j < 6; j++) {
                        double a = j * TAU / 6 + i * 0.42;
                        Vec3 glass = polar(lens, a, 0.68 + split * 5, split * (i - 0.55));
                        band(glass, 0.92, 0.16, a - 0.38, 0.76, tint, alpha);
                        stroke(glass, polar(glass, a, 1.23, 0.35), 0.11, 0, 0xFFE5E2, alpha);
                    }
                }
                break;
            case CUTTER:
                for (int side = -1; side <= 1; side += 2) {
                    Vec3 saw = local(actor, side * (3.2 + t * 5.2), Math.max(0.25, 2.3 - t * 2.6), 1.5);
                    ring(saw, 1.42, 0.20, tint, alpha);
                    for (int i = 0; i < 8; i++) {
                        double angle = i * TAU / 8 + side * age * 0.41;
                        stroke(polar(saw, angle, 1.4, 0), polar(saw, angle + 0.24, 1.91, 0),
                            0.24, 0.027, LIGHT, alpha);
                    }
                }
                break;
            case ARC:
                for (int i = 0; i < 3; i++) {
                    double collapse = smooth((age - i * 2) / 11);
                    Vec3 pole = local(actor, (i - 3) * (1 - collapse), 11 - 8 * collapse, 3.3 * (1 - collapse));
                    beam(pole, polar(base, i * TAU / 3, radius * 1.1, 0.5), 0.14, tint, alpha);
                    flash(pole, 2.4, 0xF8EDFF, alpha);
                }
                break;
            case MIXER:
                for (int i = 0; i < 18; i++) {
                    double a = i * 2.4 + t * 1.8;
                    Vec3 spray = polar(base, a, 2.5 + t * 5.2, 0.6 + (1 - t) * random(i) * 6);
                    stroke(spray, polar(spray, a + 1.6, 1.3, -0.5), 0.18, 0.02, tint, alpha);
                    fleck(spray, 0.18, a, LIGHT, alpha);
                }
                break;
            case CRYO:
                for (int i = 0; i < 14; i++) {
                    Vec3 chip = polar(base, i * 2.4, radius + 3.9 * t, 0.43 + random(i + 1) * 4 * (1 - t));
                    shard(chip, polar(chip, i * 2.4, 0.7, 1.33 - 1.6 * t), 0.41, alpha);
                    sprite(MIST, chip, 2 + t, 1.34, i, 0xB9EEFF, alpha * 0.41);
                }
                break;
            case WIRE:
                for (int i = 0; i < 5; i++) {
                    Vec3 from = base.addVector(0, 1.4 * (1 - t), 0);
                    for (int j = 1; j <= 7; j++) {
                        double step = j / 7.0;
                        Vec3 to = polar(base, i * 2.4 + 0.52 * Math.sin(step * 4 + t * 7),
                            step * (3.7 + 4.4 * t), (1 - t) * (1.45 + step * 2 * Math.sin(step * 6 + age)));
                        stroke(from, to, 0.097, 0.082, 0xDA8548, alpha);
                        from = to;
                    }
                    glow(from, 0.62, LIGHT, alpha);
                }
                break;
            case CENTRIFUGE:
                for (int i = 0; i < 10; i++) {
                    double a = i * TAU / 10;
                    Vec3 rim = polar(base, a, 2.13, Math.max(0.28, 4 - t * t * 5));
                    Vec3 piece = polar(rim, a + Math.PI / 2, t * 8.6, 0);
                    stroke(piece, polar(piece, a, 1.37, 0.21), 0.22, 0.12, tint, alpha);
                    stroke(piece, polar(piece, a - Math.PI / 2, 1.7, 0.09), 0.082, 0, LIGHT, alpha);
                }
                break;
        }
    }

    static void destruction(MachineEntity actor, double age, double radius, Vec3 base) {
        if (actor.rules() == Rules.REWORK && age >= 0 && age < 18) failure(actor, base, age, radius);
        double t = age - BattleEffects.BREAK_TICK;
        double reach = Math.min(7.5, 2.54 + radius * 0.82);
        Vec3 center = point(0, actor.height * 0.41, 0);
        if (t < 0) {
            double ignition = smooth(age / BattleEffects.BREAK_TICK);
            blend(GL_ONE);
            for (int i = 0; i < 12; i++) {
                double y = 0.7 + actor.height * random(i * 5) * 0.65;
                Vec3 seam = polar(base, i * 2.4, 0.78 * radius, y);
                glow(seam, 2 * ignition, GOLD, ignition * 0.8);
                stroke(seam, polar(seam, i * 2.4, ignition * 1.72, 0.51), 0.065, 0, HOT, ignition);
            }
            flash(BattleEffects.controller(actor), 1.88 * ignition, 0xFF6E12, ignition * 0.86);
            blend(GL_ONE_MINUS_SRC_ALPHA);
            return;
        }

        double cooling = 1 - smooth((t - 17) / 43);
        ground(CHAR, base, reach * 1.85, 1.47, WHITE, 0.91 * cooling);
        if (t < 12) shockwave(base, 1 + reach * 1.83 * Math.sqrt(t / 12), 1 - t / 12);
        for (int i = 0; i < 15; i++) {
            double p = (t - random(i + 3) * 3.4) / 24;
            if (p < 0 || p >= 1) continue;
            Vec3 dust = polar(base, i * 2.4, reach * (0.23 + Math.sqrt(p)), 0.31 + p);
            sprite(MIST, dust, reach * 0.44, reach * 0.27, i + p, 0x928A85, (1 - p) * 0.65);
        }

        // Stagger the plumes: soot rises above the hottest layer and drifts after the chunks settle.
        for (int i = 0; i < 24; i++) {
            double p = (t - random(i + 72) * 10) / (33 + 18 * random(i + 42));
            if (p < 0 || p >= 1) continue;
            double spread = (0.22 + 0.83 * random(i + 136)) * reach;
            Vec3 puff = polar(center, i * 2.4, spread * (0.55 + 1.25 * p),
                reach * (0.19 + random(i + 16) * 0.78 + p * 1.76));
            double size = reach * (0.22 + random(i + 66) * 0.31 + p * 0.38);
            double alpha = smooth(p * 10) * (1 - smooth((p - 0.37) / 0.63));
            sprite(SMOKE, puff, size, size, i * 3.33 + p * 0.45, i % 2 == 0 ? 0x4D4646 : 0x373439, alpha * 0.94);
        }

        // Fast soot breaks past the crown before the lower, denser smoke column catches up.
        for (int i = 0; i < 8; i++) {
            double p = (t - random(i + 5) * 2.39) / (26 + random(i + 32) * 12);
            if (p <= 0 || p >= 1) continue;
            double height = reach * (0.28 + 0.96 * smooth(p * 4.3) + p * 1.12 + 0.19 * random(i + 7));
            Vec3 puff = polar(center, i * 2.4, reach * (0.56 + 0.78 * p) * random(i + 4), height);
            double size = reach * (0.27 + 0.27 * random(i + 9) + 0.22 * p);
            sprite(SMOKE, puff, size, size, i * 0.73 + p * 0.41, 0x4D4546, smooth(p * 6) * (1 - smooth(p)));
        }

        double fire = 1 - smooth((t - 5) / 15);
        if (fire > 0) {
            for (int i = 0; i < 14; i++) {
                double p = (t - random(i + 32) * 6) / 14;
                if (p < 0 || p >= 1) continue;
                Vec3 ball = polar(center, i * 2.4, reach * (0.15 + p * 0.82) * random(i + 66),
                    reach * (random(i + 19) * 0.94 - 0.39 + 0.74 * p));
                double size = reach * (0.38 + 0.31 * random(i + 56)) * (0.53 + 0.54 * Math.sin(Math.PI * p));
                sprite(FLAME, ball, size, size, i + p * 0.36, WHITE, (1 - smooth(p)) * fire);
            }
            blend(GL_ONE);
            glow(center, reach * 1.53, 0xFF6615, 0.87 * fire);
            flash(center, reach * (0.29 + 0.34 * fire), GOLD, 0.81 * fire);
            for (int i = 0; i < 8; i++) {
                Vec3 core = polar(center, i * 2.4, reach * 0.33, Math.sin(i * 4.17) * 0.24 * reach);
                glow(core, reach * 0.59, 0xFF8F27, fire * 0.82);
            }
            blend(GL_ONE_MINUS_SRC_ALPHA);
        }
        embers(center, t, 122, reach * 1.43);
    }

    static void embers(Vec3 center, double age, int count, double reach) {
        for (int i = 0; i < count; i++) {
            double p = (age - 5.6 * random(i + 7)) / (10 + 16 * random(i + 20));
            if (p < 0 || p >= 1) continue;
            double angle = i * 2.39996;
            double speed = reach * (0.42 + 0.92 * random(i + 47));
            double lift = reach * (0.22 + 1.95 * random(i + 11));
            double radius = speed * (0.16 + p * (2 - p));
            double y = p * (lift - reach * 1.67 * p);
            Vec3 head = polar(center, angle, radius, y);
            if (head.yCoord < 0.08) continue;
            Vec3 tail = polar(head, angle, -0.12 * speed * (1 - p), 0.057 * (3.34 * reach * p - lift));
            double width = (0.018 + 0.044 * random(i + 42)) * (1 - p * p);
            glow(head, width * 8, 0xFF720A, 0.81 * (1 - p));
            stroke(head, tail, width, 0, GOLD, 1 - p);
            fleck(head, width, angle + p * 5, HOT, 1 - p);
        }
    }
}
