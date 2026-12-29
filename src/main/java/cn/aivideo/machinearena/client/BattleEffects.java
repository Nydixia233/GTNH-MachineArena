package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;

/** The server's combat clock drives every transient layer, including for late spectators. */
final class BattleEffects {
    static final int BREAK_TICK = 6;

    static void draw(MachineEntity actor, MachineShell shell, float partialTick) {
        float battlePartial = actor.combatPartial(partialTick);
        double time = actor.value(TIME) + battlePartial;
        boolean lost = actor.destroyed();
        double after = time - actor.value(FINISH);
        if (lost && after >= 72) return;
        double floor = actor.value(GROUND) - mix(actor.lastTickPosY, actor.posY, partialTick);
        Vec3 base = point(0, floor + 0.06, 0);
        double radius = actor.kind().markerRadius;

        glPushAttrib(GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT | GL_CURRENT_BIT | GL_DEPTH_BUFFER_BIT
            | GL_TEXTURE_BIT | GL_LIGHTING_BIT);
        try {
            glDisable(GL_LIGHTING);
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            glShadeModel(GL_SMOOTH);
            bind();
            MachineEntity other = actor.rival();
            double outgoing = time - actor.value(SPECIAL);
            double incoming = other == null ? 100 : time - other.value(SPECIAL);
            if (lost ? after < BREAK_TICK : actor.kind() == Machine.HAMMER || actor.value(CHILL) > 0
                    || outgoing < 16 || incoming < 16) {
                surfaces(actor, other, shell, partialTick, battlePartial, lost, after, outgoing, incoming);
            }

            glBegin(GL_TRIANGLES);
            try {
                flat();
                if (!lost || after < BREAK_TICK) {
                    marker(actor, base, radius, actor.value(SIDE) == 1 ? ArenaUi.GOLD : ArenaUi.BLUE);
                    if (time >= 0 && other != null) combat(actor, other, time, partialTick, battlePartial, radius, base);
                }
                if (lost) ImpactEffects.destruction(actor, after, radius, base);
            } finally {
                glEnd();
            }
        } finally {
            glPopAttrib();
        }
    }

    private static void surfaces(MachineEntity actor, MachineEntity other, MachineShell shell, float worldPartial, float partial,
                                 boolean lost, double after, double outgoing, double incoming) {
        glPushMatrix();
        try {
            glRotated(-mix(actor.prevRotationYaw, actor.rotationYaw, worldPartial), 0, 1, 0);
            glBegin(GL_TRIANGLES);
            try {
                if (lost) {
                    shell.seams(after);
                    return;
                }
                if (actor.value(CHILL) > 0) {
                    double remaining = actor.value(CHILL) - partial;
                    shell.ice(contact(other), Duel.FREEZE_TICKS - remaining, smooth(remaining / 9));
                }
                blend(GL_ONE);
                if (actor.kind() == Machine.HAMMER) {
                    shell.light(point(0, 9.5, 0), 7.4, 0xBCCDE9, 0.22);
                }
                if (outgoing >= 0 && outgoing < 16) {
                    double light = 1 - smooth((outgoing - 4) / 12);
                    switch (actor.kind()) {
                        case HAMMER: shell.light(point(0, 2.4, 0), 4.6, 0xFF791D, 0.49 * light); break;
                        case CRYO: shell.light(CryoEffects.outlet(actor), 3.2, 0x66D5FF, 0.56 * light); break;
                        case CUTTER: shell.light(point(0.5, 1, 0), 2.8, 0x5EFC48, 0.27 * light); break;
                        case ARC: shell.light(point(-2, 9.5, 3), 4.2, 0x9165FF, 0.41 * light); break;
                    }
                }
                if (other != null && incoming >= 0 && incoming < 16) {
                    double light = 1 - smooth((incoming - 5) / 11);
                    switch (other.kind().skill) {
                        case JET: shell.light(contact(other), 3.6, 0x7CD4FF, 0.64 * light); break;
                        case SLASH: shell.light(contact(other), 3.2, 0xFF6312, 0.58 * light); break;
                        case ARC: shell.light(contact(other), 4.7, 0x9775FF, 0.63 * light); break;
                        case SLAM: shell.light(point(0, 0, 0), 4.8, 0xFF8A1D, 0.21 * light); break;
                    }
                }
                blend(GL_ONE_MINUS_SRC_ALPHA);
            } finally {
                glEnd();
            }
        } finally {
            glPopMatrix();
        }
    }

    private static Vec3 contact(MachineEntity source) {
        if (source == null) return point(0, 2, 0);
        for (Projectile shot : source.shots()) {
            if (shot.part > 0 && shot.hit && shot.finished == source.value(SPECIAL)) {
                return point(shot.contactX, 2.2, shot.contactZ);
            }
        }
        return point(0, 2, 0);
    }

    private static void marker(MachineEntity actor, Vec3 floor, double r, int color) {
        ground(HALO, floor, r * 2.26, 0, color, 0.28);
        ring(floor, r, r, 0x050A14, 0.48);
        ring(floor, r, 0.44, color, 0.19);
        ring(floor, r, 0.15, color, 0.96);
        double yaw = Math.toRadians(mix(actor.prevRotationYaw, actor.rotationYaw, 0.5)) + Math.PI / 2;
        band(floor, r + 0.29, 0.3, yaw - 0.29, 0.58, color, 0.95);
        if (actor.dodge() > 0) {
            double vx = actor.posX - actor.lastTickPosX;
            double vz = actor.posZ - actor.lastTickPosZ;
            double width = r * 0.70 / Math.max(0.1, Math.hypot(vx, vz));
            double burst = Math.min(1, actor.dodge() / 4.0);
            band(floor, r + 0.43, 0.24, Math.atan2(-vz, -vx) - 0.9, 1.8, LIGHT, burst * 0.94);
            for (int i = -1; i <= 1; i++) {
                Vec3 foot = floor.addVector(-i * width * vz - vx * width, 0.05, i * width * vx - vz * width);
                Vec3 tail = foot.addVector(-vx * 8, 0, -vz * 8);
                stroke(foot, tail, 0.38, 0, color, 0.69 * burst);
                stroke(foot, tail, 0.089, 0, LIGHT, 0.89 * burst);
                glow(foot, 1.43, color, 0.68 * burst);
            }
        }
        for (int i = 0; i < 8; i++) {
            double angle = i * TAU / 8;
            band(floor, r + 0.13, 0.12, angle, 0.28, color, 0.95);
            band(floor, r + 0.13, 0.12, angle + 0.31, 0.035, LIGHT, 0.94);
        }
    }

    private static void combat(MachineEntity actor, MachineEntity other, double time,
                               float partial, float battlePartial, double r, Vec3 base) {
        if (actor.value(STUN) > 0) stunned(actor, time);
        if (actor.value(CHILL) > 0) CryoEffects.frozen(actor, time, battlePartial, r, base);

        if (time > Duel.OVERCLOCK && actor.value(RESULT) == 0) {
            double pulse = (time - Duel.OVERCLOCK) % 40;
            double opacity = 0.56 * (1 - smooth(pulse / 18));
            ring(base, r + pulse * 0.046, 0.11, 0xFF7825, opacity);
            for (int i = 0; i < 3; i++) {
                band(base, r - 0.24, 0.085, time * 0.048 + i * TAU / 3, 0.55, 0xFFB05D, 0.79);
            }
        }

        if (actor.value(CAST) == Duel.SPECIAL && actor.released() == 0) {
            double ready = clamp(1 - (actor.value(WINDUP) - battlePartial) / actor.kind().skill.windup);
            charge(actor, ready, time, r, base);
        }
        for (Projectile shot : actor.shots()) FlightEffects.draw(actor, other, shot, partial, time, base);
    }

    private static void charge(MachineEntity actor, double ready, double time, double r, Vec3 base) {
        for (int i = 0; i < 3; i++) {
            band(base, r * (1.13 - ready * 0.48), 0.13, time * 0.095 + i * TAU / 3, 1.29,
                actor.kind().color, 0.8);
        }
        switch (actor.kind().skill) {
            case SLAM: ImpactEffects.windup(base, ready, time); break;
            case JET: CryoEffects.intake(actor, base, ready, time); break;
            case SLASH: CuttingEffects.spin(actor, time, ready); break;
            case ARC: ArcEffects.charge(actor, time, ready); break;
        }
    }

    private static void stunned(MachineEntity actor, double time) {
        Vec3 top = point(0, actor.height + 0.33, 0);
        ring(top, 0.97, 0.07, 0xFFC648, 0.93);
        for (int i = 0; i < 3; i++) {
            Vec3 star = polar(top, i * TAU / 3 + time * 0.19, 0.94, 0.09);
            flash(star, 0.48, 0xFFCA3E, 1);
            fleck(star, 0.15, 0, 0xFFFFB0, 1);
        }
    }

    static Vec3 controller(MachineEntity entity) {
        switch (entity.kind()) {
            case CUTTER: return local(entity, -2, 1.5, 1.86);
            case CRYO: return local(entity, 0, 1.5, 3.86);
            case ARC: return local(entity, -2, 3.5, 8.86);
            default: return local(entity, 0, 1.5, 1.86);
        }
    }
}
