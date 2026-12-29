package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.mix;
import static cn.aivideo.machinearena.client.FxGeometry.smooth;

import net.minecraft.client.Minecraft;

import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.MachineEntity;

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
    float rotationYaw, rotationPitch;
    private MachineEntity match;
    private double centerX, centerZ, distance, lastTime, follow;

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
        match = a;
        lastTime = time;

        // Frame the outside edges, so a furnace paired with a smaller body gets its share of the shot.
        double shift = 0.5 + (b.kind().bodyRadius - a.kind().bodyRadius) * 0.43 / Math.max(1, gap);
        double tracking = mode == Mode.WIDE ? 0 : smooth((time + 41) / 55);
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

        double pitch = mix(66, 49, follow);
        double s = Math.sin(Math.toRadians(pitch)), c = Math.cos(Math.toRadians(pitch));
        double vertical = TAN_HALF_FOV;
        double horizontal = vertical * mc.displayWidth / Math.max(1.0, mc.displayHeight);
        double height = Math.max(a.kind().height, b.kind().height);
        double aim = mix(1.8, height * 0.44 + 0.8, follow);
        double wide = Math.max((radius + 2.5) / horizontal + radius * c * 0.6,
            radius * (1.08 * s / vertical + 0.84 * c) + 1.2);
        double span = gap + a.kind().bodyRadius + b.kind().bodyRadius;
        double close = (radius * 0.48 + 0.15 * span + 0.18 * height) / vertical;
        double fitA = fit(a, ax, az, forwardX, forwardZ, aim, s, c, vertical, horizontal);
        double fitB = fit(b, bx, bz, forwardX, forwardZ, aim, s, c, vertical, horizontal);
        double needed = Math.max(fitA, fitB);
        double target = mix(wide, Math.max(needed, close), follow);
        double zoom = first ? 1 : 1 - Math.exp(-dt * (target > distance ? 0.086 : 0.039));
        distance = mix(distance, target, zoom);
        double range = Math.max(distance, needed * 0.84);
        posX = centerX - forwardX * c * range;
        posY = a.value(GROUND) + aim + s * range;
        posZ = centerZ - forwardZ * c * range;
        rotationYaw = yaw;
        rotationPitch = (float) pitch;
    }

    // Solve the perspective bounds at the near base and the far top of each footprint.
    private double fit(MachineEntity actor, double x, double z, double fx, double fz,
                       double aim, double sin, double cos, double vertical, double horizontal) {
        double radius = actor.kind().bodyRadius;
        double top = actor.kind().height + 1.9 - aim;
        double depth = (x - centerX) * fx + (z - centerZ) * fz;
        double side = Math.abs((x - centerX) * fz - (z - centerZ) * fx);
        double far = depth + radius, near = depth - radius;
        double above = (top * cos + far * sin) / (vertical * 0.66) - far * cos + top * sin;
        double below = (aim * cos - near * sin) / (vertical * 0.72) - near * cos - aim * sin;
        double across = (side + radius + 1) / (horizontal * 0.84) - near * cos + top * sin;
        return Math.max(across, Math.max(above, below));
    }
}
