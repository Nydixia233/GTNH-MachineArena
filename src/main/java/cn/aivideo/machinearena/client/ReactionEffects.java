package cn.aivideo.machinearena.client;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.CombatEvent;
import cn.aivideo.machinearena.MachineEntity;

import static cn.aivideo.machinearena.client.FxGeometry.*;

/** The tool, its attachment and the contact all share the simulation clock. */
final class ReactionEffects {
    private ReactionEffects() {}

    static void draw(MachineEntity actor, Vec3 floor, double radius, double yaw, float partial) {
        CombatEvent event = actor.latestEvent(CombatEvent.KEEP);
        if (event == null) return;
        for (CombatEvent previous : actor.events()) {
            if (previous != event && (previous.type == CombatEvent.Type.FRAY
                    || previous.type == CombatEvent.Type.SEVER)) {
                drawEvent(actor, floor, radius, yaw, partial, previous);
            }
        }
        drawEvent(actor, floor, radius, yaw, partial, event);
    }

    private static void drawEvent(MachineEntity actor, Vec3 floor, double radius, double yaw, float partial,
                                  CombatEvent event) {
        double age = actor.value(MachineEntity.TIME) - event.tick + actor.combatPartial(partial);
        double fade = 1 - smooth((age - 6) / 9);
        if (age < 0 || fade <= 0) return;
        int color = event.type.color;
        Vec3 at = point(actor.worldX(event.x, event.z) - actor.renderX(partial), floor.yCoord,
            actor.worldZ(event.x, event.z) - actor.renderZ(partial));
        if (event == actor.latestEvent(CombatEvent.KEEP) && actor.dodge() > 0 && actor.hasEvent(CombatEvent.Type.ARMOR, 10)) {
            // The two ice tracks point along actual travel, including a slide against the rail.
            double heading = Math.atan2(actor.lastTickPosZ - actor.posZ, actor.lastTickPosX - actor.posX);
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 edge = polar(floor, heading + sign * Math.PI * 0.5, 1.55, 0.12);
                stroke(edge, polar(edge, heading, 5, 0), 0.26, 0, 0x72DFFF, 0.72);
                for (int i = 0; i < 5; i++) {
                    Vec3 start = polar(edge, heading, 1 + i * 0.76, 0.04);
                    shard(start, polar(start, heading, 0.53, 0.54 * random(i + 3)), 0.16, 0.75);
                }
            }
        }
        switch (event.type) {
            case BRACE: case REFRACT:
                // Visible outside the overlapping machine fronts even after a two-tick shield.
                for (int side = -1; side <= 1; side += 2) {
                    double arc = yaw + side * 1.44;
                    Vec3 p = polar(floor, arc, radius + 0.38, 0.5);
                    Vec3 q = polar(floor, arc, radius + 0.71, 3.3 + fade);
                    beam(p, q, 0.095, color, fade);
                    band(p.addVector(0, 0.4, 0), 0.69, 0.13, arc - 1.17, 2.34, LIGHT, fade);
                    flash(q, 0.92, color, fade);
                }
                break;
            case CALIBRATE: case GLIDE: case RUSH: case VENT:
            case SIDECUT:
                double theta = Math.atan2(at.zCoord, at.xCoord);
                for (int i = -1; i <= 1; i += 2) {
                    Vec3 a = polar(floor, theta + i * Math.PI * 0.5, 1.38, 0.51);
                    Vec3 b = polar(a, theta, age < 2 ? 3.2 : -6.5, 0.09);
                    stroke(a, b, 0.39, 0, color, 0.75 * fade);
                    stroke(a, b, 0.083, 0.022, LIGHT, fade);
                    band(floor, radius + 0.41, 0.26, theta + i * 0.76 - 0.57, 1.14, color, fade);
                }
                break;
            case SHIELD: case CAPACITOR: case RETURN_FIRE: case INSULATE: case RESIST:
                for (int i = 0; i < 3; i++) {
                    Vec3 tip = local(actor, i - 3, 10.36, i == 1 ? 2 : 4);
                    double t = smooth(age / 10);
                    if (event.type == CombatEvent.Type.INSULATE) t = 1 - t;
                    ring(tip.addVector(0, t, 0), 0.42 + t * 1.37, 0.15, color, fade);
                    Vec3 arc = polar(tip, i * 2.4 + age * 0.52, 1.75, t * 1.8);
                    beam(tip, arc, 0.09, color, 0.74 * fade);
                    flash(tip, 1.2, color, fade);
                }
                break;
            case LOCK: case ABSORB:
                for (int i = 0; i < 4; i++) {
                    double a = yaw + i * TAU / 4;
                    Vec3 pin = polar(floor, a, radius + 1 - smooth(age / 4), 0.19);
                    stroke(pin, polar(floor, a, radius * 0.72, 2.25), 0.39, 0.24, color, fade);
                    band(floor, radius + 0.31, 0.36, a - 0.5, 1, LIGHT, fade);
                }
                break;
            case ARMOR:
                if (age < 12) for (int i = 0; i < 10; i++) {
                    double a = yaw + TAU * i / 10;
                    Vec3 root = polar(floor, a, radius + 0.05, 0.08);
                    crystal(root, a, (1.9 + random(i) * 1.67) * smooth((age + 1) / 3), 0.81, fade);
                }
                break;
            case SHATTER:
                for (int i = 0; i < 17; i++) {
                    double a = yaw + i * 2.4;
                    Vec3 chip = polar(floor, a, radius + 0.22 * age, 0.49 + random(7 + i) * 2.56);
                    shard(chip, polar(chip, a, 0.69, 0.63 - age * 0.13), 0.27, fade);
                }
                break;
            case REEL:
                if (age < 10) {
                    Vec3 hook = at.addVector(0, 2.05, 0);
                    Vec3 spool = local(actor, 0, 1.6, 0);
                    stroke(spool, hook, 0.175, 0.15, 0x875135, fade);
                    stroke(spool, hook, 0.067, 0.064, LIGHT, fade);
                    flash(along(hook, spool, (age % 4) / 4), 0.78, color, fade);
                    ring(at, 1.52, 0.22, color, fade);
                }
                break;
            case RECALL:
                ring(local(actor, 0, 4.14, -0.5), 1.2, 0.17, color, fade);
                break;
            case FRAY:
                sparks(at.addVector(0, 1.7, 0), color, 12, 2.4, smooth(age / 9));
                ring(at, 1.3, 0.12, color, fade);
                break;
            case BRITTLE:
                ring(at, 3.2, 0.25, color, fade);
                for (int i = 0; i < 10; i++) {
                    Vec3 foot = polar(at, i * TAU / 10, 2.8, 0);
                    shard(foot, foot.addVector(0, 2 + random(i) * 2, 0), 0.38, fade);
                }
                break;
            case FRACTURE: case DISCHARGE:
                flash(at.addVector(0, 2, 0), 3.6 * fade, color, fade);
                sparks(at.addVector(0, 1.8, 0), color, 24, 5, smooth(age / 12));
                break;
            case ESCAPE:
                sparks(at.addVector(0, 1.8, 0), color, 24, 5, smooth(age / 12));
                ring(at, radius + age * 0.24, 0.3, color, fade);
                break;
            case SEVER:
            case INTERCEPT:
                Vec3 hit = at.addVector(0, 2.47, 0);
                double t = smooth(age / 12);
                ring(at, 0.72 + 2.18 * t, 0.25, color, fade);
                flash(hit, 2.75 * (1 - t), LIGHT, fade);
                sparks(hit, color, 19, 3.9, t);
                for (int i = 0; i < 4; i++) {
                    double a = i * Math.PI * 0.5 + 0.6;
                    Vec3 arm = screen(hit, Math.cos(a) * 2.04, Math.sin(a) * 2.04);
                    stroke(hit, arm, 0.18, 0, color, fade);
                }
                break;
        }
    }
}
