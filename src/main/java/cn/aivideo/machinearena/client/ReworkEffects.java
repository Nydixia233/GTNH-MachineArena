package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FlightEffects.position;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.Loadout;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;

/** Draw in arena coordinates. A late viewer needs only the two poses and current attack snapshots. */
final class ReworkEffects {
    private static final int MOLTEN = 0xFF892A;
    private static final int EDGE = 0x83FF63;

    static void draw(MachineEntity actor, MachineEntity other, Projectile shot, float partial, double time, Vec3 base) {
        double age = time - shot.fired;
        if (shot.shape == AttackShape.GRID && age < 0) {
            CableEffects.warning(actor, shot, partial, smooth(1 + age / Loadout.WIRE.windup));
            return;
        }
        if (shot.shape == AttackShape.ICE && age < 0 && shot.variant < 0) {
            Vec3 center = position(actor, shot, 0, partial, 0.095);
            double ready = smooth(1 - age / shot.variant);
            ring(center, shot.radius, 0.09, actor.kind().color, 0.45 + 0.4 * ready);
            ring(center, shot.radius * (0.25 + 0.75 * ready), 0.06, LIGHT, 0.6);
            return;
        }
        if (age < 0) return;
        if (shot.shape == AttackShape.SLAM) {
            HammerEffects.draw(actor, shot, partial, time);
            return;
        }
        double after = age - shot.duration;
        double height = actor.kind().weapon.height;
        int tint = actor.kind().color;
        if (shot.shape.field()) {
            FieldEffects.draw(actor, other, shot, partial, age, time, base);
            return;
        }
        Vec3 origin = position(actor, shot, 0, partial, 0.11);
        Vec3 end = position(actor, shot, shot.duration, partial, 0.11);
        double heading = Math.atan2(end.zCoord - origin.zCoord, end.xCoord - origin.xCoord);
        Vec3 side = point(-Math.sin(heading), 0, Math.cos(heading));
        switch (shot.shape) {
            case MALLET:
                hammer(actor, end, shot, after);
                break;
            case SWEEP: case ECHO: case CROSS:
                blade(origin, heading, shot, after);
                break;
            case BOLT:
                if (shot.intercepted) return;
                double fade = shot.finished < 0 ? 1 : 1 - smooth((time - shot.finished) / 3.5);
                if (fade > 0) {
                    Vec3 tip = position(actor, shot, age, partial, height);
                    Vec3 tail = position(actor, shot, age - 5, partial, height + 0.8);
                    ArcEffects.pulse(tail, tip, time, fade, shot.part < 0);
                }
                break;
            case STORM:
                ArcEffects.strike(actor, end, shot.part, after, time, shot.radius);
                break;
            case DISC_OUT: case DISC_BACK:
                if (shot.intercepted && shot.shape == AttackShape.DISC_OUT) return;
                if (after < 0 && actor.value(RESULT) == 0) disc(actor, shot, partial, age, time, base);
                break;
            case SPRAY:
                spray(actor, base, heading, shot, age, time);
                break;
            case ROTOR:
                if (after < 5) FieldEffects.rotor(base, shot.radius, age * 0.31 * shot.variant, 1 - smooth(after / 5));
                break;
            case WHIP:
                whip(origin, heading, shot, age, time);
                break;
            case BEAM: case ETCH:
                OpticalEffects.laser(actor, origin, end, side, shot, age, time);
                break;
            default: break;
        }
        if (!shot.hit || shot.contactTick < 0) return;
        double since = time - shot.contactTick;
        if (since < 0 || since > 9) return;
        Vec3 contact = contact(actor, other, shot, partial);
        double strength = shot.part > 0 || actor.value(PASSIVE) == shot.contactTick ? 1.4 : 0.87;
        if (actor.kind().kit == Loadout.CUTTER) {
            int edge = shot.variant < 0 ? 1 : 3;
            CuttingEffects.impact(actor, contact, side, edge, since);
            if (shot.shape == AttackShape.CROSS) CuttingEffects.impact(actor, contact, side, 1, since);
            filings(contact, side, edge, since);
        } else {
            flash(contact, strength * 1.36, tint, 1 - smooth(since / 7));
            sparks(contact, tint, shot.part > 0 ? 23 : 12, strength * 2.6, since / 9);
            if (shot.shape == AttackShape.ETCH) OpticalEffects.etch(contact, side, since);
            if (shot.shape.disc()) {
                double angle = Math.atan2(contact.zCoord - origin.zCoord, contact.xCoord - origin.xCoord);
                FlywheelEffects.shavings(contact, angle, since, shot.part > 0);
            }
        }
    }

    private static void filings(Vec3 contact, Vec3 side, int edge, double since) {
        double pulse = 1 - smooth((since - 0.6) / 4.7);
        if (pulse <= 0) return;
        double reach = 2.6 + 2.9 * (1 - Math.pow(1 - since / 5.3, 3));
        Vec3 tip = offset(contact, scaled(side, edge == 1 ? reach : -reach)).addVector(0, 0.68 * reach - since, 0);
        Arsenal.contacts(GL_ONE);
        Arsenal.FILINGS.ribbon(contact, tip, screenNormal(contact, tip), 2.34, 0.08, 1, WHITE, 0.93 * pulse);
        Arsenal.end();
    }

    static Vec3 contact(MachineEntity actor, MachineEntity other, Projectile shot, float partial) {
        Vec3 anchor = local(other, shot.contactX, Math.min(other.height * 0.8, 2.2), shot.contactZ);
        return anchor.addVector(other.renderX(partial) - actor.renderX(partial),
            other.renderY(partial) - actor.renderY(partial),
            other.renderZ(partial) - actor.renderZ(partial));
    }

    private static void hammer(MachineEntity actor, Vec3 end, Projectile shot, double after) {
        if (after > 8) return;
        double strike = smooth(1 + after / shot.duration);
        double retract = smooth(after / 5);
        double extension = strike * (1 - retract);
        double power = shot.counter() ? 1.55 : shot.variant == 1 ? 1.23 : 1;
        Vec3 root = local(actor, 0, 4.7, 2.23);
        Vec3 head = along(root, end.addVector(0, 0.66, 0), extension).addVector(0, Math.sin(strike * Math.PI) * 2.3, 0);
        if (after < 5) {
            stroke(root, head, 0.41, 0.29, 0x2F3745, 1);
            stroke(root, head, 0.19, 0.14, 0xB6C7CF, 1);
            beam(root, head, shot.counter() ? 0.21 : 0.055, MOLTEN, 0.9);
            if (shot.counter()) flash(head, 1.65, 0xFFAF24, 0.89);
            for (int i = 0; i < 6; i++) {
                double a = i * TAU / 6;
                double b = a + TAU / 6;
                Vec3 l = polar(head, a, power, -0.5), r = polar(head, b, power, -0.5);
                Vec3 u = l.addVector(0, 1.35, 0), v = r.addVector(0, 1.35, 0);
                color(i % 2 == 0 ? 0x603825 : 0x3A3030, 1);
                vertex(l); vertex(r); vertex(v);
                vertex(l); vertex(v); vertex(u);
                color(0xD9AA62, 1);
                vertex(u); vertex(v); vertex(head.addVector(0, 0.85, 0));
                beam(l, r, 0.073, MOLTEN, 0.93);
            }
            ring(head, power + 0.17, 0.14, 0xFFCB57, 0.92);
            Vec3 collar = along(root, head, 0.79);
            stroke(collar, head, 0.45, 0.34, 0x262E39, 0.97);
            beam(collar, head, 0.086, 0x67CFFF, 0.87);
            ring(head.addVector(0, 0.57, 0), power + 0.03, 0.071, 0x70DFFF, 0.92);
        }
        if (after < 0) {
            ring(end, shot.radius, 0.1, MOLTEN, 0.62);
        } else {
            double t = after / 8;
            ground(MAGMA, end, 2.5 * power, 0.21, 0xFFE1BC, 1 - t);
            ring(end, 0.82 + smooth(t) * 3.2, 0.24 * (1 - t), 0xFFAD41, 1 - t);
            sparks(end.addVector(0, 0.41, 0), 0xFFB343, 21, 3.2 * power, t);
        }
    }

    static void overdrive(MachineEntity actor, Vec3 base, double radius, double time) {
        double power = Math.min(1, actor.boost() / 8.0);
        CuttingEffects.spin(actor, time, power * 0.72);
        for (int i = 0; i < 3; i++) {
            double a = time * 0.15 + i * TAU / 3;
            band(base, radius + 0.83, 0.17, a, 1.56, EDGE, power);
            band(base, radius + 0.55, 0.11, a + 0.66, 0.91, LIGHT, 0.72 * power);
            flash(polar(base, a + 1.56, radius + 0.71, 0.24), 0.52, EDGE, power);
        }
    }

    private static void blade(Vec3 base, double heading, Projectile shot, double after) {
        boolean cross = shot.shape == AttackShape.CROSS;
        boolean echo = shot.shape == AttackShape.ECHO;
        double enhanced = Math.abs(shot.variant) == 2 || cross ? 1.28 : 1;
        double t = clamp((after + 2.0) / 4.0);
        double fade = (1 - smooth(after / 7.5)) * (echo ? 0.8 : 1);
        if (after < -2 || fade <= 0) return;
        int color = echo ? 0x3BFFD1 : EDGE;
        int side = shot.variant < 0 ? -1 : 1;
        double span = shot.shape.halfAngle();
        double warning = fade * (1 - smooth((after + 0.5) / 2.8));
        band(base, shot.radius, 0.085, heading - span, span * 2, color, 0.54 * warning);
        band(base, shot.radius, shot.radius * 0.45, heading - span, span * 2, color, 0.046 * warning);
        arcBlade(base, heading, shot.radius, span, side, t, enhanced, color, fade);
        if (cross) arcBlade(base, heading, shot.radius, span, -side, t, enhanced, 0xCBFF7A, fade);
    }

    private static void arcBlade(Vec3 center, double heading, double reach, double angle, int side, double phase,
                                 double power, int tint, double alpha) {
        double current = (smooth(phase) * 2 - 1) * angle;
        double span = Math.max(0.06, current + angle);
        double width = power * Math.min(1.96, reach * 0.18);
        double direction = heading + side * current;
        Vec3 tip = polar(center, direction, reach, 2.12 + current * 1.26);
        Vec3 root = polar(center, direction, 1.8, 1.73);
        stroke(root, tip, 0.079 * power, 0.018, tint, 0.48 * alpha);
        Vec3 last = tip;
        for (int i = 1; i <= 24; i++) {
            double p = i / 24.0;
            double offset = current - p * span;
            Vec3 edge = polar(center, heading + side * offset, reach - 0.75 * p, 2.12 + offset * 1.26);
            double intensity = (1 - p * p) * alpha;
            stroke(last, edge, 0.21 * power, 0.19 * power, tint, 0.64 * intensity);
            stroke(last, edge, 0.062 * power, 0.058 * power, LIGHT, 0.94 * intensity);
            if (i % 3 == 0) {
                Vec3 spark = polar(edge, heading + side * offset, -1.6 * p, Math.sin(p * 18) * p);
                stroke(edge, spark, 0.055, 0, tint, intensity);
            }
            last = edge;
        }
        flash(tip, power, tint, alpha);

        // Wrap the sharp end around the leading edge. The echo sweeps the same sector in reverse.
        Arsenal.begin(GL_ONE);
        Vec3 outer = null, inner = null;
        for (int i = 0; i <= 24; i++) {
            double p = i / 24.0;
            double offset = current - p * span;
            double theta = heading + side * offset;
            double r = reach - 0.75 * p;
            double y = 2.12 + offset * 1.26;
            Vec3 a = polar(center, theta, r + width * 0.79, y + width * 0.63);
            Vec3 b = polar(center, theta, r - width * 1.29, y - width * 0.63);
            if (i > 0) {
                Arsenal.BLADE.panel(outer, inner, a, b, 1 - (i - 1) / 24.0, 1 - p,
                    tint == EDGE ? 0x9EFFBD : tint, 0.95 * alpha);
            }
            outer = a;
            inner = b;
        }
        Arsenal.end();
    }

    private static void disc(MachineEntity actor, Projectile shot, float partial, double age,
                             double time, Vec3 base) {
        boolean recall = shot.shape == AttackShape.DISC_BACK;
        double height = 2.4 + shot.variant * 0.28;
        Vec3 head, tail;
        if (recall) {
            Vec3 pivot = position(actor, shot, 0, partial, height);
            Vec3 owner = base.addVector(0, height, 0);
            head = along(pivot, owner, age / shot.duration);
            double dock = smooth(1 - (shot.duration - age) / 2.5);
            if (dock > 0) head = along(head, local(actor, 0, 4.09, -0.5), dock);
            if (shot.intercepted) {
                ring(head, shot.radius, shot.radius, 0x494852, 0.88);
                ring(head, shot.radius, 0.11, 0xFFBD6E, 0.91);
                return;
            }
            tail = along(pivot, owner, Math.max(0, age - 4.7) / shot.duration);
        } else {
            head = position(actor, shot, age, partial, height);
            tail = position(actor, shot, age - 4.7, partial, height);
        }
        FlywheelEffects.flight(head, tail, base.yCoord, shot, age, time, recall);
    }

    private static void spray(MachineEntity actor, Vec3 base, double heading, Projectile shot, double age, double time) {
        double fade = 1 - smooth((age - shot.duration) / 4.5);
        if (fade <= 0) return;
        Vec3 start = local(actor, CryoEffects.outlet(actor));
        double span = shot.shape.halfAngle();
        Vec3 center = polar(base, heading, shot.radius, 1.1);
        band(base, shot.radius, shot.radius, heading - span, span * 2, 0x5DDFFF, 0.084 * fade);
        CryoEffects.jet(start, center, age, time, 0.43 * fade);
        double width = shot.radius * Math.sin(span);
        Vec3 side = point(-Math.sin(heading), 0, Math.cos(heading));
        Arsenal.begin(GL_ONE);
        Arsenal.JET.ribbon(start, center, side, width, 0.022, 1, 0x72BBFF, 0.64 * fade);
        Arsenal.JET.ribbon(start, center, screenNormal(start, center), 2.65 + 0.24 * Math.sin(age),
            0.022, 1, WHITE, 0.82 * fade);
        Arsenal.end();
        for (int i = -1; i <= 1; i += 2) {
            Vec3 end = polar(base, heading + span * i, shot.radius, 0.74);
            stroke(start, end, 0.065, 0.02, 0x9DEBFF, 0.39 * fade);
            for (int j = 0; j < 11; j++) {
                double p = (random(j + 17) + age * 0.1) % 1;
                Vec3 puff = along(start, end, p);
                sprite(MIST, puff, 1.5 * p, 1.1 * p, time * 0.12, 0xBCEDFF, 0.47 * fade);
            }
        }
    }

    private static void whip(Vec3 base, double heading, Projectile shot, double age, double time) {
        double progress = smooth(age / shot.duration);
        double fade = 1 - smooth((age - shot.duration) / 4.5);
        if (fade <= 0) return;
        double span = shot.shape.halfAngle();
        double angle = heading + shot.variant * span * (progress * 2 - 1);
        band(base, shot.radius, 0.12, heading - span, span * 2, 0xFFAA63, 0.71 * fade);
        Vec3 root = base.addVector(0, 1.36, 0);
        Vec3 end = polar(base, angle, shot.radius, 1.36);
        Vec3 normal = screenNormal(root, end);
        Vec3 before = root;
        Arsenal.begin(GL_ONE);
        for (int i = 1; i <= 22; i++) {
            double p = i / 22.0;
            double bend = Math.sin(p * 6.1 - age * 1.1) * (1 - progress) * 0.23;
            Vec3 node = polar(base, angle + bend, shot.radius * p, 1.36 + 0.48 * Math.sin(time + p * 7));
            Arsenal.CABLE.ribbon(before, node, normal, 1.47, (i - 1) / 22.0, p, WHITE, fade);
            before = node;
        }
        Arsenal.end();
        flash(before, 0.92, 0xFF974C, fade);
    }
}
