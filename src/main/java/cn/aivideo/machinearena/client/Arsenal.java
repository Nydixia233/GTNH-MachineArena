package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

/** Two atlases of 512 px cells. Keep filters inside the transparent gutters.
 * Draw complete groups between begin() and end() so a curved trail binds only once. */
enum Arsenal {
    SHEET, WATER, FORK, FLYWHEEL,
    BLADE, JET, CABLE, RAY,
    PRESSURE, MELT, LENS, FILINGS;

    private static final ResourceLocation WEAPONS = new ResourceLocation("machinearena", "textures/arsenal.png");
    private static final ResourceLocation CONTACTS = new ResourceLocation("machinearena", "textures/contacts.png");
    private final int columns = ordinal() < 8 ? 4 : 2;
    private final double u = (ordinal() % columns + 0.5) / columns;
    private final double v = (ordinal() / columns % 2 + 0.5) * 0.5;

    static void begin(int destination) {
        atlas(WEAPONS, destination);
    }

    static void contacts(int destination) {
        atlas(CONTACTS, destination);
    }

    static void end() {
        atlas(ATLAS, GL_ONE_MINUS_SRC_ALPHA);
    }

    // Sample only the exposed area as a front travels across a fixed decal.
    void disc(Vec3 at, double radius, double angle, double front, int tint, double alpha) {
        groundDisc(at, radius * front, angle, tint, alpha, u, v, front * 4 / columns, front * 2);
    }

    // Lift the inner turns of the same sheet into a helical funnel around the moving rotor.
    void whirlpool(Vec3 center, double radius, double angle, double lift, double fade) {
        final int sides = 48;
        final int rows = 6;
        for (int j = 0; j < rows; j++) {
            double near = 0.18 + 0.82 * j / rows;
            double far = 0.18 + 0.82 * (j + 1) / rows;
            for (int i = 0; i < sides; i++) {
                double left = TAU * i / sides, right = TAU * (i + 1) / sides;
                waterVertex(center, radius, left, near, angle, lift, fade);
                waterVertex(center, radius, right, near, angle, lift, fade);
                waterVertex(center, radius, left, far, angle, lift, fade);
                waterVertex(center, radius, left, far, angle, lift, fade);
                waterVertex(center, radius, right, far, angle, lift, fade);
                waterVertex(center, radius, right, near, angle, lift, fade);
            }
        }
    }

    private void waterVertex(Vec3 center, double radius, double a, double p, double angle, double lift, double fade) {
        double spin = angle + a + 0.9 * (1 - p);
        double height = lift * (1 - p) * (1 - p) * (1 + 0.15 * Math.sin(4 * a + angle));
        color(0xB5FFF3, fade * smooth((p - 0.18) * 7) * smooth((1 - p) * 11));
        textured(polar(center, spin, radius * p, height), u + Math.cos(a) * p * 0.124,
            v + Math.sin(a) * p * 0.248);
    }

    void panel(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double from, double to, int tint, double alpha) {
        double width = 0.992 / columns;
        strip(a, b, c, d, u + (from - 0.5) * width, u + (to - 0.5) * width,
            v - 0.248, v + 0.248, tint, alpha, alpha);
    }

    void ribbon(Vec3 a, Vec3 b, Vec3 normal, double width, double from, double to, int tint, double alpha) {
        Vec3 across = scaled(normal, width), back = scaled(normal, -width);
        panel(offset(a, across), offset(a, back), offset(b, across), offset(b, back), from, to, tint, alpha);
    }

    void flare(Vec3 at, double radius, double angle, int tint, double alpha) {
        double x = radius * Math.cos(angle), y = radius * Math.sin(angle);
        panel(screen(at, -x - y, -y + x), screen(at, -x + y, -y - x),
            screen(at, x - y, y + x), screen(at, x + y, y - x), 0, 1, tint, alpha);
    }
}
