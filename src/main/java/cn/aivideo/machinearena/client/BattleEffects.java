package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.Clash;
import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.StructureProfile;
import cn.aivideo.machinearena.Weapon;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Rules;

/** The server's combat clock drives every transient layer, including for late spectators. */
final class BattleEffects {
    static final int BREAK_TICK = 6;

    private static int wear(MachineEntity actor) {
        int percent = actor.value(HP) * 100, max = actor.kind().health;
        if (actor.rules() == Rules.REWORK) {
            if (percent <= max * 10) return 4;
            if (percent <= max * 25) return 3;
            if (percent <= max * 50) return 2;
            return percent <= max * 75 ? 1 : 0;
        }
        if (percent <= max * 12) return 3;
        if (percent <= max * 30) return 2;
        return percent <= max * 60 ? 1 : 0;
    }

    static void draw(MachineEntity actor, MachineShell shell, float partialTick, Mechanism motor,
                     float bearing, float pitch) {
        float battlePartial = actor.combatPartial(partialTick);
        double time = actor.value(TIME) + battlePartial;
        boolean lost = actor.destroyed();
        double after = time - actor.value(FINISH);
        if (lost && after >= 72) return;
        double floor = actor.value(GROUND) - actor.renderY(partialTick);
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
            Projectile slam = HammerEffects.incoming(other);
            Vec3 impact = slam != null && slam.hit && incoming >= 0 && incoming < 12
                ? shell.impactSurface(slam.contactX, slam.contactZ) : null;
            boolean enhanced = actor.rules() == Rules.REWORK;
            int stage = lost && !enhanced ? 0 : wear(actor);
            if (lost ? after < BREAK_TICK : motor != null || stage > 0 || actor.kind().weapon == Weapon.HAMMER || actor.value(CHILL) > 0
                    || outgoing < 16 || incoming < 16) {
                if (enhanced) {
                    float yaw = actor.renderYaw(partialTick);
                    orient(partialTick, bearing - yaw, pitch);
                }
                surfaces(actor, other, shell, partialTick, battlePartial, lost, after, outgoing, incoming, stage, impact, motor);
                if (enhanced) orient(partialTick, bearing, pitch);
            }

            glBegin(GL_TRIANGLES);
            try {
                flat();
                if (!lost || after < BREAK_TICK) {
                    // The second fighter's dark base otherwise paints over the first fighter's warning and cracks.
                    double pressure = slam == null ? 0 : smooth((time - slam.fired) / 3)
                        * (1 - smooth((time - slam.fired - slam.duration - 7) / 11));
                    marker(actor, base, radius, actor.value(SIDE) == 1 ? ArenaUi.GOLD : ArenaUi.BLUE, pressure, partialTick);
                    if (stage > 0) shell.exhaust(actor, stage, time);
                    if (time >= 0 && other != null) combat(actor, other, time, partialTick, battlePartial, radius, base);
                    if (impact != null) HammerEffects.contact(local(actor, impact), incoming);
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
                                 boolean lost, double after, double outgoing, double incoming, int stage, Vec3 impact,
                                 Mechanism motor) {
        glPushMatrix();
        try {
            glRotated(-actor.renderYaw(worldPartial), 0, 1, 0);
            if (motor != null) motor.pose();
            glBegin(GL_TRIANGLES);
            try {
                flat();
                boolean enhanced = actor.rules() == Rules.REWORK;
                double time = actor.value(TIME) + partial;
                if (stage > 0) shell.scorches(stage, enhanced, time);
                if (lost) {
                    shell.seams(after);
                    return;
                }
                if (actor.value(CHILL) > 0) {
                    double remaining = actor.value(CHILL) - partial;
                    if (actor.rules() == Rules.REWORK) {
                        double elapsed = actor.value(TIME) - actor.value(HIT) + partial;
                        shell.ice(contact(other), 3.5 + elapsed * 3.1, smooth(remaining / 4.5));
                    } else {
                        shell.ice(contact(other), Duel.FREEZE_TICKS - remaining, smooth(remaining / 9));
                    }
                }
                blend(GL_ONE);
                if (motor != null) {
                    motor.outside();
                    if (other != null) shell.contact(actor, other, time);
                }
                if (actor.kind().weapon == Weapon.HAMMER) {
                    shell.light(point(0, 9.5, 0), 7.4, 0xBCCDE9, 0.22);
                }
                if (outgoing >= 0 && outgoing < 16) {
                    double light = 1 - smooth((outgoing - 4) / 12);
                    switch (actor.kind().weapon) {
                        case HAMMER: shell.light(point(0, 2.4, 0), 4.6, 0xFF791D, 0.49 * light); break;
                        case FROST: shell.light(CryoEffects.outlet(actor), 3.2, 0x66D5FF, 0.56 * light); break;
                        case BLADE: shell.light(point(0.5, 1, 0), 2.8, 0x5EFC48, 0.27 * light); break;
                        case ARC: shell.light(point(-2, 9.5, 3), 4.2, 0x9165FF, 0.41 * light); break;
                        default:
                            StructureProfile s = actor.kind().structure;
                            shell.light(point(s.frontX, s.frontY, s.frontZ), 3.8, actor.kind().color, 0.55 * light);
                            break;
                    }
                }
                if (other != null && incoming >= 0 && incoming < 16) {
                    double light = 1 - smooth((incoming - 5) / 11);
                    switch (other.kind().weapon) {
                        case FROST: shell.light(contact(other), 3.6, 0x7CD4FF, 0.64 * light); break;
                        case BLADE: shell.light(contact(other), 3.2, 0xFF6312, 0.58 * light); break;
                        case ARC: shell.light(contact(other), 4.7, 0x9775FF, 0.63 * light); break;
                        case HAMMER:
                            if (impact != null) {
                                shell.light(impact, 5.2, 0xFF932B, 0.67 * (1 - smooth(incoming / 9)));
                            } else if (!HammerEffects.usesRam(other)) {
                                shell.light(point(0, 0, 0), 4.8, 0xFF8A1D, 0.21 * light);
                            }
                            break;
                        default: shell.light(contact(other), 3.6, other.kind().color, 0.6 * light); break;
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
            if (shot.shape == AttackShape.SPRAY && shot.contactTick >= 0 && shot.contactTick == source.value(STRIKE)) {
                return point(shot.contactX, 2.2, shot.contactZ);
            }
            if (shot.part > 0 && (shot.hit && shot.finished == source.value(SPECIAL)
                    || shot.contactTick >= 0 && shot.contactTick == source.value(SPECIAL))) {
                return point(shot.contactX, 2.2, shot.contactZ);
            }
        }
        return point(0, 2, 0);
    }

    private static void marker(MachineEntity actor, Vec3 floor, double r, int color, double pressure, float partial) {
        MachineEntity other = actor.rules() == Rules.REWORK ? actor.rival() : null;
        double room = other == null ? r + 1 : actor.renderDistance(other, partial)
            * actor.kind().markerRadius / (actor.kind().markerRadius + other.kind().markerRadius);
        r = Math.min(r, room);
        ground(HALO, floor, r * 2.26, 0, color, 0.28 * (1 - pressure));
        ring(floor, r, r, 0x050A14, 0.48 * (1 - pressure));
        ring(floor, r, 0.44, color, 0.19 * (1 - pressure));
        ring(floor, r, 0.15, color, 0.96 - 0.56 * pressure);
        double yaw = Math.toRadians(actor.renderYaw(other != null ? partial : 0.5f)) + Math.PI / 2;
        band(floor, r + 0.29, 0.3, yaw - 0.29, 0.58, color, 0.95 * smooth((room - r) / 0.45));
        if (actor.guard() > 0) shield(actor, floor, r, yaw);
        if (actor.ricochet()) reaction(actor, floor, r, yaw);
        ReactionEffects.draw(actor, floor, r, yaw, partial);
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

    private static void reaction(MachineEntity actor, Vec3 floor, double radius, double yaw) {
        Clash.Cue cue = actor.reaction();
        if (cue == Clash.Cue.STORED || cue == Clash.Cue.RIPOSTE) {
            Vec3 core = local(actor, 0, 4.65, 2.25);
            flash(core, 1.18, 0xFFBA39, 0.84);
            band(floor, radius, 0.33, yaw - 1.36, 2.72, 0xFFBE39, 0.96);
            return;
        }
        if (cue != Clash.Cue.BRACE && cue != Clash.Cue.PRISM && cue != Clash.Cue.REFRACT) return;
        boolean brace = cue == Clash.Cue.BRACE;
        boolean hit = cue == Clash.Cue.REFRACT;
        int tint = brace ? 0xFFB32C : 0x61E6FF;
        double spread = brace ? 1.14 : 1.68;
        double height = hit ? 1.55 : 3.65;
        double r = radius + 0.06;
        blend(GL_ONE);
        for (int i = 0; i < 6; i++) {
            double a = yaw - spread + i * spread / 3;
            double b = a + spread / 3 - 0.03;
            Vec3 l = polar(floor, a, r, 0.38);
            Vec3 m = polar(floor, b, r, 0.38);
            Vec3 n = polar(floor, b, r * 0.95, height);
            Vec3 u = polar(floor, a, r * 0.95, height);
            quad(BLUR, l, m, n, u, tint, hit ? 0.52 : 0.25);
            stroke(l, u, 0.066, 0.04, tint, 0.89);
            stroke(u, n, 0.11, 0.11, tint, 0.96);
        }
        blend(GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void shield(MachineEntity actor, Vec3 floor, double radius, double yaw) {
        boolean furnace = actor.kind().weapon == Weapon.ARC;
        double opacity = smooth(actor.guard() / 4.0);
        double hit = 1 - smooth((actor.value(TIME) - actor.value(HIT)) / 5.0);
        int tint = furnace ? 0x79CAFF : actor.kind().color;
        double reach = radius + 0.32;
        double height = actor.kind().height * (furnace ? 0.74 : 0.44);
        double spacing = TAU / 16;
        blend(GL_ONE);
        for (int i = -8; i < 8; i++) {
            double angle = yaw + i * spacing;
            double light = (0.62 + 0.31 * Math.cos(angle - yaw)) * opacity;
            double power = 0.69 + hit * 0.31;
            Vec3 a = polar(floor, angle + 0.012, reach, 0.33);
            Vec3 b = polar(floor, angle + spacing - 0.012, reach, 0.33);
            Vec3 c = polar(floor, angle + spacing - 0.026, reach * 0.97, height);
            Vec3 d = polar(floor, angle + 0.026, reach * 0.97, height);
            quad(BLUR, a, b, c, d, tint, light * (0.22 + 0.36 * hit));
            stroke(a, b, 0.12, 0.12, tint, light);
            stroke(d, c, 0.086, 0.086, tint, light * power);
            stroke(a, d, 0.051, 0.024, tint, light * power);
            if (i % 2 == 0) glow(a, 0.74 + hit, tint, light);
        }
        blend(GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void hydraulics(MachineEntity actor, Vec3 floor, double radius, float partial) {
        int phase = actor.hydraulicPhase();
        if (phase < 7) {
            double squeeze = smooth((phase - 1 + partial) / 6.0);
            double reach = radius + 0.3 + (1 - squeeze) * 1.55;
            Vec3 rim = floor.addVector(0, 0.16 + squeeze * 0.55, 0);
            for (int part = 0; part < 6; part++) {
                double angle = part * TAU / 6;
                band(rim, reach, 0.22, angle, 0.79, 0xFFAA38, 0.72 + squeeze * 0.22);
                band(rim, reach + 0.08, 0.065, angle, 0.79, 0xFFF1B4, squeeze);
            }
            return;
        }

        // The shell faces the opponent. The exhaust follows the actual path instead.
        double dx = actor.posX - actor.lastTickPosX;
        double dz = actor.posZ - actor.lastTickPosZ;
        double length = Math.hypot(dx, dz);
        if (length < 1e-6) return;
        dx /= length;
        dz /= length;
        for (int side = -1; side <= 1; side += 2) {
            double lateral = side * radius * 0.58;
            Vec3 nozzle = floor.addVector(-dx * 1.9 - dz * lateral, 1.18, -dz * 1.9 + dx * lateral);
            Vec3 tail = nozzle.addVector(-5.4 * dx, -0.62, -5.4 * dz);
            stroke(nozzle, tail, 0.44, 0.02, 0xFFAE4B, 0.72);
            stroke(nozzle, tail, 0.18, 0.01, 0xFFF6D7, 0.92);
            glow(nozzle, 1.6, 0xFFC169, 0.66);
        }
    }

    private static void combat(MachineEntity actor, MachineEntity other, double time,
                               float partial, float battlePartial, double r, Vec3 base) {
        if (actor.hydraulicPhase() != 0) hydraulics(actor, base, r, battlePartial);
        if (actor.value(STUN) > 0) stunned(actor, time);
        if (actor.value(CHILL) > 0) CryoEffects.frozen(actor, time, battlePartial, r, base);
        if (actor.rules() == Rules.REWORK && other.kind().weapon == Weapon.FROST) {
            CryoEffects.shatter(actor, base, time - other.value(PASSIVE) - 1.6);
        }
        if (actor.bound() > 0) IndustrialEffects.snared(actor, base, time, other.kind().color);
        double escape = time - actor.lastGraze();
        if (actor.lastGraze() >= 0 && escape < 14) {
            double progress = smooth(escape / 14);
            double alpha = 1 - progress;
            for (int i = 0; i < 3; i++) {
                double start = i * TAU / 3 + progress * 1.08;
                double reach = r + 0.46 + progress * 1.8;
                band(base, reach, 0.19, start, 1.54, 0x6DFFDA, alpha);
                band(base, reach, 0.073, start + 0.36, 1.18, LIGHT, alpha);
                flash(polar(base, start + 1.54, reach, 0.12), 0.48, 0x83FFE3, alpha);
            }
        }

        if (time > Duel.OVERCLOCK && actor.value(RESULT) == 0) {
            double pulse = (time - Duel.OVERCLOCK) % 40;
            double opacity = 0.56 * (1 - smooth(pulse / 18));
            ring(base, r + pulse * 0.046, 0.11, 0xFF7825, opacity);
            for (int i = 0; i < 3; i++) {
                band(base, r - 0.24, 0.085, time * 0.048 + i * TAU / 3, 0.55, 0xFFB05D, 0.79);
            }
        }

        if (actor.value(CAST) == Duel.SPECIAL && actor.released() == 0) {
            double ready = clamp(1 - (actor.value(WINDUP) - battlePartial) / actor.rules().windup(actor.kind()));
            charge(actor, ready, time, r, base);
        }
        if (actor.boost() > 0) ReworkEffects.overdrive(actor, base, r, time);
        for (Projectile shot : actor.shots()) {
            if (shot.shape == AttackShape.LEGACY) {
                FlightEffects.draw(actor, other, shot, partial, time, base);
            } else {
                ReworkEffects.draw(actor, other, shot, partial, time, base);
            }
        }
    }

    private static void charge(MachineEntity actor, double ready, double time, double r, Vec3 base) {
        for (int i = 0; i < 3; i++) {
            band(base, r * (1.13 - ready * 0.48), 0.13, time * 0.095 + i * TAU / 3, 1.29,
                actor.kind().color, 0.8);
        }
        if (actor.rules() == Rules.REWORK) {
            switch (actor.kind().weapon) {
                case DISC: FlywheelEffects.windup(actor, ready, time); return;
                case LASER: OpticalEffects.windup(actor, ready, time); return;
                case WIRE: CableEffects.windup(actor, ready, time); return;
                default: break;
            }
        }
        switch (actor.kind().weapon) {
            case HAMMER:
                if (HammerEffects.usesRam(actor)) HammerEffects.charge(ready, time);
                else ImpactEffects.windup(base, ready, time);
                break;
            case FROST: CryoEffects.intake(actor, base, ready, time); break;
            case BLADE: CuttingEffects.spin(actor, time, ready); break;
            case ARC: ArcEffects.charge(actor, time, ready); break;
            default: IndustrialEffects.prime(actor, ready, time); break;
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
        StructureProfile shape = entity.kind().structure;
        return local(entity, shape.frontX, shape.frontY, shape.frontZ);
    }
}
