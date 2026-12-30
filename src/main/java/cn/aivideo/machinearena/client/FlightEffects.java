package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Weapon;

/** Project the server trajectory into the rendering machine's coordinates. The tail, shadow
 * and miss effects use the same fixed ray, even after the launcher turns or is knocked away. */
final class FlightEffects {
    static Vec3 position(MachineEntity a, Projectile shot, double age, float partial, double height) {
        double x = shot.atX(age), z = shot.atZ(age);
        return point(a.worldX(x, z) - mix(a.lastTickPosX, a.posX, partial),
            a.value(GROUND) + height - mix(a.lastTickPosY, a.posY, partial),
            a.worldZ(x, z) - mix(a.lastTickPosZ, a.posZ, partial));
    }

    static void draw(MachineEntity actor, MachineEntity other, Projectile shot, float partial, double time, Vec3 base) {
        double age = time - shot.fired;
        if (age < 0) return;
        Machine kind = actor.kind();
        boolean live = shot.finished < 0;
        double after = live ? 0 : time - shot.finished;
        double travel = Math.min(shot.travel, age);
        if (shot.slam(kind)) {
            Vec3 site = position(actor, shot, shot.duration, partial, 0.095);
            if (live) {
                double t = travel / shot.duration;
                Vec3 head = position(actor, shot, travel, partial, hammerHeight(t));
                Vec3 tail = position(actor, shot, travel - 3, partial, hammerHeight(Math.max(0, travel - 3) / shot.duration));
                beam(tail, head, 0.22, 0xFF993C, 0.83);
                ImpactEffects.falling(site, head, t, time);
            } else if (after < 28) {
                ImpactEffects.slam(site, after, shot.hit);
            }
            return;
        }

        boolean special = shot.part > 0;
        if (after > (special ? 16 : 9)) return;
        Vec3 origin = position(actor, shot, 0, partial, 0);
        Vec3 end = position(actor, shot, shot.travel, partial, 0);
        Vec3 axis = point(end.xCoord - origin.xCoord, 0, end.zCoord - origin.zCoord).normalize();
        Vec3 side = point(-axis.zCoord, 0, axis.xCoord);
        double h = height(kind, travel, special);
        Vec3 head = position(actor, shot, travel, partial, h);
        double tailAge = Math.max(0, travel - (special ? 10 : 4.7));
        Vec3 tail = position(actor, shot, tailAge, partial, height(kind, tailAge, special));
        int tint = kind.color;
        if (age < 4) flash(origin.addVector(0, height(kind, 0, special), 0), 0.93, tint, 1 - age / 4);

        double fade = 1 - smooth(after / (special ? 8 : 3.2));
        if (fade > 0) {
            Vec3 foot = point(head.xCoord, base.yCoord + 0.025, head.zCoord);
            Vec3 back = point(tail.xCoord, foot.yCoord, tail.zCoord);
            stroke(foot, back, special ? 0.76 : 0.43, 0, tint, 0.43 * fade);
            ground(HALO, foot, special ? 3.3 : 1.74, 0, tint, 0.61 * fade);
            streaks(head, axis, side, tint, special, fade, age);
            switch (kind.weapon) {
                case HAMMER:
                    quake(head, tail, side, foot, age, fade);
                    break;
                case FROST:
                    if (special) CryoEffects.jet(tail, head, age, time, fade);
                    else icicle(tail, head, axis, side, age, fade);
                    break;
                case BLADE:
                    CuttingEffects.wave(head, axis, side, shot.part, age, fade);
                    if (special && age < 4) CuttingEffects.spin(actor, time, 1 - age / 4);
                    break;
                case ARC:
                    if (special) ArcEffects.discharge(actor, tail, head, side, age, time, fade);
                    else ArcEffects.spark(tail, head, time, fade, shot.part == Projectile.RETURN);
                    break;
                default:
                    IndustrialEffects.flight(kind.weapon, head, tail, side, tint, shot.part, time, fade);
                    break;
            }
        }

        if (live) return;
        if (!shot.hit) {
            // A glancing arc against the rail, never victim sparks, damage numbers or on-hit status.
            if (after < 7) {
                double p = after / 7;
                Vec3 foot = point(head.xCoord, base.yCoord, head.zCoord);
                double angle = Math.atan2(foot.zCoord - actor.arenaZ() + mix(actor.lastTickPosZ, actor.posZ, partial),
                    foot.xCoord - actor.arenaX() + mix(actor.lastTickPosX, actor.posX, partial));
                Vec3 center = point(actor.arenaX() - mix(actor.lastTickPosX, actor.posX, partial), foot.yCoord,
                    actor.arenaZ() - mix(actor.lastTickPosZ, actor.posZ, partial));
                band(center, center.distanceTo(foot) + 0.25, 0.5, angle - 0.19 * p, 0.38 * p, tint, 1 - p);
                stroke(head, foot, 0.12, 0.24, tint, 0.83 * (1 - p));
                ring(foot, 0.54 + 1.75 * p, 0.092, tint, 1 - p);
            }
            return;
        }

        double power = special ? 1.65 : other.critical() && other.value(HIT) == shot.finished ? 1.4 : 1;
        if (actor.value(PASSIVE) == shot.finished) power *= 1.27;
        if (after < 9) {
            flash(head, power * 1.55 * (1 - after / 9), tint, 1 - after / 9);
            sparks(head, tint, special ? 30 : 16, power * 2.45, after / 9);
        }
        if (kind.weapon == Weapon.BLADE && (special || power > 1)) {
            CuttingEffects.impact(actor, head, side, shot.part, after);
        } else if (special) {
            IndustrialEffects.impact(kind.weapon, head, side, after, tint);
        }
    }

    private static double hammerHeight(double t) {
        return 0.63 + (1 - t) * (7.5 + 29 * t);
    }

    private static double height(Machine kind, double age, boolean special) {
        double height = kind.weapon.height;
        if (kind.weapon == Weapon.ARC) height += (special ? 3.78 : 1.16) * (1 - smooth(age / 7));
        return height;
    }

    private static void streaks(Vec3 head, Vec3 axis, Vec3 side, int tint, boolean special, double fade, double age) {
        for (int i = 0; i < (special ? 13 : 7); i++) {
            double p = (random(i * 5 + 3) + age * 0.12) % 1;
            double offset = (random(i + 2) - 0.5) * (special ? 2.5 : 1.5);
            double distance = Math.min(age, p * (special ? 8 : 4));
            Vec3 fleck = offset(offset(head, scaled(axis, -distance)), scaled(side, offset))
                .addVector(0, random(i + 4) - 0.5, 0);
            Vec3 tip = offset(fleck, scaled(axis, -Math.min(age, 0.39 + 0.86 * random(i + 9))));
            stroke(fleck, tip, 0.053, 0, i % 3 == 0 ? LIGHT : tint, fade * (1 - p));
        }
    }

    private static void quake(Vec3 head, Vec3 tail, Vec3 side, Vec3 foot, double age, double alpha) {
        beam(tail, head, 0.17, 0xFF681D, alpha);
        for (int i = -1; i <= 1; i += 2) {
            Vec3 out = offset(tail, scaled(side, i * 1.71));
            stroke(head, out, 0.18, 0, 0xFF9535, alpha);
            stroke(head, out, 0.068, 0, LIGHT, alpha);
        }
        ring(foot, 1.38, 0.16, 0xFF933C, 0.79 * alpha);
        ring(head, 0.97, 0.13, 0xFFBF43, alpha);
        flash(head, 1.18, 0xFF7628, alpha);
        for (int i = 0; i < 4; i++) {
            Vec3 p = polar(head, age * 0.48 + i * TAU / 4, 0.81, Math.sin(age * 0.72 + i) * 0.61);
            fleck(p, 0.22, age + i, 0xFFFBA5, alpha);
        }
    }

    private static void icicle(Vec3 tail, Vec3 head, Vec3 axis, Vec3 side, double age, double alpha) {
        beam(tail, head, 0.135, 0x67DFFF, alpha);
        for (int i = 0; i < 3; i++) {
            double angle = age * 0.43 + i * TAU / 3;
            Vec3 root = offset(head, scaled(axis, -1.6));
            root = offset(root, scaled(side, 0.46 * Math.cos(angle))).addVector(0, 0.46 * Math.sin(angle), 0);
            shard(root, head, 0.25, alpha);
        }
        for (int i = 0; i < 6; i++) {
            double t = (age * 0.088 + i / 6.0) % 1;
            Vec3 puff = offset(along(head, tail, t), scaled(side, Math.cos(i * 2.4 + age * 0.22) * 0.5));
            sprite(MIST, puff, 1.38, 0.79, i, 0x8ADFFF, (1 - t) * 0.54 * alpha);
        }
        flash(head, 0.96, 0x7CE6FF, alpha);
    }
}
