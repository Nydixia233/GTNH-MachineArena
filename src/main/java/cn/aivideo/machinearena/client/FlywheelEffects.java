package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;

final class FlywheelEffects {
    private static final int GOLD = 0xFFE474;
    private static final int AMBER = 0xFF8A28;

    private FlywheelEffects() {}

    static void windup(MachineEntity actor, double ready, double time) {
        Vec3 hub = BattleEffects.controller(actor);
        double radius = 3.64 - 2.25 * smooth(ready);
        for (int i = 0; i < 5; i++) {
            double angle = time * 0.18 + i * TAU / 5;
            Vec3 edge = polar(hub, angle, radius, 0.83 - ready * 0.83);
            band(hub, radius, 0.13, angle - 0.94, 0.94, GOLD, 0.77);
            glow(edge, 0.94, GOLD, 0.87);
            stroke(edge, hub, 0.072, 0.012, AMBER, ready);
        }
        wheel(hub, 1.03 + ready * 0.84, time * 0.24, false);
    }

    static void flight(Vec3 head, Vec3 tail, double floor, Projectile shot, double age, double time, boolean recall) {
        double size = shot.radius;
        double spin = (recall ? -1 : 1) * (time * 0.29 + shot.variant * 0.67);
        int tint = recall ? AMBER : GOLD;
        Vec3 shadow = point(head.xCoord, floor, head.zCoord);
        ground(HALO, shadow, size * 2.44, 0, tint, 0.61);
        ring(shadow, size, size, 0x2E2121, 0.41);
        // Recompute the transverse axis from the actual return leg as the owner moves.
        Vec3 side = point(tail.zCoord - head.zCoord, 0, head.xCoord - tail.xCoord).normalize();
        if (head.squareDistanceTo(tail) > size * size) {
            Arsenal.contacts(GL_ONE);
            Arsenal.FILINGS.ribbon(head, tail, screenNormal(head, tail), size * 0.96, 0.08, 1,
                recall ? 0xFF9356 : 0xFFF9AA, 0.74);
            Arsenal.end();
        }
        for (int i = -1; i <= 1; i += 2) {
            Vec3 rim = offset(head, scaled(side, i * size * 0.86));
            Vec3 wake = offset(tail, scaled(side, i * size * 0.52));
            stroke(rim, wake, size * 0.096, 0, tint, 0.79);
            stroke(rim, wake, size * 0.048, 0, LIGHT, 0.89);
        }
        stroke(head, tail, size * 0.39, 0, tint, 0.15);
        glow(head, size * 2.1, tint, 0.42);
        wheel(head, size, spin, recall);
        if (recall && age < 3) {
            ring(tail, size * (1 + age * 0.61), 0.14, AMBER, 1 - age / 3);
            flash(tail, 1.39, AMBER, 1 - age / 3);
        }
    }

    private static void wheel(Vec3 hub, double size, double spin, boolean recall) {
        int tint = recall ? AMBER : GOLD;
        Vec3 bottom = hub.addVector(0, -0.22 * size, 0);
        ring(bottom, size * 0.86, size * 0.86, 0x412C28, 1);
        ring(bottom, size * 0.84, 0.071, tint, 0.93);
        Arsenal.begin(GL_ONE_MINUS_SRC_ALPHA);
        Arsenal.FLYWHEEL.disc(hub, size * 1.19, spin, 1, recall ? 0xFFBC89 : WHITE, 1);
        Arsenal.end();
        for (int i = 0; i < 5; i++) {
            double a = spin + i * TAU / 5;
            band(hub, size * 1.054, size * 0.064, a, 0.36, tint, 0.86);
            Vec3 tooth = polar(hub, a, size * 1.11, 0);
            stroke(tooth, polar(hub, a + 0.29, size, 0), size * 0.088, 0, LIGHT, 0.93);
        }
        Vec3 spindle = hub.addVector(0, 0.18 * size, 0);
        ring(spindle, size * 0.24, size * 0.24, 0x613621, 1);
        ring(spindle, size * 0.21, size * 0.087, tint, 1);
        glow(spindle, size * 0.7, tint, 0.97);
    }

    static void shavings(Vec3 at, double angle, double age, boolean special) {
        double p = age / 9;
        for (int i = 0; i < (special ? 15 : 8); i++) {
            double a = angle + (random(i + 59) - 0.5) * 2.2;
            double distance = (2.31 + random(i + 41) * 4.12) * p;
            Vec3 tip = polar(at, a, distance, (random(i) - 0.38) * distance - 2.4 * p * p);
            Vec3 start = along(at, tip, clamp(0.52 + p * 0.44));
            stroke(start, tip, 0.009, 0.062, i % 3 == 0 ? AMBER : GOLD, 1 - p);
        }
    }
}
