package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.FxGeometry.*;
import static org.lwjgl.opengl.GL11.*;

import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.FilmPlan;
import cn.aivideo.machinearena.MachineEntity;

/** A stationary circular deck. All coordinates here are in blocks, in the opening camera frame. */
final class ArenaFloor {
    static void draw(MachineEntity left, float partialTick, boolean studio) {
        MachineEntity right = left.rival();
        if (right == null) return;
        double time = left.value(TIME) + left.combatPartial(partialTick);
        double fade = Math.min(1, (time + Duel.COUNTDOWN + 1) / 9);
        if (left.value(FINISH) >= 0) {
            int outro = left.filmLength() == 0 ? Duel.AFTERMATH : FilmPlan.OUTRO;
            fade = Math.min(fade, (outro - time + left.value(FINISH)) / 12);
        }
        if (fade <= 0) return;
        double radius = Duel.radius(left.kind(), right.kind());
        glPushMatrix();
        glPushAttrib(GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT | GL_CURRENT_BIT | GL_DEPTH_BUFFER_BIT | GL_LIGHTING_BIT);
        try {
            glTranslated(left.arenaX() - mix(left.lastTickPosX, left.posX, partialTick),
                left.value(GROUND) + 0.023 - mix(left.lastTickPosY, left.posY, partialTick),
                left.arenaZ() - mix(left.lastTickPosZ, left.posZ, partialTick));
            glRotatef(-left.viewYaw(), 0, 1, 0);
            glDisable(GL_LIGHTING);
            glDisable(GL_TEXTURE_2D);
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            glShadeModel(GL_SMOOTH);
            glBegin(GL_TRIANGLES);
            try {
                if (studio) surround(radius);
                deck(radius, fade);
                rail(radius, fade, time);
            } finally {
                glEnd();
            }
        } finally {
            glPopAttrib();
            glPopMatrix();
        }
    }

    // The automatic cameras look down into a recessed, unlit gallery. Free view deliberately
    // shows the surrounding Minecraft world and the same projected fighting surface.
    private static void surround(double r) {
        double edge = r + 23;
        for (int i = 0; i < 128; i++) {
            double a = i * TAU / 128, b = (i + 1) * TAU / 128;
            double ax = Math.cos(a) * edge, az = Math.sin(a) * edge;
            double bx = Math.cos(b) * edge, bz = Math.sin(b) * edge;
            color(0x050A12, 1);
            glVertex3d(ax, 0, az);
            glVertex3d(bx, 0, bz);
            glVertex3d(bx, 140, bz);
            glVertex3d(ax, 0, az);
            glVertex3d(bx, 140, bz);
            glVertex3d(ax, 140, az);

            color(0x152536, 1);
            glVertex3d(0, 0, 0);
            color(0x050A12, 1);
            vertexAt(edge, a);
            vertexAt(edge, b);
        }
        arc(r + 1.86, 0.94, 0, TAU, 0x02060C, 1);
        arc(r + 4.86, 2.98, 0, TAU, 0x101D2C, 1);
        arc(r + 4.92, 0.09, 0, TAU, 0x344961, 0.88);
        arc(r + 5.79, 0.76, 0, TAU, 0x02060B, 1);
        arc(r + 11.6, 0.07, 0, TAU, 0x2F4257, 0.53);
        for (int i = 0; i < 32; i++) {
            double a = i * TAU / 32;
            int tone = i % 4 == 0 ? 0x26374A : 0x192737;
            arc(r + 4.71, 2.74, a - 0.094, 0.188, tone, 0.93);
            arc(r + 2.17, 0.17, a - 0.093, 0.186, 0x496074, 0.66);
            arc(r + 4.68, 0.14, a - 0.092, 0.184, 0x344B5E, 0.70);
            arc(r + 3.60, 0.51, a - 0.052, 0.104, 0x0C1420, 0.94);
            arc(r + 3.45, 0.17, a - 0.042, 0.084, 0x79B3D9, i % 4 == 0 ? 0.69 : 0.26);
            double x = Math.cos(a), z = Math.sin(a);
            color(0x203040, 0.62);
            line(x * (r + 6), z * (r + 6), x * (r + 16), z * (r + 16), 0.082);
            if (i % 4 != 0) continue;
            for (int j = 0; j < 3; j++) {
                arc(r + 7.6 + j * 0.66, 0.38, a - 0.052, 0.104, 0x35526A, 0.40);
            }
        }
    }

    private static void deck(double r, double fade) {
        // Broad radial falloff and widely spaced survey lines keep flight paths readable.
        for (int i = 0; i < 128; i++) {
            double a = i * TAU / 128, b = (i + 1) * TAU / 128;
            color(0x273C50, 0.995 * fade);
            glVertex3d(0, 0, 0);
            color(0x101D2D, 0.99 * fade);
            vertexAt(r, a);
            vertexAt(r, b);
        }
        color(0x85B1D0, 0.115 * fade);
        double edge = r - 1.38;
        for (int i = 0; i < edge; i += 4) {
            double span = Math.sqrt(edge * edge - i * i);
            line(i, -span, i, span, 0.035);
            line(-span, i, span, i, 0.035);
            if (i > 0) {
                line(-i, -span, -i, span, 0.035);
                line(-span, -i, span, -i, 0.035);
            }
        }

        double mid = r * 0.53;
        double core = Math.min(5.2, r * 0.167);
        arc(mid, 0.052, 0, TAU, 0x7EA4C4, 0.30 * fade);
        arc(core + 0.38, 0.06, 0, TAU, 0x8AB6D9, 0.54 * fade);
        arc(core, core, 0, TAU, 0x142436, 0.72 * fade);
        arc(core, 0.23, 0, TAU, 0x55819B, 0.55 * fade);
        arc(core - 0.52, 0.045, 0, TAU, 0x82A8BD, 0.49 * fade);
        for (int i = 0; i < 24; i++) {
            double a = i * TAU / 24;
            arc(core + 0.69, 0.16, a - 0.024, 0.048, 0x86A8BC, 0.63 * fade);
            if (i % 3 != 0) continue;
            arc(mid + 0.07, 0.16, a - 0.065, 0.13, 0x99BAD0, 0.59 * fade);
            arc(core + 0.15, 0.24, a - 0.23, 0.46, 0x91B6CD, 0.47 * fade);
        }
        // Split lightning mark at the fixed origin of the field.
        color(0x8BAFC7, 0.61 * fade);
        double k = core * 0.59;
        triangle(-0.15 * k, k, 0.55 * k, -0.13 * k, -0.16 * k, -0.13 * k);
        triangle(0.15 * k, -k, -0.55 * k, 0.13 * k, 0.16 * k, 0.13 * k);
    }

    private static void rail(double r, double fade, double time) {
        boolean hot = time > Duel.OVERCLOCK;
        arc(r + 0.97, 1.95, 0, TAU, 0x050D18, fade);
        arc(r + 0.87, 0.53, 0, TAU, 0x41596B, fade);
        arc(r + 0.88, 0.072, 0, TAU, 0x98B7C7, fade);
        arc(r - 1.28, 0.06, 0, TAU, 0x7293AD, 0.60 * fade);
        for (int i = 0; i < 32; i++) {
            double a = i * TAU / 32;
            int tint = hot ? 0xFF833C : Math.cos(a) >= 0 ? ArenaUi.GOLD : ArenaUi.BLUE;
            arc(r + 0.84, 0.56, a - 0.095, 0.19, i % 2 == 0 ? 0x273E56 : 0x314B62, fade);
            arc(r + 0.16, 0.42, a - 0.096, 0.192, tint, 0.33 * fade);
            arc(r + 0.08, 0.14, a - 0.094, 0.188, tint, fade);
            arc(r - 0.41, 0.40, a - 0.086, 0.172, 0x203345, fade);
            if (i % 4 == 0) {
                arc(r + 0.68, 0.33, a - 0.071, 0.142, tint, fade);
                arc(r + 0.59, 0.095, a - 0.064, 0.128, LIGHT, 0.92 * fade);
                for (int j = -2; j <= 2; j++) {
                    double theta = a + j * 0.58 / r;
                    double len = j == 0 ? 1.15 : 0.64;
                    double x = Math.cos(theta), z = Math.sin(theta);
                    color(tint, 0.87 * fade);
                    line(x * (r - 1.42), z * (r - 1.42), x * (r - 1.42 - len), z * (r - 1.42 - len), 0.15);
                }
            } else {
                arc(r + 0.68, 0.16, a - 0.004, 0.008, 0x92ACBD, 0.85 * fade);
                arc(r - 0.52, 0.16, a - 0.028, 0.056, tint, 0.64 * fade);
            }
        }
        double age = hot ? time - Duel.OVERCLOCK : time;
        if (age >= 0 && age < 22) {
            double t = age / 22;
            double pulse = r * (1 - (1 - t) * (1 - t));
            arc(pulse, 0.22, 0, TAU, hot ? 0xFF8A37 : 0x8FEAFF, 0.7 * (1 - t) * fade);
        }
    }

    private static void arc(double r, double width, double start, double sweep, int tint, double alpha) {
        double inner = Math.max(0, r - width);
        int n = Math.max(1, (int) Math.ceil(sweep * 128 / TAU));
        color(tint, alpha);
        for (int i = 0; i < n; i++) {
            double a = start + i * sweep / n, b = start + (i + 1) * sweep / n;
            vertexAt(r, a);
            vertexAt(r, b);
            vertexAt(inner, a);
            vertexAt(inner, a);
            vertexAt(inner, b);
            vertexAt(r, b);
        }
    }

    private static void vertexAt(double r, double a) {
        glVertex3d(r * Math.cos(a), 0, r * Math.sin(a));
    }

    private static void line(double x, double z, double u, double v, double width) {
        double scale = width * 0.5 / Math.hypot(u - x, v - z);
        double dx = (v - z) * scale, dz = (x - u) * scale;
        triangle(x + dx, z + dz, u + dx, v + dz, u - dx, v - dz);
        triangle(u - dx, v - dz, x - dx, z - dz, x + dx, z + dz);
    }

    private static void triangle(double x, double z, double u, double v, double p, double q) {
        glVertex3d(x, 0, z);
        glVertex3d(u, 0, v);
        glVertex3d(p, 0, q);
    }
}
