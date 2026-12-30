package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FlightEffects.position;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Rules;
import cn.aivideo.machinearena.Weapon;

/** 2.0 electromagnetic press. The deck keeps the locked coordinates while the contact follows the casing. */
final class HammerEffects {
    private static final ResourceLocation LIGHTS = new ResourceLocation("machinearena", "textures/hammer.png");
    private static final int GOLD = 0xFFA537;
    private static final int COPPER = 0xFF6721;
    private static final int ELECTRIC = 0x6CBFFF;

    private HammerEffects() {}

    static boolean usesRam(MachineEntity caster) {
        return caster.kind().weapon == Weapon.HAMMER && caster.rules() == Rules.REWORK;
    }

    static Projectile incoming(MachineEntity caster) {
        if (caster == null || !usesRam(caster)) return null;
        for (Projectile shot : caster.shots()) {
            if (shot.shape == AttackShape.SLAM) return shot;
        }
        return null;
    }

    static void charge(double ready, double time) {
        double power = smooth(ready);
        double radius = 3.1 - 1.6 * power;
        Vec3 coil = point(0, 5.25 - 2.75 * power, 0);
        Vec3 die = point(0, 2.28, 0);
        ring(coil, radius, 0.08, 0xFFE6A5, 0.94);
        ring(die, 1.33, 0.1, GOLD, 0.64 + 0.33 * power);
        for (int i = 0; i < 15; i++) {
            double phase = (ready * 1.6 + random(i)) % 1;
            double angle = i * 2.4 - time * 0.16;
            Vec3 tip = polar(die, angle, 1.1 + (1 - phase) * radius, 3.8 * (1 - phase));
            stroke(tip, polar(tip, angle + 1.1, 0.55, 0.73), 0.04, 0,
                i % 3 == 0 ? GOLD : ELECTRIC, Math.sin(Math.PI * phase));
        }
        glow(die, 2.1 + power, GOLD, 0.32 + power * 0.5);
        atlas(LIGHTS, GL_ONE);
        field(coil, radius, time, 0.68 + 0.32 * power);
        field(die, 1.35, -time, power * 0.82);
        atlas(ATLAS, GL_ONE_MINUS_SRC_ALPHA);
    }

    static void drawRam(MachineModel model, MachineEntity actor, Projectile shot, float partial, double time) {
        double t = clamp((time - shot.fired) / shot.duration);
        model.ram(trajectory(actor, shot, partial, t), heading(actor, shot), size(t));
    }

    private static double heading(MachineEntity actor, Projectile shot) {
        return Math.toRadians(actor.viewYaw()) + Math.atan2(shot.dz, -shot.dx);
    }

    private static double size(double t) {
        return 0.45 + 0.55 * smooth(t * 4);
    }

    static void draw(MachineEntity actor, Projectile shot, float partial, double time) {
        Vec3 site = position(actor, shot, shot.duration, partial, 0.12);
        if (shot.finished < 0) {
            double t = clamp((time - shot.fired) / shot.duration);
            ImpactEffects.warning(site, t, shot.radius);
            Vec3 foot = trajectory(actor, shot, partial, t);
            Vec3 prior = trajectory(actor, shot, partial, Math.max(0, t - 0.21));
            falling(site, foot, prior, heading(actor, shot), t, time);
            return;
        }
        double age = time - shot.finished;
        if (age >= 0 && age < 28) quake(site, shot, heading(actor, shot), age);
    }

    private static Vec3 trajectory(MachineEntity actor, Projectile shot, float partial, double t) {
        // Reach the target column early, then accelerate vertically through the final ticks.
        double travel = t * (2 - t);
        double height = 0.19 + 8.9 * (1 - Math.pow(t, 6)) + 8.6 * t * (1 - t);
        return position(actor, shot, shot.duration * travel, partial, height);
    }

    private static void falling(Vec3 site, Vec3 foot, Vec3 prior, double phase, double t, double time) {
        Vec3 shadow = point(foot.xCoord, site.yCoord, foot.zCoord);
        ground(HALO, shadow, 4.1, 0, COPPER, 0.4 + t * 0.5);
        double size = size(t);
        Vec3 collar = foot.addVector(0, 1.74 * size, 0);
        Vec3 die = foot.addVector(0, 0.12 * size, 0);
        Vec3 cap = foot.addVector(0, 3.32 * size, 0);
        for (int i = 0; i < 4; i++) {
            double theta = phase + Math.PI / 4 + i * TAU / 4;
            Vec3 toe = polar(die, theta, 1.89 * size, 0);
            Vec3 shoulder = polar(collar, theta, 1.89 * size, 0);
            Vec3 rail = polar(collar, theta, 1.17 * size, 0);
            Vec3 top = polar(cap, theta, 1.17 * size, 0);
            Vec3 tail = polar(prior, theta, 0.98 * size, 3.45 + random(i) * 0.96);
            beam(toe, polar(die, theta + TAU / 4, 1.89 * size, 0), 0.065 * size, GOLD, 0.93);
            stroke(toe, shoulder, 0.039 * size, 0.039 * size, GOLD, 0.84);
            stroke(rail, top, 0.043 * size, 0.043 * size, ELECTRIC, 0.92);
            stroke(top, tail, 0.083 * size, 0, ELECTRIC, 0.65 * smooth(t * 4));
            glow(top, 0.45 * size, ELECTRIC, 0.91);
        }
        double descent = smooth((t - 0.57) / 0.41);
        if (descent > 0) {
            for (int i = 0; i < 13; i++) {
                double a = phase + i * 2.4;
                double r = (1.51 + random(i + 73) * 0.61) * size;
                Vec3 lead = polar(collar, a, r, 0);
                Vec3 wake = polar(prior, a + 0.35, r * 1.28, 2.2 + random(i) * 2.5);
                Vec3 knee = polar(along(lead, wake, 0.48), a + 1.71, 0.41, 0);
                int color = i % 4 == 0 ? 0xFFD570 : ELECTRIC;
                stroke(lead, knee, 0.094, 0.061, color, descent * 0.84);
                stroke(knee, wake, 0.061, 0, color, descent * 0.68);
                sprite(MIST, along(lead, wake, 0.31), 0.62, 1.76, 0, 0xACCDE6, descent * 0.24);
            }
            ring(shadow, 2.06 + 2.32 * (1 - descent), 0.11, 0xBCE7FF, 0.77 * descent);
        }
        ring(cap, 0.65 * size, 0.064, 0xD5F6FF, 0.92);
        glow(cap, 1.3 * size, ELECTRIC, 0.58);
        glow(die, 3.6 * size, GOLD, 0.36);
        atlas(LIGHTS, GL_ONE);
        field(collar, 2.03 * size, time, 0.91);
        field(cap, 1.28 * size, -time, 0.66);
        atlas(ATLAS, GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void quake(Vec3 site, Projectile shot, double angle, double age) {
        double heat = 1 - smooth((age - 6) / 21);
        double wave = clamp(age / 14);
        double radius = shot.radius * (0.54 + 1.63 * (1 - Math.pow(1 - wave, 3)));
        double pressure = 1 - smooth((age - 2.2) / 11.8);
        double power = shot.hit ? 1 : 0.66;
        ground(CHAR, site, shot.radius * 1.67, angle, 0x51352E, 0.85 * heat);
        ground(HALO, site, shot.radius * 1.39, 0, COPPER, 0.59 * pressure);
        if (pressure > 0) {
            dust(site, radius, wave, pressure * power);
            ring(site, radius, 0.074, 0xFFDC94, 0.8 * pressure * power);
            ring(site, radius * 0.82, 0.058, GOLD, 0.46 * pressure * power);
        }

        double roll = smooth((age - 0.53) / 4.12) * (1 - smooth((age - 6) / 15));
        if (roll > 0) {
            double ridge = shot.radius * (0.53 + 1.69 * (1 - Math.pow(1 - clamp(age / 17), 3)));
            Vec3 crest = site.addVector(0, 0.1 + 0.58 * wave, 0);
            Arsenal.contacts(GL_ONE_MINUS_SRC_ALPHA);
            Arsenal.PRESSURE.disc(crest, ridge / 0.57, angle, 1, 0xFFE5C1, 0.89 * roll * power);
            Arsenal.end();
        }

        // Grow the sampled UV radius with the disc. Cracks light up from inside without sliding.
        double front = 0.38 + 0.62 * (1 - Math.pow(1 - clamp(age / 5.5), 3));
        double cool = smooth((age - 3) / 17);
        int tint = 0xFF0000 | (int) (239 - cool * 191) << 8 | (int) (196 - cool * 183);
        atlas(LIGHTS, GL_ONE);
        groundDisc(site, shot.radius * 1.95 * front, angle, tint, power * heat, 0.25, 0.25, 2 * front);
        if (pressure > 0) {
            // The bright wavefront is 60% of the way from the tile centre to its edge.
            groundDisc(site, radius / 0.60, angle, 0xFFE9D4, 0.74 * pressure * power, 0.75, 0.25, 2);
            field(site.addVector(0, 0.32, 0), radius * 0.83, angle + age * 0.7,
                0.43 * power * (1 - smooth(age / 4.4)));
            burst(site.addVector(0, 0.84, 0), 5 + 2.5 * smooth(age / 3), 3.6, 0.77 * power * (1 - smooth(age / 5)));
        }
        atlas(ATLAS, GL_ONE_MINUS_SRC_ALPHA);
        Vec3 source = site.addVector(0, 0.49, 0);
        if (age < 9) jets(source, age, power);
        ImpactEffects.embers(source, age, 75, 7.3);
    }

    private static void dust(Vec3 site, double radius, double wave, double alpha) {
        for (int i = 0; i < 22; i++) {
            double a = i * 2.4;
            double height = 0.26 + (0.3 + random(i + 8)) * Math.sqrt(wave);
            Vec3 p = polar(site, a, radius * (0.71 + 0.26 * random(i)), height);
            sprite(MIST, p, 1.25 + wave, 0.64 + wave, a + 0.46 * wave, 0xDCAC86, 0.38 * alpha);
            if (i % 2 == 0) {
                Vec3 puff = polar(site, a, radius * (0.57 + 0.14 * random(i + 7)), height + 0.38);
                sprite(SMOKE, puff, 1.4 + wave, 0.6 + wave, a * 2, 0x98837A, 0.35 * alpha * smooth(wave * 4));
            }
        }
    }

    private static void jets(Vec3 source, double age, double power) {
        double progress = 1 - Math.pow(1 - age / 9, 3);
        double fade = (1 - smooth((age - 1.3) / 7.7)) * power;
        for (int i = 0; i < 23; i++) {
            double spread = (3.4 + 4.6 * random(i + 17)) * (0.4 + 0.6 * progress);
            double lift = (2.6 + 6.4 * random(i + 29)) * (0.53 + 0.47 * progress);
            Vec3 tip = polar(source, 2.4 * i, spread, lift);
            Vec3 root = along(source, tip, 0.25 + 0.66 * progress);
            double width = (0.046 + 0.155 * random(i + 63)) * fade;
            stroke(root, tip, width, 0, i % 3 == 0 ? 0xFF421C : GOLD, 0.91 * fade);
            stroke(root, along(root, tip, 0.68), 0.39 * width, 0, LIGHT, fade);
        }
    }

    static void contact(Vec3 p, double age) {
        sparks(p, GOLD, 29, 5.4, (age + 0.55) / 11.5);
        double flash = 1 - smooth(age / 4.8);
        if (flash > 0) {
            double width = 3.6 + 3.3 * (1 - Math.pow(1 - age / 4.8, 3));
            atlas(LIGHTS, GL_ONE);
            burst(p, width, width * 0.83, 0.92 * flash);
            field(p, 1.43 + 0.74 * age, -age, 0.43 * flash);
            atlas(ATLAS, GL_ONE);
            glow(p, 2.65, COPPER, 0.39 * flash);
            glow(p, 0.97, LIGHT, flash);
            sprite(BLUR, p, width * 0.86, 0.22, 0, 0xFFDB86, flash * 0.76);
            blend(GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    private static void field(Vec3 center, double radius, double time, double alpha) {
        groundDisc(center, radius / 0.61, time * 0.19, WHITE, alpha, 0.25, 0.75, 2);
    }

    private static void burst(Vec3 center, double width, double height, double alpha) {
        if (alpha <= 0) return;
        Vec3 a = screen(center, -width, height), b = screen(center, width, height);
        Vec3 c = screen(center, width, -height), d = screen(center, -width, -height);
        color(WHITE, alpha);
        textured(a, 0.502, 0.502); textured(b, 0.998, 0.502); textured(c, 0.998, 0.998);
        textured(c, 0.998, 0.998); textured(d, 0.502, 0.998); textured(a, 0.502, 0.502);
    }
}
