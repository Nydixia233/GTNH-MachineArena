package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;

final class CableEffects {
    private static final int COPPER = 0xFF984A;
    private static final int HOT = 0xFFF2A4;

    private CableEffects() {}

    static void windup(MachineEntity actor, double power, double time) {
        Vec3 hub = BattleEffects.controller(actor);
        for (int i = -1; i <= 1; i += 2) {
            Vec3 hook = local(actor, i * 2.76, 1.65, 1.76);
            Vec3 reel = local(actor, i * 1.21, 2.42, 1.88);
            beam(hook, reel, 0.077, COPPER, 0.93);
            beam(reel, hub, 0.061, HOT, power);
            for (int j = 0; j < 3; j++) {
                double angle = time * 0.41 + j * TAU / 3;
                band(hook, 0.96 - power * 0.39, 0.12, angle, 1.55, COPPER, 0.94);
            }
            flash(reel, 0.52 + power * 0.74, COPPER, 0.9);
        }
    }

    private static Vec3[] feet(MachineEntity actor, Projectile shot, float partial) {
        double ax = mix(actor.lastTickPosX, actor.posX, partial);
        double az = mix(actor.lastTickPosZ, actor.posZ, partial);
        double floor = actor.value(MachineEntity.GROUND) - mix(actor.lastTickPosY, actor.posY, partial);
        Vec3[] posts = new Vec3[3];
        for (int i = 0; i < 3; i++) {
            double x = AttackShape.postX(shot, i), z = AttackShape.postZ(shot, i);
            posts[i] = point(actor.worldX(x, z) - ax, floor + 0.12, actor.worldZ(x, z) - az);
        }
        return posts;
    }

    static void warning(MachineEntity actor, Projectile shot, float partial, double ready) {
        Vec3[] posts = feet(actor, shot, partial);
        for (int i = 0; i < 3; i++) {
            Vec3 a = posts[i], b = posts[(i + 1) % 3];
            ring(a, 0.38 + 0.18 * ready, 0.07, HOT, 0.85);
            stroke(a, b, 0.045, 0.045, COPPER, 0.32 + ready * 0.45);
        }
    }

    static void grid(MachineEntity actor, MachineEntity other, Projectile shot, float partial, double time,
                     double fade, double pulse) {
        Vec3[] posts = feet(actor, shot, partial);
        for (Vec3 foot : posts) post(foot, fade, pulse);
        // A severed edge has no floor strip or current. The two loose ends retract to their posts.
        if (shot.cutEdge >= 0) {
            double retract = smooth((time - shot.cutAt) / 9);
            double split = shot.anchor < 0 ? shot.cableContact(shot.cutEdge) : 0.5;
            Vec3 a = posts[shot.cutEdge], b = posts[(shot.cutEdge + 1) % 3];
            for (int i = 0; i < 2; i++) {
                Vec3 foot = i == 0 ? a : b;
                double reach = i == 0 ? split : 1 - split;
                Vec3 tip = along(foot, i == 0 ? b : a, mix(reach, Math.min(0.07, reach), retract));
                stroke(foot.addVector(0, 2.1, 0), tip, 0.10, 0.048, 0x745D50, fade);
            }
        }
        for (int i = 0; i < 3; i++) {
            Vec3 a = posts[i], b = posts[(i + 1) % 3];
            if (i == shot.cutEdge) continue;
            Vec3 side = point(a.zCoord - b.zCoord, 0, b.xCoord - a.xCoord).normalize();
            Vec3 half = scaled(side, 0.5), back = scaled(side, -0.5);
            quad(BLUR, offset(a, half), offset(a, back), offset(b, back), offset(b, half), COPPER, 0.71 * fade);
            stroke(a, b, 0.071, 0.071, COPPER, 0.85 * fade);
            for (int row = 0; row < 2; row++) {
                Vec3 last = cable(a, b, 0, row, fade);
                for (int j = 1; j <= 12; j++) {
                    Vec3 next = cable(a, b, j / 12.0, row, fade);
                    stroke(last, next, 0.11, 0.11, 0x5E3725, 0.97 * fade);
                    stroke(last, next, 0.048, 0.048, COPPER, 0.96 * fade);
                    last = next;
                }
                double t = (time * 0.078 + i * 0.33 + row * 0.46) % 1;
                Vec3 flow = cable(a, b, row == 0 ? t : 1 - t, row, fade);
                glow(flow, 1.25, COPPER, 0.84 * fade);
                fleck(flow, 0.12, t * 7, HOT, fade);
            }
        }
        Arsenal.begin(GL_ONE);
        for (int i = 0; i < 3; i++) {
            Vec3 a = posts[i], b = posts[(i + 1) % 3];
            if (i == shot.cutEdge) continue;
            if (shot.frayed(i)) {
                Vec3 mark = along(a, b, shot.cableContact(i)).addVector(0, 1.6, 0);
                glow(mark, 2.3, 0x71FCFF, fade);
                for (int j = 0; j < 8; j++) {
                    stroke(cable(a, b, j / 8.0, 0, fade), cable(a, b, (j + 0.76) / 8.0, 0, fade),
                        0.21, 0.21, 0x87F7FF, fade);
                }
            }
            Vec3 normal = screenNormal(a, b);
            for (int row = 0; row < 2; row++) {
                Vec3 last = cable(a, b, 0, row, fade);
                double width = (0.74 + 0.22 * Math.sin(time * 0.47 + i) + 1.02 * pulse) * (row == 1 ? 1 : -1);
                for (int j = 1; j <= 12; j++) {
                    Vec3 next = cable(a, b, j / 12.0, row, fade);
                    Arsenal.CABLE.ribbon(last, next, normal, width, 0.05 + (j - 1) * 0.075, 0.05 + j * 0.075,
                        WHITE, (0.56 + pulse * 0.39) * fade);
                    last = next;
                }
            }
        }
        Arsenal.end();

        double since = time - shot.contactTick;
        if (shot.holding() || shot.hit && shot.contactTick >= 0 && since >= 0 && since < 6) {
            double ax = mix(actor.lastTickPosX, actor.posX, partial);
            double az = mix(actor.lastTickPosZ, actor.posZ, partial);
            double floor = actor.value(MachineEntity.GROUND) - mix(actor.lastTickPosY, actor.posY, partial);
            Vec3 body = point(mix(other.lastTickPosX, other.posX, partial) - ax, floor + 2.1,
                mix(other.lastTickPosZ, other.posZ, partial) - az);
            if (shot.holding()) {
                for (Vec3 post : posts) {
                    Vec3 top = post.addVector(0, 2.4, 0);
                    beam(top, body, 0.13, COPPER, 0.84 * fade);
                    beam(top, body, 0.055, HOT, fade);
                    glow(along(top, body, ((time - shot.caughtAt) % 10) / 10), 0.9, HOT, fade);
                }
                ring(body.addVector(0, -2, 0), other.kind().markerRadius, 0.18 + pulse * 0.25, HOT, fade);
            }
            if (since >= 0 && since < 6) discharge(posts, body, time, since, fade, shot.cutEdge);
        }
    }

    private static Vec3 cable(Vec3 a, Vec3 b, double t, int row, double fade) {
        double height = (row == 0 ? 1.34 : 3.24) - 0.39 * Math.sin(t * Math.PI);
        return along(a, b, t).addVector(0, height * fade, 0);
    }

    private static void post(Vec3 foot, double fade, double pulse) {
        ground(HALO, foot, 1.9, 0, COPPER, 0.65 * fade);
        ring(foot, 1.07, 0.15, COPPER, 0.91 * fade);
        cylinder(foot, 0.76, 0.29 * fade, 0x3A3030, 0x87644F, fade);
        cylinder(foot, 0.28, 3.28 * fade, 0x263345, 0x805034, fade);
        for (int i = 0; i < 6; i++) {
            double h = (i < 3 ? 0.73 : 2.61) + i % 3 * 0.24;
            Vec3 base = foot.addVector(0, h * fade, 0);
            boolean live = i % 3 == 2;
            cylinder(base, live ? 0.55 : 0.46, 0.17 * fade, live ? 0x9B4D2B : 0x728299,
                live ? COPPER : 0xE2E9F5, fade);
        }
        flash(foot.addVector(0, 3.36 * fade, 0), 0.73 + pulse * 0.39, COPPER, fade);
    }

    private static void cylinder(Vec3 base, double radius, double height, int shade, int light, double alpha) {
        Vec3 center = base.addVector(0, height, 0);
        Vec3 a = polar(base, 0, radius, 0);
        for (int i = 1; i <= 8; i++) {
            Vec3 b = polar(base, i * TAU / 8, radius, 0);
            Vec3 u = a.addVector(0, height, 0), v = b.addVector(0, height, 0);
            color(shade, alpha);
            vertex(a); vertex(b); vertex(v);
            vertex(a); vertex(v); vertex(u);
            a = b;
        }
        ring(center, radius, radius, light, alpha);
    }

    // The grid snapshot stores its centre. Project onto its closest live cable for the flash,
    // and only do so during a contact confirmed by the simulation.
    private static void discharge(Vec3[] posts, Vec3 body, double time, double since, double fade, int cutEdge) {
        double nearest = Double.POSITIVE_INFINITY;
        Vec3 at = null;
        for (int i = 0; i < 3; i++) {
            Vec3 a = posts[i], b = posts[(i + 1) % 3];
            if (i == cutEdge) continue;
            double dx = b.xCoord - a.xCoord, dz = b.zCoord - a.zCoord;
            double t = clamp(((body.xCoord - a.xCoord) * dx + (body.zCoord - a.zCoord) * dz) / (dx * dx + dz * dz));
            Vec3 foot = along(a, b, t);
            double distance = body.squareDistanceTo(foot);
            if (distance < nearest) {
                at = foot.addVector(0, 1.96 * fade, 0);
                nearest = distance;
            }
        }
        double power = fade * (1 - smooth(since / 6));
        for (int i = 0; i < 7; i++) {
            double angle = i * 2.4 + time * 0.21;
            Vec3 tip = polar(at, angle, 2.5 * power, random(i + 11) * 3.8 - 1.1);
            Vec3 elbow = polar(along(at, tip, 0.56), angle + 1.51, 0.48, 0.13);
            beam(at, elbow, 0.088, COPPER, power);
            beam(elbow, tip, 0.043, HOT, power);
        }
        flash(at, 1.64, COPPER, power);
        sparks(at, HOT, 15, 3.31, since / 6);
    }
}
