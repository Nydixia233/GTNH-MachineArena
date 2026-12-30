package cn.aivideo.machinearena.client;

import static org.lwjgl.opengl.GL11.*;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

import cn.aivideo.machinearena.MachineEntity;

/** Shared geometry for opaque silhouettes, translucent volume and additive light.
 * All coordinates are in world blocks relative to the rendering fighter. */
final class FxGeometry {
    static final double TAU = Math.PI * 2;
    static final int LIGHT = 0xFFFFF1, WHITE = 0xFFFFFF;
    static final int HALO = 0, MIST = 1, SMOKE = 2, FLAME = 3, FROST = 4, RIME = 5, BLUR = 6,
        VORTEX = 7, MAGMA = 8, SLASH = 10, GLINT = 11, SEAM = 14, CHAR = 15;
    static final ResourceLocation ATLAS = new ResourceLocation("machinearena", "textures/combat.png");
    private static double rotationX, rotationZ, rotationXZ, rotationYZ, rotationXY;
    private static float renderPartial;

    private FxGeometry() {}

    // Vanilla ActiveRenderInfo uses the player's angles even when a separate camera is active.
    static void orient(float partial, float viewYaw, float viewPitch) {
        renderPartial = partial;
        double yaw = Math.toRadians(viewYaw);
        double pitch = Math.toRadians(viewPitch);
        rotationX = Math.cos(yaw);
        rotationZ = Math.sin(yaw);
        rotationYZ = -rotationZ * Math.sin(pitch);
        rotationXY = rotationX * Math.sin(pitch);
        rotationXZ = Math.cos(pitch);
    }

    static void bind() {
        glEnable(GL_TEXTURE_2D);
        Minecraft.getMinecraft().getTextureManager().bindTexture(ATLAS);
    }

    // Only switch blend mode between complete triangles. The enclosing pass owns the final glEnd.
    static void blend(int destination) {
        glEnd();
        glBlendFunc(GL_SRC_ALPHA, destination);
        glBegin(GL_TRIANGLES);
        flat();
    }

    static void atlas(ResourceLocation texture, int destination) {
        glEnd();
        try {
            Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
            glBlendFunc(GL_SRC_ALPHA, destination);
        } finally {
            glBegin(GL_TRIANGLES);
            flat();
        }
    }

    static void flat() {
        glTexCoord2f(0.125f, 0.125f);
    }

    static double clamp(double t) {
        return Math.max(0, Math.min(1, t));
    }

    static double smooth(double t) {
        t = clamp(t);
        return t * t * (3 - 2 * t);
    }

    static double random(int seed) {
        int value = seed * 0x9E3779B9 + 0x13579412;
        value = (value ^ value >>> 16) * 0x7FEB352D;
        value = (value ^ value >>> 15) * 0x846CA68B;
        return ((value ^ value >>> 16) & 0x7fffffff) / 2147483648.0;
    }

    static Vec3 point(double x, double y, double z) {
        return Vec3.createVectorHelper(x, y, z);
    }

    static double mix(double start, double end, double f) {
        return start + (end - start) * f;
    }

    static Vec3 along(Vec3 a, Vec3 b, double f) {
        return point(mix(a.xCoord, b.xCoord, f), mix(a.yCoord, b.yCoord, f), mix(a.zCoord, b.zCoord, f));
    }

    static Vec3 offset(Vec3 p, Vec3 delta) {
        return p.addVector(delta.xCoord, delta.yCoord, delta.zCoord);
    }

    static Vec3 scaled(Vec3 v, double k) {
        return point(v.xCoord * k, v.yCoord * k, v.zCoord * k);
    }

    static Vec3 polar(Vec3 center, double angle, double radius, double y) {
        return center.addVector(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    }

    // The preview faces SOUTH. MachineRenderer applies the same rotation to the structure.
    static Vec3 local(MachineEntity entity, double x, double y, double z) {
        double yaw = Math.toRadians(mix(entity.prevRotationYaw, entity.rotationYaw, renderPartial));
        return point(x * Math.cos(yaw) - z * Math.sin(yaw), y, x * Math.sin(yaw) + z * Math.cos(yaw));
    }

    static Vec3 local(MachineEntity entity, Vec3 p) {
        return local(entity, p.xCoord, p.yCoord, p.zCoord);
    }

    static Vec3 screen(Vec3 origin, double right, double up) {
        return origin.addVector(right * rotationX + up * rotationYZ, up * rotationXZ,
            right * rotationZ + up * rotationXY);
    }

    static void color(int rgb, double alpha) {
        glColor4d((rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0, clamp(alpha));
    }

    static void vertex(Vec3 pos) {
        glVertex3d(pos.xCoord, pos.yCoord, pos.zCoord);
    }

    static void textured(Vec3 p, double u, double v) {
        glTexCoord2d(u, v);
        vertex(p);
    }

    // Tile 8 occupies the four lower-left cells so the fine ground fissures stay sharp.
    static void quad(int tile, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, double alpha) {
        ribbon(tile, a, b, d, c, 0, 1, rgb, alpha, alpha);
    }

    static void ribbon(int tile, Vec3 a, Vec3 b, Vec3 c, Vec3 d, double from, double to,
                       int rgb, double alpha, double endAlpha) {
        if (alpha <= 0 && endAlpha <= 0) return;
        double span = (tile == MAGMA ? 0.5 : 0.25) - 0.002;
        double u = tile % 4 * 0.25 + 0.001;
        double v = tile / 4 * 0.25 + 0.001;
        strip(a, b, c, d, u + from * span, u + to * span, v, v + span, rgb, alpha, endAlpha);
        flat();
    }

    static void strip(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double left, double right, double top, double bottom,
                      int rgb, double alpha, double endAlpha) {
        color(rgb, alpha);
        textured(a, left, top);
        textured(b, left, bottom);
        color(rgb, endAlpha);
        textured(c, right, top);
        textured(c, right, top);
        textured(d, right, bottom);
        color(rgb, alpha);
        textured(b, left, bottom);
    }

    static void sprite(int tile, Vec3 p, double w, double h, double angle, int rgb, double alpha) {
        if (alpha <= 0 || w <= 0 || h <= 0) return;
        double x = w * Math.cos(angle), y = w * Math.sin(angle);
        double dx = -h * Math.sin(angle), dy = h * Math.cos(angle);
        quad(tile, screen(p, -x - dx, -y - dy), screen(p, -x + dx, -y + dy),
            screen(p, x + dx, y + dy), screen(p, x - dx, y - dy), rgb, alpha);
    }

    // Sample a circular part of an atlas tile. Fade only its rim so the exact collision
    // boundary stays legible when an ice sheet lies over the arena markings.
    static void groundDisc(int tile, Vec3 p, double radius, double angle, int rgb, double alpha) {
        double u = (tile % 4 + 0.5) * 0.25, v = (tile / 4 + 0.5) * 0.25;
        groundDisc(p, radius, angle, rgb, alpha, u, v, 1);
    }

    static void groundDisc(Vec3 p, double radius, double angle, int rgb, double alpha,
                           double u, double v, double tileSpan) {
        groundDisc(p, radius, angle, rgb, alpha, u, v, tileSpan, tileSpan);
    }

    static void groundDisc(Vec3 p, double radius, double angle, int rgb, double alpha,
                           double u, double v, double spanU, double spanV) {
        if (radius <= 0 || alpha <= 0) return;
        double rimU = 0.124 * spanU, rimV = 0.124 * spanV;
        double innerU = 0.106 * spanU, innerV = 0.106 * spanV;
        final int sides = 48;
        double s = Math.sin(angle), c = Math.cos(angle);
        for (int i = 0; i < sides; i++) {
            double a = i * TAU / sides, b = (i + 1) * TAU / sides;
            double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b);
            Vec3 l = p.addVector(radius * (ca * c - sa * s), 0, radius * (ca * s + sa * c));
            Vec3 r = p.addVector(radius * (cb * c - sb * s), 0, radius * (cb * s + sb * c));
            Vec3 m = along(p, l, 0.86), n = along(p, r, 0.86);
            color(rgb, alpha);
            textured(p, u, v);
            textured(m, u + ca * innerU, v + sa * innerV);
            textured(n, u + cb * innerU, v + sb * innerV);
            textured(m, u + ca * innerU, v + sa * innerV);
            textured(n, u + cb * innerU, v + sb * innerV);
            color(rgb, 0);
            textured(l, u + ca * rimU, v + sa * rimV);
            textured(l, u + ca * rimU, v + sa * rimV);
            textured(r, u + cb * rimU, v + sb * rimV);
            color(rgb, alpha);
            textured(n, u + cb * innerU, v + sb * innerV);
        }
        flat();
    }

    static void ground(int tile, Vec3 p, double radius, double angle, int rgb, double alpha) {
        double x = Math.cos(angle) * radius, z = Math.sin(angle) * radius;
        quad(tile, p.addVector(-x + z, 0, -z - x), p.addVector(-x - z, 0, -z + x),
            p.addVector(x - z, 0, z + x), p.addVector(x + z, 0, z - x), rgb, alpha);
    }

    private static void billboard(Vec3 p, double right, double up) {
        glVertex3d(p.xCoord + right * rotationX + up * rotationYZ, p.yCoord + up * rotationXZ,
            p.zCoord + right * rotationZ + up * rotationXY);
    }

    // A unit transverse axis for textured ribbons, including near-vertical shots.
    static Vec3 screenNormal(Vec3 a, Vec3 b) {
        double x = b.xCoord - a.xCoord, y = b.yCoord - a.yCoord, z = b.zCoord - a.zCoord;
        double right = x * rotationX + z * rotationZ;
        double up = x * rotationYZ + y * rotationXZ + z * rotationXY;
        double length = Math.max(0.001, Math.hypot(right, up));
        return screen(point(0, 0, 0), -up / length, right / length);
    }

    // Project the stroke onto the camera plane so vertical strikes stay legible at any player yaw.
    static void stroke(Vec3 a, Vec3 b, double startWidth, double endWidth, int rgb, double alpha) {
        if (alpha <= 0) return;
        double x = b.xCoord - a.xCoord, y = b.yCoord - a.yCoord, z = b.zCoord - a.zCoord;
        double right = x * rotationX + z * rotationZ;
        double up = x * rotationYZ + y * rotationXZ + z * rotationXY;
        double length = Math.sqrt(right * right + up * up);
        if (length < 0.0001) return;
        double nx = -up / length, ny = right / length;
        double ax = startWidth * nx, ay = startWidth * ny;
        double bx = endWidth * nx, by = endWidth * ny;
        color(rgb, alpha);
        billboard(a, -ax, -ay);
        billboard(a, ax, ay);
        billboard(b, bx, by);
        if (endWidth > 0) {
            billboard(b, bx, by);
            billboard(b, -bx, -by);
            billboard(a, -ax, -ay);
        }
    }

    static void beam(Vec3 a, Vec3 b, double width, int rgb, double alpha) {
        if (alpha <= 0 || width <= 0) return;
        double x = b.xCoord - a.xCoord, y = b.yCoord - a.yCoord, z = b.zCoord - a.zCoord;
        double right = x * rotationX + z * rotationZ;
        double up = x * rotationYZ + y * rotationXZ + z * rotationXY;
        double size = width * 5 / Math.max(0.001, Math.hypot(right, up));
        double dx = -up * size, dy = right * size;
        ribbon(BLUR, screen(a, dx, dy), screen(a, -dx, -dy), screen(b, dx, dy), screen(b, -dx, -dy),
            0, 1, rgb, alpha * 0.76, alpha * 0.76);
        stroke(a, b, width, width, rgb, alpha);
        stroke(a, b, width * 0.52, width * 0.52, LIGHT, alpha);
    }

    static void glow(Vec3 at, double radius, int rgb, double alpha) {
        sprite(HALO, at, radius, radius, 0, rgb, alpha);
    }

    static void flash(Vec3 at, double radius, int rgb, double alpha) {
        // Keep the centre of a flare just clear of an oblique casing face without disabling depth.
        double relief = Math.min(0.69, radius * 0.34);
        at = at.addVector(relief * rotationZ * rotationXZ,
            relief * (rotationX * rotationXY - rotationZ * rotationYZ), -relief * rotationX * rotationXZ);
        glow(at, radius * 2.4, rgb, alpha * 0.73);
        glow(at, radius * 0.94, LIGHT, alpha);
        sprite(GLINT, at, radius * 1.65, radius * 1.65, 0.4, WHITE, alpha);
    }

    static void fleck(Vec3 at, double size, double angle, int rgb, double opacity) {
        double x = Math.cos(angle) * size;
        double y = Math.sin(angle) * size;
        color(rgb, opacity);
        billboard(at, x, y);
        billboard(at, -y, x);
        billboard(at, -x, -y);
        billboard(at, -x, -y);
        billboard(at, y, -x);
        billboard(at, x, y);
    }

    static void band(Vec3 at, double radius, double thickness, double start, double sweep,
                     int rgb, double opacity) {
        if (opacity <= 0 || radius <= 0 || sweep <= 0) return;
        int n = Math.max(3, (int) Math.ceil(sweep * 10));
        double r = Math.max(0, radius - thickness);
        double x = Math.cos(start), z = Math.sin(start);
        double cx = at.xCoord, y = at.yCoord, cz = at.zCoord;
        color(rgb, opacity);
        for (int i = 1; i <= n; i++) {
            double a = start + sweep * i / n;
            double dx = Math.cos(a), dz = Math.sin(a);
            glVertex3d(cx + x * radius, y, cz + z * radius);
            glVertex3d(cx + dx * radius, y, cz + dz * radius);
            glVertex3d(cx + x * r, y, cz + z * r);
            if (r > 0) {
                glVertex3d(cx + x * r, y, cz + z * r);
                glVertex3d(cx + dx * r, y, cz + dz * r);
                glVertex3d(cx + dx * radius, y, cz + dz * radius);
            }
            x = dx;
            z = dz;
        }
    }

    static void ring(Vec3 at, double radius, double thickness, int rgb, double opacity) {
        band(at, radius, thickness, 0, TAU, rgb, opacity);
    }

    static void shard(Vec3 base, Vec3 tip, double width, double alpha) {
        Vec3 axis = point(tip.xCoord - base.xCoord, tip.yCoord - base.yCoord, tip.zCoord - base.zCoord).normalize();
        Vec3 normal = Math.abs(axis.yCoord) < 0.91 ? point(0, 1, 0) : point(1, 0, 0);
        Vec3 side = scaled(axis.crossProduct(normal).normalize(), width);
        Vec3 face = axis.crossProduct(side);
        Vec3 a = offset(base, side), b = offset(base, face);
        Vec3 c = offset(base, scaled(side, -1)), d = offset(base, scaled(face, -1));
        facet(a, b, tip, 0x7FD5F6, alpha);
        facet(b, c, tip, 0xACE8FF, alpha);
        facet(c, d, tip, 0x397FB9, alpha);
        facet(d, a, tip, 0x5CB6F5, alpha);
        stroke(a, tip, width * 0.096, 0.007, WHITE, alpha);
        stroke(c, tip, width * 0.067, 0.007, WHITE, alpha);
    }

    private static void facet(Vec3 a, Vec3 b, Vec3 tip, int rgb, double alpha) {
        color(rgb, alpha * 0.69);
        vertex(a);
        vertex(b);
        color(0xE2FFFF, alpha);
        vertex(tip);
    }

    static void crystal(Vec3 base, double angle, double height, double width, double opacity) {
        Vec3 tip = base.addVector(Math.cos(angle) * height * 0.42, height, Math.sin(angle) * height * 0.42);
        for (int i = 0; i < 4; i++) {
            double phi = angle + i * Math.PI / 2;
            double x = Math.cos(phi) * width, z = Math.sin(phi) * width;
            color(0xE2FFFF, opacity);
            vertex(tip);
            color(i % 2 == 0 ? 0x35BCE8 : 0x87F4FF, opacity * 0.85);
            glVertex3d(base.xCoord + x, base.yCoord, base.zCoord + z);
            glVertex3d(base.xCoord - z, base.yCoord, base.zCoord + x);
        }
        stroke(tip, base, 0.024, 0, 0xF9FFFF, opacity);
    }

    // A deterministic burst. Rendering the same simulation time twice produces identical sparks.
    static void sparks(Vec3 center, int tint, int count, double reach, double progress) {
        if (progress < 0 || progress >= 1) return;
        double fade = 1 - progress;
        double motion = 1 - fade * fade;
        for (int i = 0; i < count; i++) {
            double angle = i * 2.39996;
            double length = reach * (0.44 + 0.56 * Math.abs(Math.sin(i * 5.26 + 0.31)));
            double x = Math.cos(angle) * length;
            double z = Math.sin(angle) * length;
            double y = (0.33 + Math.sin(i * 1.17)) * length;
            Vec3 head = center.addVector(x * motion, y * motion - reach * progress * progress, z * motion);
            Vec3 tail = head.addVector(-x * 0.25 * fade, -y * 0.25 * fade + reach * progress * 0.14,
                -z * 0.25 * fade);
            double size = (0.046 + 0.008 * reach) * (0.35 + fade);
            stroke(head, tail, size, 0, tint, fade);
            fleck(head, size, angle + progress * 4, i % 3 == 0 ? LIGHT : tint, fade);
        }
    }
}
