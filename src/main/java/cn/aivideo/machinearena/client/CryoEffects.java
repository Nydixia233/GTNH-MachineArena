package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Rules;

final class CryoEffects {
    private static final int ICE = 0x7DE3FF;

    static Vec3 outlet(MachineEntity actor) {
        return point(-actor.value(SIDE), 2.63, 3.57);
    }

    static void intake(MachineEntity actor, Vec3 base, double ready, double time) {
        Vec3 mouth = local(actor, outlet(actor));
        intakeMist(base, time, ready);
        for (int i = 0; i < 21; i++) {
            double angle = i * 2.4 + ready * 2;
            double distance = (1 - ready) * (1.7 + i % 3) + 0.1;
            Vec3 ice = screen(mouth, Math.cos(angle) * distance, Math.sin(angle) * distance);
            fleck(ice, 0.115, angle, i % 2 == 0 ? ICE : LIGHT, ready);
        }
        flash(mouth, 0.4 + 0.94 * ready, ICE, ready);
    }

    private static void intakeMist(Vec3 base, double time, double alpha) {
        Vec3 inlet = base.addVector(0, 2.42, 0);
        sprite(VORTEX, inlet, 5.52, 5.21, time * 0.16, 0xBDE9FF, 0.77 * alpha);
        for (int i = 0; i < 22; i++) {
            double angle = i * 2.4 - time * 0.074;
            Vec3 puff = polar(base, angle, 3.17 + random(i) * 1.15, 0.35 + random(i + 8) * 0.56);
            sprite(MIST, puff, 1.88, 0.76, 0.13 * Math.sin(angle), 0xC2ECFF, 0.52 * alpha);
        }
        ground(VORTEX, base, 5.5, -time * 0.15, 0xCBF7FF, 0.84 * alpha);
    }

    static void jet(Vec3 start, Vec3 target, double age, double time, double alpha) {
        if (alpha <= 0 || start.distanceTo(target) < 0.05) return;
        Vec3 axis = point(target.xCoord - start.xCoord, target.yCoord - start.yCoord,
            target.zCoord - start.zCoord).normalize();
        Vec3 side = point(-axis.zCoord, 0, axis.xCoord).normalize();
        Vec3 up = side.crossProduct(axis).normalize();
        double pulse = (0.63 + 0.37 * smooth(age / 3)) * alpha;

        // A cone of cold gas wraps the beam. Both tubes use a basis perpendicular to the shot.
        for (int i = 0; i < 38; i++) {
            double t = (i / 38.0 + age * 0.092) % 1;
            double angle = t * TAU * 1.72 - time * 0.37 + (i % 2) * Math.PI;
            Vec3 puff = around(along(start, target, t), side, up, angle, 0.27 + t * 1.04);
            double size = 0.49 + t * 1.2;
            sprite(MIST, puff, size, size * 0.67, angle, 0xABDEFF, 0.28 * alpha);
        }
        for (int i = 0; i < 2; i++) {
            double t = (age * 0.039 + i * 0.49 + 0.06) % 1;
            Vec3 center = along(start, target, t);
            double radius = 1.74 + t * 1.33;
            Vec3 across = offset(scaled(side, radius), scaled(axis, radius * 0.7));
            Vec3 rise = scaled(up, radius);
            vortex(center, across, rise, time * 0.24 + i * 1.91, alpha * Math.sin(t * Math.PI));
        }
        sheet(start, target, up, 0.51, 2.2 * pulse, 0x268EFF, alpha * 0.8);
        sheet(start, target, side, 0.59, 2.0 * pulse, 0x389CFF, alpha * 0.66);
        sheet(start, target, up, 0.37, 1.57 * pulse, ICE, 0.93 * alpha);

        blend(GL_ONE);
        sheet(start, target, up, 0.18, 1.04 * pulse, 0xD9FFFF, 0.66 * alpha);
        sheet(start, target, side, 0.21, 0.84 * pulse, 0xA7F6FF, 0.46 * alpha);
        for (int i = 0; i < 34; i++) {
            double angle = i * 2.4 + age * 0.039;
            double radius = (0.27 + random(i + 39) * 1.13) * pulse;
            Vec3 a = around(start, side, up, angle, radius * 0.15);
            Vec3 b = around(target, side, up, angle, radius);
            double t = (random(i + 42) + age * 0.119) % 1;
            double length = 0.14 + random(i + 66) * 0.56;
            stroke(along(a, b, t), along(a, b, Math.max(0, t - length)), 0.012 + random(i) * 0.032,
                0.003, i % 4 == 0 ? WHITE : 0x76E5FF, alpha * 0.68);
        }
        flash(start, 1.52, ICE, 0.79 * alpha);
        flash(target, 1.88, ICE, 0.75 * alpha);
        blend(GL_ONE_MINUS_SRC_ALPHA);

        for (int i = 0; i < 49; i++) {
            double p = (random(i) + age * (0.032 + random(i + 8) * 0.046)) % 1;
            double angle = i * 2.4 + p * 0.74 + random(i + 12);
            double r = p * (1.1 + 2.62 * random(i + 112));
            Vec3 chip = around(along(target, start, p * 0.48), side, up, angle, r);
            double size = 0.031 + random(i + 18) * 0.112;
            fleck(chip, size, angle + p * 4, i % 3 == 0 ? 0x8FDBFF : WHITE, alpha * (1 - p * p));
            stroke(chip, offset(chip, scaled(axis, size * 2.17)), size * 0.44, 0, 0xDDEFFF, alpha);
        }
        for (int i = 0; i < 9; i++) {
            double angle = i * 2.4 + 0.93;
            double length = (0.67 + random(i) * 1.15) * pulse;
            Vec3 root = around(target, side, up, angle, 0.36);
            Vec3 tip = around(offset(target, scaled(axis, -length * 0.74)), side, up, angle, length * 1.33);
            shard(root, tip, 0.14 * length, 0.89 * alpha);
        }
    }

    private static void sheet(Vec3 a, Vec3 b, Vec3 axis, double w, double h, int color, double alpha) {
        ribbon(BLUR, offset(a, scaled(axis, -w)), offset(a, scaled(axis, w)),
            offset(b, scaled(axis, -h)), offset(b, scaled(axis, h)), 0, 1, color, alpha, alpha * 0.76);
    }

    private static Vec3 around(Vec3 center, Vec3 side, Vec3 up, double angle, double radius) {
        Vec3 across = scaled(side, Math.cos(angle) * radius);
        Vec3 rise = scaled(up, Math.sin(angle) * radius);
        return offset(offset(center, across), rise);
    }

    private static void vortex(Vec3 center, Vec3 side, Vec3 up, double angle, double alpha) {
        double corner = angle + Math.PI * 0.25;
        quad(VORTEX, around(center, side, up, corner, 1.414), around(center, side, up, corner + TAU / 4, 1.414),
            around(center, side, up, corner + TAU / 2, 1.414), around(center, side, up, corner + 3 * TAU / 4, 1.414),
            WHITE, alpha);
    }

    static void shatter(MachineEntity actor, Vec3 floor, double age) {
        double p = age / 9;
        if (p < 0 || p >= 1) return;
        double spread = 1 - (1 - p) * (1 - p);
        int count = actor.kind().width > 10 ? 32 : 20;
        for (int i = 0; i < count; i++) {
            double a = i * 2.399963;
            double radius = actor.kind().markerRadius * (0.76 + random(i + 67) * 0.19);
            double height = 0.58 + random(31 * i) * (actor.height * 0.64);
            Vec3 base = polar(floor, a, radius + spread * (1.27 + random(58 + i)),
                height * (1 - p * p) + 3.24 * p * (1 - p));
            Vec3 tip = polar(base, a + p * 7.7, 0.31 + random(i + 7) * 0.42, 0.56 * Math.cos(a + 8 * p));
            shard(base, tip, 0.086 + random(19 * i) * 0.11, 1 - smooth(p));
        }
    }

    static void frozen(MachineEntity actor, double time, float partial, double radius, Vec3 floor) {
        double remaining = actor.value(CHILL) - partial;
        double age = Duel.FREEZE_TICKS - remaining;
        double strength = smooth(age / 7) * smooth(remaining / 9);
        if (actor.rules() == Rules.REWORK) {
            double elapsed = time - actor.value(HIT);
            strength = smooth((elapsed + 1.5) / 3) * smooth(remaining / 4.5);
            groundDisc(RIME, floor, radius * 1.19, 0.54, WHITE, strength);
        } else {
            ground(RIME, floor, radius * 1.69, 0.54, WHITE, strength);
        }
        for (int i = 0; i < 27; i++) {
            double a = i * 2.4;
            Vec3 foot = polar(floor, a, radius * (0.72 + random(i) * 0.52), 0.06);
            if (i % 3 == 1) {
                double h = (0.27 + random(i + 5) * 0.93) * strength;
                crystal(foot, a, h, h * 0.26, 0.82 * strength);
            }
            double h = (time * 0.067 + random(i) * 3.46) % 3.46;
            Vec3 flake = foot.addVector(Math.sin(a + time * 0.11) * 0.34, h, 0);
            fleck(flake, 0.042 + 0.058 * random(i + 102), a + time * 0.07, 0xCEFBFF, strength * 0.92);
            Vec3 mist = polar(floor, a + time * 0.012, radius * 0.93, 0.39 + 0.46 * random(i + 18));
            sprite(MIST, mist, 1.63, 1.33, a + time * 0.033, 0xD0F1FF, strength * 0.32);
        }
    }
}
