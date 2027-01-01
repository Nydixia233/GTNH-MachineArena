package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.CombatEvent;
import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.Loadout;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Rules;

/** A single pose sampled from the combat clock. Never advance a motor on a render call:
 * mirror matches, slow motion and spectators joining mid-swing share the cached GT preview. */
final class Mechanism {
    private final MachineEntity actor;
    private final Machine machine;
    private final double time, drive, release, age, tremor, clearance;
    private final Projectile stroke;

    Mechanism(MachineEntity actor, float worldPartial) {
        float partial = actor.combatPartial(worldPartial);
        this.actor = actor;
        machine = actor.kind();
        MachineEntity other = actor.rival();
        // Set the feet down at contact. Pistons, compression and flashes still follow the attack.
        clearance = other == null ? 1 : smooth(Math.min(actor.railGap(other, worldPartial),
            actor.renderDistance(other, worldPartial) - (machine.depth + other.kind().depth) * 0.5));
        time = actor.value(TIME) + partial;
        Projectile last = null;
        for (Projectile shot : actor.shots()) {
            if (shot.shape == AttackShape.ELECTRIC || shot.shape == AttackShape.DISC_BACK
                    || shot.shape == AttackShape.ECHO || shot.fired > time) continue;
            if (last == null || shot.fired > last.fired) last = shot;
        }
        stroke = last;
        double delay = last != null && (last.shape.locked() || last.shape == AttackShape.BEAM
            || last.shape == AttackShape.MALLET) ? last.duration : 0;
        age = last == null ? 100 : time - last.fired - delay;
        release = age < 0 ? 0 : 1 - smooth(age / 7);
        double power = 0;
        if (actor.value(CAST) != Duel.NONE) {
            boolean skill = actor.value(CAST) == Duel.SPECIAL;
            int ticks = skill ? machine.kit.windup : machine.kit.preparation(actor.boost(), actor.passiveProgress());
            power = smooth(1 - (actor.value(WINDUP) - partial) / ticks) * (skill ? 1 : 0.72);
        }
        if (age < 0) power = Math.max(power, 0.76 * smooth(1 + age / delay));
        if (actor.boost() > 0) power = Math.max(power, 0.86 * smooth(actor.boost() / 6.0));
        tremor = actor.value(HP) * 10 <= machine.health ? fault(actor, time) : 0;
        drive = Math.max(power, release) * (1 - 0.32 * tremor);
    }

    // Apply only to the model and to its decals. Movement, hitboxes, camera and floor stay in arena space.
    void pose() {
        double since = time - actor.value(HIT);
        double hit = since < 0 ? 0 : smooth((since + 0.28) / 1.32) * (1 - smooth((since - 1.2) / 6.7));
        double weight = Math.min(1, Math.sqrt(actor.value(DAMAGE) / 108.0));
        double force = hit * weight * (actor.guard() > 0 ? 0.28 : 1);
        double shake = force * Math.sin(since * 2.66) + tremor * Math.sin(time * 1.72) * 0.42;
        double kick = machine == Machine.HAMMER ? -0.19 * drop() : 0.10 * release;
        double tilt = -(0.51 * force + kick) / machine.height;
        double roll = shake * 0.18 / machine.height;
        if (machine == Machine.CUTTER && stroke != null) roll -= Math.signum(stroke.variant) * release * 0.042;
        if (machine == Machine.ARC) {
            tilt *= 0.42;
            roll *= 0.4;
        }
        tilt *= clearance;
        roll *= clearance;
        double lift = (Math.abs(tilt) * machine.depth + Math.abs(roll) * machine.width) * 0.5;
        glTranslated(shake * 0.055 * clearance, lift, -force * 0.12 * clearance);
        glRotated(Math.toDegrees(tilt), 1, 0, 0);
        glRotated(Math.toDegrees(roll), 0, 0, 1);
        // Short compression, followed by a small damped rebound. The base remains planted.
        double sink = force * clearance * (0.041 + 0.012 * Math.sin(since * 1.15)) + lift / machine.height;
        glScaled(1, 1 - sink, 1);
    }

    static double fault(MachineEntity actor, double time) {
        double phase = (time + 13 * actor.value(SIDE) + 52) % 29;
        return smooth(phase / 2) * (1 - smooth((phase - 3) / 5));
    }

    private double compression() {
        int phase = actor.hydraulicPhase();
        if (phase == 0 || phase == 7) return 0;
        return smooth((phase - 1 + time - actor.value(TIME)) / 6);
    }

    private double drop() {
        return 0.89 * smooth(1 + age / 2) * (1 - smooth((age - 0.85) / 6.5));
    }

    static double electrodeShift(MachineEntity actor, int index, double time) {
        if (actor.rules() != Rules.REWORK || actor.value(INTERRUPT) >= actor.value(CAST_START)) return 0;
        double beat = time - actor.value(CAST_START) - actor.kind().kit.windup - index * Loadout.STORM_GAP;
        return -0.88 * smooth(1 + beat / 7) * (1 - smooth((beat - 1) / 7));
    }

    private double piston(int row) {
        return 0.28 * drive * (0.5 + 0.5 * Math.cos(0.66 * time - row * 1.85));
    }

    // The blocks in each batch still come from the same dummy world, at their original coordinates.
    void movePart(int index, double floor) {
        if (machine == Machine.HAMMER) {
            glTranslated(0, 0.36 * compression() - drop(), 0);
        } else if (machine == Machine.ARC) {
            glTranslated(0, electrodeShift(actor, index, time), 0);
        } else if (machine == Machine.CRYO) {
            glTranslated(0, floor + 3, 0);
            glScaled(1, 1 + piston(index), 1);
            glTranslated(0, -floor - 3, 0);
        }
    }

    // GT 5.09.54.279 interpolates the running saw at 64.721321 degrees per tick.
    // Add fifteen full rotations across the boost and return to the native phase at the exit.
    float sawTime(float partial) {
        if (actor.boost() <= 0) return partial;
        double phase = (Loadout.OVERDRIVE - actor.boost() + time - actor.value(TIME)) / Loadout.OVERDRIVE;
        return (float) (partial + phase * (15 * 360 / 64.72132110595703));
    }

    // Draw in the clear space between the GT working face and the original tiered glass.
    void behindGlass() {
        glPushAttrib(GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT | GL_CURRENT_BIT | GL_DEPTH_BUFFER_BIT | GL_TEXTURE_BIT);
        try {
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE);
            glDepthMask(false);
            bind();
            glBegin(GL_TRIANGLES);
            try {
                flat();
                switch (machine) {
                    case MIXER: paddles(); break;
                    case WIRE: spool(); break;
                    case LASER: lenses(); break;
                    default: break;
                }
            } finally {
                glEnd();
            }
        } finally {
            glPopAttrib();
        }
    }

    private void paddles() {
        double sweep = rotorAngle();
        for (int i = 0; i < 5; i++) {
            double a = sweep + 0.93 * i;
            double x = 1.29 * Math.cos(a);
            double y = i + 1.52;
            double side = Math.sin(a) < 0 ? -1 : 1;
            double p = Math.abs(Math.sin(a));
            Vec3 root = point(0, y, side * 0.64);
            Vec3 tip = point(x, y + 0.22, side * (0.64 + p * 0.68));
            stroke(root, tip, 0.105, 0.18, 0x52ECCA, p * (0.31 + drive * 0.53));
            glow(tip, 0.83, 0x5AFFF1, p * (0.38 + drive * 0.4));
            streak(tip, -Math.sin(a) * 0.51, -0.18, 0, p);
        }
    }

    private void spool() {
        boolean reeling = actor.hasEvent(CombatEvent.Type.REEL, 10);
        double tension = reeling ? 0.46 : drive * 0.34;
        for (int i = 0; i < 4; i++) {
            Vec3 last = null;
            for (int j = 0; j <= 21; j++) {
                double x = j / 7.0 - 1.5;
                double a = i * TAU / 4 + x * (2.7 - tension) - time * (reeling ? -0.61 : 0.21) - 0.92 * drive;
                double r = 1.07 - tension;
                Vec3 p = point(x, 1.5 + r * Math.cos(a), r * Math.sin(a));
                if (last != null) {
                    int tint = i % 2 == 0 ? 0xFF812C : 0xFFD89A;
                    stroke(last, p, 0.052, 0.052, tint, 0.46 + 0.42 * drive);
                }
                last = p;
            }
        }
    }

    private void lenses() {
        double power = 0.16 + 0.84 * drive;
        Vec3 plate = point(0, 1.08, 1);
        beam(point(0, 4, 1), plate, 0.039 + release * 0.06, 0xFF153E, power);
        for (int i = 0; i < 3; i++) {
            double y = 3.69 - 0.94 * i - drive * (0.52 - 0.14 * i);
            Vec3 center = point(0, y, 1);
            ring(center, 0.47 - drive * 0.19, 0.058, 0xFF7085, power);
            glow(center, 0.57 + release, 0xFF173F, power);
        }
        beam(plate, point(0, 2.06, 2.63), 0.061, 0xFF2946, power);
    }

    void outside() {
        switch (machine) {
            case HAMMER: hammer(); break;
            case CUTTER: teeth(); break;
            case MIXER: impeller(); break;
            case CRYO: compressors(); break;
            case ARC: electrodes(); break;
            case CENTRIFUGE: flywheel(); break;
            case WIRE: tension(); break;
            case LASER: optics(); break;
            default: break;
        }
    }

    private void hammer() {
        double compression = compression();
        if (compression > 0) {
            Vec3 piston = point(0, 3.7 + compression * 0.38, 0);
            ring(piston, 1.42 - compression * 0.55, 0.14, 0xFFB347, 0.88);
            glow(piston, 1.3 + compression, 0xFFB04B, compression * 0.75);
        }
        double fall = drop();
        if (fall > 0) {
            for (int i = 0; i < 6; i++) {
                Vec3 stem = polar(point(0, 4, 0), i * TAU / 6, 0.31, 0);
                stroke(stem, stem.addVector(0, -fall, 0), 0.095, 0.095, 0xFFD17E, 0.82);
            }
        }
        if (drive <= 0) return;
        for (int i = 0; i < 3; i++) {
            Vec3 coil = point(0, 4.17 + i * 0.83 - fall * 0.27, 0);
            double phase = 0.67 + 0.33 * Math.sin(time * 0.64 + i);
            ring(coil, 0.86, 0.085, 0x76D9FF, drive * phase);
            glow(coil, 1.91, 0x419FFA, drive * 0.46);
        }
        vent(point(0, 3.18 - fall, 0), 1.9, 0xFFD0A6);
    }

    private void teeth() {
        if (drive <= 0) return;
        double sign = stroke == null || stroke.variant >= 0 ? 1 : -1;
        for (int i = 0; i < 9; i++) {
            double angle = i * TAU / 9 + time * 0.34;
            double x = Math.cos(angle), y = Math.sin(angle);
            if (y < 0.06) continue;
            Vec3 root = point(0.5 + 1.52 * x, 1.06 + 1.52 * y, 1.56 * sign);
            streak(root, 0.28 * x - 0.19 * y, 0.28 * y + 0.19 * x, 0, drive);
        }
        for (int side = -1; side <= 1; side += 2) {
            Vec3 edge = point(0.5 + sign * 1.47 * (2 * release - 1), 3.07, 1.52 * side);
            streak(edge, -sign * 1.63, 0, 0, drive);
        }
    }

    private double rotorAngle() {
        // A full extra turn per basic stroke, continuous when the next stroke starts.
        for (CombatEvent event : actor.events()) {
            if (event.type == CombatEvent.Type.LOCK && time - event.tick < 16) return event.tick * 0.14;
        }
        return time * 0.14 + TAU * smooth(age / 9);
    }

    private void impeller() {
        Vec3 hub = point(0, 7.044, 0);
        double power = 0.22 + 0.35 * drive + 0.09 * actor.passiveProgress();
        for (int i = 0; i < 3; i++) {
            double a = rotorAngle() + i * TAU / 3;
            Vec3 tip = polar(hub, a, 1.23, 0);
            Vec3 root = polar(hub, a - 0.55, 0.43, 0);
            stroke(root, tip, 0.095, 0.052, 0x71FFDB, power);
            band(hub, 1.28, 0.12, a - 0.97, 0.97, 0x39F9D2, power);
            glow(tip, 0.56, 0x53FFEC, power * 0.57);
        }
    }

    private void compressors() {
        if (drive <= 0) return;
        for (int i = 0; i < 3; i++) {
            double lift = piston(i);
            Vec3 cap = point(0, 4.04 + lift, 2 * i - 2);
            glow(cap, 1.32, 0x6ADFFF, 0.61 * drive);
            streak(cap, 0.5, 0, 0, drive);
            streak(cap, -0.5, 0, 0, drive);
            for (int side = -1; side <= 1; side += 2) {
                Vec3 jet = cap.addVector(side * (0.7 + lift), -0.23, 0);
                sprite(MIST, jet, 0.65 + lift * 3, 0.42, i, 0x99E9FF, drive * 0.56);
            }
        }
        vent(point(0, 2.9, 2.83), 1.52, 0x90DCFF);
    }

    private void electrodes() {
        if (drive <= 0) return;
        for (int i = 0; i < 3; i++) {
            double shift = electrodeShift(actor, i, time);
            Vec3 tip = point(i - 3, 10.05 + shift, i == 1 ? 2 : 4);
            double light = Math.max(-shift, 0.44 * drive);
            ring(tip, 0.74, 0.08, 0xBFA8FF, light);
            glow(tip, 2.78, 0x8066FF, light);
            streak(tip, 0, 1.08 * light, 0, light);
        }
    }

    private void flywheel() {
        Vec3 hub = point(0, 4.09, -0.5);
        double spin = time * 0.19 + TAU * smooth(age / 13);
        Vec3 axis = point(0, 2.50, 0.56);
        double power = 0.21 + 0.12 * actor.passiveProgress() + 0.39 * drive;
        for (int i = 0; i < 5; i++) {
            double a = spin + i * TAU / 5;
            band(hub, 1.39, 0.15, a, 0.72, 0xFFAA29, power);
            Vec3 pin = axis.addVector(1.19 * Math.cos(a), 1.19 * Math.sin(a), 0);
            streak(pin, -0.62 * Math.sin(a), 0.62 * Math.cos(a), 0, power);
            Vec3 tip = polar(hub, a + 0.72, 1.33, 0);
            glow(tip, 0.73, 0xFFCA4E, power);
            stroke(tip, polar(hub, a + 0.39, 0.69, 0), 0.096, 0.035, 0xFFED88, power);
        }
        for (Projectile shot : actor.shots()) {
            if (shot.shape != AttackShape.DISC_BACK || shot.variant != 0) continue;
            double back = time - shot.fired - shot.duration;
            if (back >= 0 && back < 5) {
                ring(hub, 1.52 - back * 0.15, 0.14, shot.intercepted ? 0xDDBDA3 : 0xFFC957, 1 - back / 5);
            }
        }
    }

    private void tension() {
        if (drive <= 0) return;
        for (int side = -1; side <= 1; side += 2) {
            Vec3 catchPoint = point((2.58 - drive * 1.04) * side, 2.49, 1.54);
            Vec3 outlet = point(0, 1.46, 1.66);
            beam(catchPoint, outlet, 0.036, 0xFF883B, drive);
            glow(catchPoint, 0.66, 0xFF8A30, drive);
        }
    }

    private void optics() {
        if (drive <= 0) return;
        for (int i = 0; i < 3; i++) {
            double d = 1.64 - 0.39 * i - drive * 0.2;
            double y = 5.08 - i * 0.9;
            Vec3 top = point(0, y, 1);
            band(top, d, 0.057, time * 0.1 + i, 2.28, 0xFF2948, drive * 0.83);
            band(top, d, 0.057, time * 0.1 + i + Math.PI, 2.28, 0xFF6081, drive * 0.83);
        }
        glow(point(0, 2.15, 1.96), 1.47, 0xFF2557, drive * 0.47);
    }

    private void streak(Vec3 at, double x, double y, double z, double power) {
        Vec3 end = at.addVector(x, y, z);
        stroke(at, end, 0.09, 0.026, machine.color, power);
        stroke(at, end, 0.043, 0, WHITE, power);
    }

    private void vent(Vec3 center, double spread, int tint) {
        if (age < 0 || age >= 8) return;
        double p = age / 8;
        for (int i = 0; i < 6; i++) {
            int side = i % 2 == 0 ? 1 : -1;
            Vec3 jet = center.addVector(side * (0.66 + p * spread), p * (0.46 + 0.15 * i), (i / 2 - 1) * 0.21);
            sprite(MIST, jet, 0.63 + p * 1.64, 0.37 + p, i * 1.7 + p, tint, 0.53 * (1 - p));
        }
    }
}
