package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Weapon;

/** Moving effects use the actual flight segment. Only a server-confirmed hit attaches to a victim. */
final class IndustrialEffects {
    static void prime(MachineEntity actor, double progress, double time) {
        int tint = actor.kind().color;
        Vec3 center = BattleEffects.controller(actor);
        double radius = 1.85 - progress * 1.18;
        switch (actor.kind().weapon) {
            case LASER:
                Vec3 source = local(actor, 0, 4.04, 1);
                Vec3 plate = local(actor, 0, 0.95, 1);
                beam(source, plate, 0.09 + progress * 0.12, tint, 0.86);
                glow(plate, progress * 1.6, tint, 0.9);
                for (int i = 0; i < 4; i++) {
                    double angle = i * TAU / 4 + time * 0.08;
                    Vec3 edge = screen(center, radius * Math.cos(angle), radius * Math.sin(angle));
                    stroke(edge, along(edge, center, 0.38), 0.14, 0.06, LIGHT, 0.9);
                }
                break;
            case VORTEX:
                spiral(local(actor, 0, actor.height * 0.66, 0), time, actor.kind().markerRadius, tint, progress);
                break;
            case DISC:
                wheel(center, 1.35 + progress, time * 0.33, tint, 0.55 + progress * 0.38);
                break;
            case WIRE:
                for (int i = -1; i <= 1; i += 2) {
                    Vec3 hook = local(actor, i * (2.85 - progress * 1.22), 1, 1.72);
                    beam(hook, center, 0.09, tint, 0.9);
                    flash(hook, 0.52 + progress * 0.57, tint, 0.88);
                }
                break;
            default: return;
        }
        glow(center, 0.6 + progress * 1.7, tint, 0.72);
    }

    static void flight(Weapon weapon, Vec3 head, Vec3 tail, Vec3 side, int tint, int part,
                       double time, double fade) {
        boolean special = part > 0;
        double size = special ? 1.0 : 0.46;
        switch (weapon) {
            case VORTEX:
                spiral(head, time, size * 1.58, tint, fade);
                stroke(tail, head, 0.08, size * 0.66, tint, 0.76 * fade);
                break;
            case DISC:
                wheel(head, size * 1.82, (part == 2 ? -1 : 1) * time * 0.51, tint, fade);
                for (int i = -1; i <= 1; i += 2) {
                    stroke(offset(head, scaled(side, size * i)), tail, 0.24 * size, 0, tint, 0.76 * fade);
                }
                break;
            case WIRE:
                for (int i = -1; i <= 1; i += 2) {
                    Vec3 tip = offset(head, scaled(side, size * i));
                    Vec3 anchor = offset(tail, scaled(side, size * 0.23 * i));
                    beam(anchor, tip, 0.085 * size, tint, 0.98 * fade);
                    flash(tip, size * 0.67, tint, 0.96 * fade);
                }
                if (special) {
                    for (int i = 0; i < 5; i++) {
                        double t = 0.3 + 0.175 * i;
                        Vec3 hook = along(tail, head, t);
                        Vec3 span = scaled(side, t);
                        stroke(offset(hook, span), offset(hook, scaled(span, -1)), 0.072, 0.072, LIGHT, fade * 0.78);
                    }
                }
                break;
            case LASER:
                beam(tail, head, 0.60 * size, tint, 0.49 * fade);
                beam(tail, head, 0.20 * size, LIGHT, 0.98 * fade);
                flash(head, 1.7 * size, tint, fade);
                if (special) {
                    for (int i = -1; i <= 1; i += 2) {
                        stroke(offset(tail, scaled(side, i * 0.41)), head, 0.08, 0.02, tint, 0.9 * fade);
                    }
                }
                break;
            default: break;
        }
    }

    static void impact(Weapon weapon, Vec3 at, Vec3 side, double after, int tint) {
        double p = after / 16;
        double opacity = 1 - smooth(p);
        switch (weapon) {
            case VORTEX:
                spiral(at, after * 1.3, 3.5 * (1 - p), tint, opacity);
                break;
            case DISC:
                wheel(at, 1 + p * 3.7, after * 0.33, tint, opacity);
                break;
            case WIRE:
                ring(at, 3.4 * (1 - p), 0.24 * opacity, tint, opacity);
                break;
            case LASER:
                Vec3 along = scaled(side, 1.5 + p);
                Vec3 a = offset(at, along).addVector(0, 1.55, 0);
                Vec3 b = offset(at, scaled(along, -1)).addVector(0, -1.55, 0);
                beam(a, b, 0.38 * opacity, tint, opacity);
                stroke(a, b, 0.11, 0.11, WHITE, opacity);
                break;
            default: break;
        }
    }

    static void snared(MachineEntity actor, Vec3 base, double time, int tint) {
        double r = actor.kind().bodyRadius;
        double alpha = smooth(actor.bound() / 6.0);
        for (int i = 0; i < 3; i++) {
            double start = i * TAU / 3 + time * 0.045;
            band(base.addVector(0, 0.47, 0), r, 0.15, start, 1.92, tint, 0.94 * alpha);
            Vec3 anchor = polar(base, start, r, 0.46);
            Vec3 loop = polar(base, start + 1.8, r, Math.min(2.1, actor.height * 0.58));
            beam(anchor, loop, 0.095, tint, alpha * 0.84);
            glow(anchor, 0.72, tint, alpha * 0.88);
        }
    }

    private static void spiral(Vec3 center, double time, double radius, int tint, double opacity) {
        for (int i = 0; i < 6; i++) {
            double t = i / 5.0;
            Vec3 at = center.addVector(0, (t - 0.4) * radius, 0);
            double angle = time * 0.29 - t * 3.1;
            double r = radius * (0.44 + 0.64 * t);
            band(at, r, 0.12 + 0.14 * t, angle, 4.32, tint, 0.84 * opacity);
            fleck(polar(at, angle + 4.32, r, 0), 0.17, angle, LIGHT, opacity);
        }
    }

    static void wheel(Vec3 at, double r, double angle, int tint, double opacity) {
        ring(at, r, 0.19, tint, opacity);
        ring(at, r * 0.52, 0.07, LIGHT, 0.83 * opacity);
        for (int i = 0; i < 5; i++) {
            double a = angle + TAU * i / 5;
            band(at, r + 0.07, 0.13, a, 0.54, WHITE, opacity);
            stroke(polar(at, a, r, 0), polar(at, a + 0.72, 0.34 * r, 0), 0.18, 0.042, tint, opacity);
        }
        glow(at, r * 0.64, tint, 0.84 * opacity);
    }
}
