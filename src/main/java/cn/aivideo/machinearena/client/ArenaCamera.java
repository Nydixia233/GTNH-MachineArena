package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.mix;
import static cn.aivideo.machinearena.client.FxGeometry.smooth;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Rules;

/** Spectator framing is independent of the player's position, lens and third-person settings. */
final class ArenaCamera {
    static final double TAN_HALF_FOV = Math.tan(Math.toRadians(55 * 0.5));

    enum Mode {
        FOLLOW("斜俯跟拍"), WIDE("全场俯视"), FREE("自由视角");

        final String title;

        Mode(String title) { this.title = title; }

        Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    double posX, posY, posZ;
    double verticalShift;
    float rotationYaw, rotationPitch;
    private MachineEntity match;
    private double centerX, centerZ, distance, lastTime, follow;
    private double separation, overlap, lastRange, lastFrame;

    void frame(Minecraft mc, MachineEntity a, MachineEntity b, Mode mode, float partial) {
        float yaw = a.viewYaw();
        double angle = Math.toRadians(yaw);
        double forwardX = -Math.sin(angle), forwardZ = Math.cos(angle);
        double ax = mix(a.lastTickPosX, a.posX, partial);
        double az = mix(a.lastTickPosZ, a.posZ, partial);
        double bx = mix(b.lastTickPosX, b.posX, partial);
        double bz = mix(b.lastTickPosZ, b.posZ, partial);
        double gap = Math.hypot(bx - ax, bz - az);
        double time = a.value(TIME) + a.combatPartial(partial);
        double dt = Math.max(0, Math.min(3, time - lastTime));
        boolean first = match != a;
        boolean rework = a.rules() == Rules.REWORK;
        double frame = a.ticksExisted + partial;
        if (rework && !first) dt = Math.min(dt, Math.max(0, frame - lastFrame));
        lastFrame = frame;
        match = a;
        lastTime = time;

        // Frame the outside edges, so a furnace paired with a smaller body gets its share of the shot.
        double shift = 0.5 + (b.kind().bodyRadius - a.kind().bodyRadius) * 0.43 / Math.max(1, gap);
        double tracking = mode == Mode.WIDE ? 0 : smooth((time + 41) / 55);
        // Ease into the rupture, then pull back for the verdict. Use arena time so a
        // killing blow in slow motion cannot start a second, competing camera clock.
        double finish = 0;
        if (mode == Mode.FOLLOW && a.value(FINISH) >= 0 && (a.destroyed() || b.destroyed())) {
            double age = time - a.value(FINISH);
            finish = smooth(age / 12) * (1 - smooth((age - 20) / 21));
            if (a.destroyed() != b.destroyed()) shift += (b.destroyed() ? 0.072 : -0.072) * finish;
        }
        follow = mix(follow, tracking, first ? 1 : 1 - Math.exp(-dt * 0.18));
        double radius = Duel.radius(a.kind(), b.kind());
        double pan = first ? 1 : 1 - Math.exp(-dt * 0.18);
        double offset = radius * 0.058;
        // Bias toward the nearer body. This leaves room for a sidestep without a whip zoom
        // whenever an exchange turns from horizontal to vertical on screen.
        double bias = Math.abs((bx - ax) * forwardX + (bz - az) * forwardZ) * 0.11;
        double focusX = mix(ax, bx, shift) - forwardX * bias;
        double focusZ = mix(az, bz, shift) - forwardZ * bias;
        centerX = mix(centerX, mix(a.arenaX() - offset * forwardX, focusX, follow), pan);
        centerZ = mix(centerZ, mix(a.arenaZ() - offset * forwardZ, focusZ, follow), pan);

        double pitchGoal = 49;
        if (rework) {
            // Let a sidestep finish before changing the lens. The heading stays fixed throughout.
            double clear = gap - a.kind().bodyRadius - b.kind().bodyRadius - 0.55;
            double depth = Math.abs((bx - ax) * forwardX + (bz - az) * forwardZ);
            double ease = first ? 1 : 1 - Math.exp(-dt * 0.055);
            separation = mix(separation, smooth((clear - 1.5) / 10), ease);
            overlap = mix(overlap, smooth((depth / Math.max(1, gap) - 0.5) * 2), ease);
            pitchGoal = 46 + separation * 4.5 + overlap * 6;
        }
        double pitch = mix(66, pitchGoal - finish * 3.8, follow);
        double s = Math.sin(Math.toRadians(pitch)), c = Math.cos(Math.toRadians(pitch));
        double vertical = TAN_HALF_FOV;
        double horizontal = vertical * mc.displayWidth / Math.max(1.0, mc.displayHeight);
        // Move the optical centre instead of pitching the camera whenever a tall machine
        // reaches the far rail. Keep the same framing when the player toggles F1.
        ScaledResolution screen = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        verticalShift = Math.max(0.04, Math.min(0.23, BattleHud.headerFraction(screen) - 0.045));
        double height = Math.max(a.kind().height, b.kind().height);
        double aim = mix(1.8, height * 0.44 + 0.8, follow);
        double wide = Math.max((radius + 2.5) / horizontal + radius * c * 0.6,
            radius * (1.08 * s / vertical + 0.84 * c) + 1.2);
        double front = radius - offset + 1;
        double rail = (aim * c + front * s) / (vertical * (0.96 - verticalShift)) + front * c - aim * s;
        wide = Math.max(wide, rail);
        double span = gap + a.kind().bodyRadius + b.kind().bodyRadius;
        double close = (radius * 0.48 + 0.15 * span + 0.18 * height) / vertical;
        if (rework) close *= 0.87 + 0.21 * separation;
        double fitA = fit(a, ax, az, forwardX, forwardZ, aim, s, c, vertical, horizontal, partial);
        double fitB = fit(b, bx, bz, forwardX, forwardZ, aim, s, c, vertical, horizontal, partial);
        double needed = Math.max(fitA, fitB);
        // Leave a small reserve for a turn towards the camera, especially during a dash.
        double safe = rework ? needed * 1.035 : needed;
        double target = mix(wide, Math.max(safe, close), follow);
        target = Math.max(needed * 0.97, target * (1 - 0.15 * finish));
        double outward = rework ? 0.125 : 0.086;
        double zoom = first ? 1 : 1 - Math.exp(-dt * (target > distance ? outward : 0.039 + 0.11 * finish));
        distance = mix(distance, target, zoom);
        double range = Math.max(distance, needed * 0.965);
        if (rework && !first) {
            // Consume the framing reserve instead of jumping to a new zoom on a fast turn.
            double step = Math.exp(0.048 * dt);
            range = Math.max(needed * 0.912, Math.max(lastRange / step, Math.min(lastRange * step, range)));
        }
        lastRange = range;
        posX = centerX - forwardX * c * range;
        posY = a.value(GROUND) + aim + s * range;
        posZ = centerZ - forwardZ * c * range;
        rotationYaw = yaw;
        rotationPitch = (float) pitch;
    }

    // Solve the perspective bounds at the near base and the far top of each footprint.
    private double fit(MachineEntity actor, double x, double z, double fx, double fz,
                       double aim, double sin, double cos, double vertical, double horizontal, float partial) {
        double radius = actor.kind().bodyRadius;
        double top = actor.kind().height + 1.9 - aim;
        double depth = (x - centerX) * fx + (z - centerZ) * fz;
        double side = Math.abs((x - centerX) * fz - (z - centerZ) * fx);
        double extent = radius;
        double headroom = 0.64;
        if (actor.rules() == Rules.REWORK) {
            // Project the facing box onto the camera axis. Blend in a little turning clearance.
            double yaw = mix(actor.prevRotationYaw, actor.rotationYaw, partial);
            double angle = Math.toRadians(yaw - actor.viewYaw());
            double forward = Math.abs(Math.cos(angle)), across = Math.abs(Math.sin(angle));
            extent = mix(radius, (actor.kind().depth * forward + actor.kind().width * across) * 0.5, 0.75);
            headroom = Math.min(0.70, 0.89 - verticalShift);
        }
        double far = depth + extent, near = depth - extent;
        double above = (top * cos + far * sin) / (vertical * headroom) - far * cos + top * sin;
        double below = (aim * cos - near * sin) / (vertical * 0.70) - near * cos - aim * sin;
        double across = (side + radius + 1) / (horizontal * 0.84) - near * cos + top * sin;
        return Math.max(across, Math.max(above, below));
    }
}
