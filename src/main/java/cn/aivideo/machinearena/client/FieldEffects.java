package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.CombatEvent;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Weapon;

/** Lingering effects stay at their arena position, except for the rotor-mounted vortex. */
final class FieldEffects {
    private static final int COLD = 0x7EE5FF;
    private static final int TEAL = 0x2FE4C3;

    static void draw(MachineEntity actor, MachineEntity other, Projectile shot, float partial,
                     double age, double time, Vec3 base) {
        double remaining = shot.duration - age;
        if (shot.holding()) remaining = Math.max(6, remaining);
        else if (shot.shape == AttackShape.GRID && shot.finished >= 0) return;
        if (remaining <= 0 || actor.value(MachineEntity.RESULT) != 0) return;
        double fade = smooth((age + 2.7) / 6) * smooth(remaining / 6);
        double pulse = 1 - smooth(((age + shot.shape.period - 1) % shot.shape.period) / 5.5);
        if (shot.shape == AttackShape.GRID) {
            if (shot.holding()) pulse = 1 - smooth(((time - shot.caughtAt) % shot.shape.period) / 5.5);
            CableEffects.grid(actor, other, shot, partial, time, fade, pulse);
            return;
        }
        Vec3 center = shot.shape == AttackShape.VORTEX ? base : FlightEffects.position(actor, shot, 0, partial, 0.095);
        double radius = shot.radius;
        int tint = actor.kind().color;
        ring(center, radius, 0.12, tint, fade * 0.9);
        ring(center, radius - 0.26, 0.051, LIGHT, fade * 0.61);
        ground(HALO, center, radius * 1.24, 0, tint, (0.25 + 0.14 * pulse) * fade);
        for (int i = 0; i < 12; i++) {
            double a = i * TAU / 12;
            band(center, radius + 0.14, 0.29, a, 0.11, tint, fade * (0.56 + 0.36 * pulse));
        }
        switch (shot.shape) {
            case ICE: ice(center, radius, age, time, fade, pulse); break;
            case VORTEX:
                if (actor.hasEvent(CombatEvent.Type.LOCK, 16)) {
                    groundDisc(VORTEX, center, radius, 0, 0x129E9C, fade * 0.24);
                    return;
                }
                vortex(center, radius, time, fade, pulse);
                if (other.kind().weapon == Weapon.FROST) {
                    iceBoundary(actor, other, center, radius, partial, time, fade);
                }
                break;
            case ELECTRIC: ArcEffects.electricField(center, time, radius, fade); break;
            default: break;
        }
        double since = time - shot.contactTick;
        if (shot.hit && shot.contactTick >= 0 && since >= 0 && since < 6) {
            Vec3 at = ReworkEffects.contact(actor, other, shot, partial);
            double strength = (1 - smooth(since / 6)) * fade;
            if (shot.shape == AttackShape.VORTEX) {
                for (int i = 0; i < 7; i++) {
                    Vec3 drop = polar(at, i * 2.4, 1.68, random(i + 8) * 3 - 1.47);
                    Vec3 tip = along(drop, center, since * 0.12);
                    stroke(tip, along(tip, center, 0.19), 0.08, 0.012, 0xCAFFF3, strength);
                }
            } else {
                sparks(at, tint, 13, 3.81, since / 6);
            }
            flash(at, 1.07, tint, strength);
        }
    }

    // When the ice is below the raised vortex, keep its true fixed boundary visible
    // against the turning water. Keep the machine depth test for every shard.
    private static void iceBoundary(MachineEntity actor, MachineEntity other, Vec3 center, double radius,
                                    float partial, double time, double fade) {
        for (Projectile ice : other.shots()) {
            if (ice.shape != AttackShape.ICE) continue;
            double age = time - ice.fired;
            if (age < 0 || age >= ice.duration) continue;
            Vec3 site = FlightEffects.position(actor, ice, 0, partial, 0.17);
            if (center.distanceTo(site) > radius + ice.radius) continue;
            double alpha = smooth(age / 5) * smooth((ice.duration - age) / 6) * fade;
            for (int i = 0; i < 28; i++) {
                double a = i * TAU / 28;
                Vec3 point = polar(site, a, ice.radius, 0);
                double depth = clamp(1 - point.distanceTo(center) / (radius * 1.06));
                if (depth <= 0) continue;
                double lift = depth * depth * 4.82;
                Vec3 top = point.addVector(0, lift, 0);
                double opacity = alpha * smooth(depth * 8);
                band(site.addVector(0, lift, 0), ice.radius, 0.14, a - 0.07, 0.14, 0xDAF9FF, opacity);
                if (i % 2 == 0) {
                    shard(top, polar(top, a, 0.29, 0.48 + random(i) * 0.53), 0.17, opacity);
                }
            }
        }
    }

    private static void ice(Vec3 center, double radius, double age, double time, double fade, double pulse) {
        double spread = smooth((age + 2) / 7);
        groundDisc(RIME, center, radius, 0.72, 0x67C9FF, 0.57 * fade);
        Arsenal.begin(GL_ONE_MINUS_SRC_ALPHA);
        Arsenal.SHEET.disc(center, radius * 1.07, 0.31, spread, 0xD5F9FF, fade * 0.86);
        Arsenal.end();
        for (int i = 0; i < 19; i++) {
            double angle = i * TAU / 19;
            double rise = smooth((age - 2.8 - 1.76 * random(i + 47)) / 3.3);
            double height = (0.48 + 1.66 * random(i + 62)) * rise * fade;
            Vec3 edge = polar(center, angle, radius * (0.81 + random(i) * 0.15), 0);
            if (height > 0) {
                double width = (0.19 + 0.24 * random(i + 78)) * rise;
                Vec3 point = polar(edge, angle, height * 0.36, height);
                shard(edge, point, width, fade * 0.91);
                crystal(edge, angle + 1.47, height * 0.66, width * 0.72, fade);
                glow(point, 0.78, COLD, fade * (0.31 + 0.47 * pulse));
            }
            Vec3 mist = polar(center, angle + time * 0.013, radius * random(i + 14), 0.33 + random(i + 24));
            sprite(MIST, mist, 1.52, 0.69, angle, 0xB9F8FF, fade * 0.29);
            if (i % 3 == 0) {
                Vec3 end = polar(center, angle, radius * spread, 0.045);
                stroke(center, end, 0.091, 0.022, COLD, 0.35 * fade * pulse);
                flash(edge.addVector(0, height, 0), 0.43, COLD, fade * 0.84 * rise);
            }
        }
        if (age < 12) {
            double t = age / 12;
            ring(center, radius * t, 0.16 + 0.6 * (1 - t), 0xD5FFFF, (1 - t) * 0.9);
            sparks(center.addVector(0, 0.35, 0), COLD, 34, radius, t);
            for (int i = 0; i < 23; i++) {
                double angle = i * 2.4;
                double length = radius * (0.42 + random(i + 48) * 0.57);
                double height = (2.1 + random(i) * 3.5) * 4 * t * (1 - t);
                Vec3 chip = polar(center, angle, length * t, height);
                Vec3 tip = polar(chip, angle + t * 9, 0.46, 0.45 * Math.cos(i + t * 8));
                shard(chip, tip, 0.079 + random(i + 43) * 0.13, fade * (1 - t * t));
            }
        }
    }

    static void rotor(Vec3 center, double radius, double angle, double fade) {
        for (int i = 0; i < 4; i++) {
            double start = i * TAU / 4 + angle;
            band(center, radius, 0.11, start, 1.24, TEAL, 0.72 * fade);
            Vec3 root = polar(center, start - 0.42, 2.4, 1.72);
            Vec3 tip = polar(center, start, radius, 0.78);
            Vec3 shoulder = polar(center, start - 0.18, radius * 0.61, 1.14);
            Vec3 blade = polar(center, start - 0.19, radius * 0.94, 0.49);
            stroke(root, shoulder, 0.24, 0.19, 0x455468, fade);
            stroke(root, shoulder, 0.089, 0.047, LIGHT, 0.68 * fade);
            color(0x1C5367, 0.92 * fade);
            vertex(shoulder); vertex(tip); vertex(blade);
            beam(shoulder, tip, 0.086, TEAL, 0.91 * fade);
            stroke(blade, tip, 0.11, 0.048, 0xACFFF9, 0.93 * fade);
            glow(tip, 1.18, TEAL, 0.82 * fade);
            for (int j = 0; j < 11; j++) {
                double p = j / 11.0;
                Vec3 water = polar(center, start - 0.13 - p * 0.85, radius - 0.52 * p, 0.46 + p * 0.53);
                sprite(MIST, water, 0.61 + p, 0.41 + p, start + p, TEAL, 0.37 * (1 - p) * fade);
                Vec3 froth = polar(water, start - 1.21, p, 0.26 * Math.sin(i + j));
                fleck(froth, 0.11, start + p, LIGHT, (1 - p) * fade);
            }
        }
    }

    private static void vortex(Vec3 center, double radius, double time, double fade, double pulse) {
        double turn = time * 0.092;
        groundDisc(VORTEX, center, radius, turn * 0.67, 0x129E9C, fade * 0.56);
        Arsenal.begin(GL_ONE_MINUS_SRC_ALPHA);
        Arsenal.WATER.whirlpool(center, radius * 1.06, turn, (4.27 + pulse * 0.63) * fade, 0.76 * fade);
        Arsenal.end();
        for (int i = 0; i < 4; i++) {
            double a = i * TAU / 4 + turn;
            Vec3 last = polar(center, a, radius, 0.16);
            for (int j = 1; j <= 31; j++) {
                double p = j / 31.0;
                Vec3 next = polar(center, a + p * 3.13, mix(radius, 2.1, p), 0.19 + p * p * 2.57);
                double alpha = Math.sin(p * Math.PI) * fade;
                Vec3 rise = point(0, 0.71 + p * 1.47, 0);
                ribbon(MIST, last, offset(last, rise), next, offset(next, rise),
                    (j - 1) / 31.0, p, 0x7DFBEC, 0.26 * alpha, 0.26 * alpha);
                stroke(last, next, 0.21, 0.18, TEAL, 0.28 * alpha);
                stroke(last, next, 0.065, 0.058, 0x9AFFEC, 0.86 * alpha);
                last = next;
            }
        }
        for (int i = 0; i < 56; i++) {
            double p = (random(i * 19) + time * 0.033) % 1;
            double angle = i * 2.4 + p * 3.5 + time * 0.12;
            Vec3 debris = polar(center, angle, mix(radius, 2.3, p), 0.52 + p * 3.9);
            if (i % 3 != 0) {
                Vec3 wake = polar(center, angle - 0.28, mix(radius, 2.3, p) + 0.76, 0.31 + p * 3.76);
                stroke(debris, wake, 0.061, 0, 0xA6FFF6, Math.sin(p * Math.PI) * fade);
            }
            fleck(debris, 0.064 + random(i + 81) * 0.13, angle, i % 3 == 0 ? 0x135F67 : LIGHT,
                Math.sin(p * Math.PI) * fade);
        }
    }
}
