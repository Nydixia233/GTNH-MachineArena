package cn.aivideo.machinearena.client;

import static org.lwjgl.opengl.GL11.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

import cn.aivideo.machinearena.Machine;

/** Shared pixel art, machined edges and gauges in Minecraft GUI coordinates. */
final class ArenaUi {
    static final int GOLD = 0xFFFFB448;
    static final int BLUE = 0xFF49E3EB;
    static final int WHITE = 0xFFF4F8F9;
    static final int MUTED = 0xFFA8BBC7;
    static final int INK = 0xFF060C13;
    static final int STEEL = 0xFF485765;
    static final double TAU = Math.PI * 2;

    private ArenaUi() {}

    static void beginUi() {
        glPushAttrib(GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT | GL_CURRENT_BIT | GL_DEPTH_BUFFER_BIT
            | GL_LIGHTING_BIT | GL_TEXTURE_BIT);
        glDisable(GL_LIGHTING);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDepthMask(false);
        glPushMatrix();
    }

    static void endUi() {
        glPopMatrix();
        glPopAttrib();
    }

    static FontRenderer font() {
        return Minecraft.getMinecraft().fontRenderer;
    }

    static void label(String text, int x, int y, int color) {
        font().drawStringWithShadow(text, x, y, color);
    }

    static void fitLabel(String text, int x, int y, int width, int color) {
        float factor = Math.min(1, width / (float) font().getStringWidth(text));
        glPushMatrix();
        glTranslatef(x, y, 0);
        glScalef(factor, 1, 1);
        label(text, 0, 0, color);
        glPopMatrix();
    }

    static void right(String text, int x, int y, int color) {
        label(text, x - font().getStringWidth(text), y, color);
    }

    static void centered(String text, int x, int y, int color) {
        label(text, x - font().getStringWidth(text) / 2, y, color);
    }

    static void title(String text, float x, float y, float scale, int ink) {
        glPushMatrix();
        glTranslatef(x, y, 0);
        glScalef(scale, scale, 1);
        centered(text, 0, -4, ink);
        glPopMatrix();
    }

    static int alpha(int color, int opacity) {
        return (color & 0xFFFFFF) | Math.max(0, Math.min(255, opacity)) << 24;
    }

    static int blend(int base, int tint, int percent) {
        int red = ((base >> 16 & 255) * (100 - percent) + (tint >> 16 & 255) * percent) / 100;
        int green = ((base >> 8 & 255) * (100 - percent) + (tint >> 8 & 255) * percent) / 100;
        int blue = ((base & 255) * (100 - percent) + (tint & 255) * percent) / 100;
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    private static void color(int argb) {
        glColor4ub((byte) (argb >> 16), (byte) (argb >> 8), (byte) argb, (byte) (argb >>> 24));
    }

    private static void begin(int primitive) {
        glDisable(GL_TEXTURE_2D);
        glDisable(GL_ALPHA_TEST);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glShadeModel(GL_SMOOTH);
        glBegin(primitive);
    }

    private static void end() {
        glEnd();
        glShadeModel(GL_FLAT);
        glEnable(GL_TEXTURE_2D);
        glEnable(GL_ALPHA_TEST);
        glColor4f(1, 1, 1, 1);
    }

    private static void quad(double x, double y, double w, double h, double slant) {
        glVertex2d(x + slant, y);
        glVertex2d(x + w + slant, y);
        glVertex2d(x + w, y + h);
        glVertex2d(x, y + h);
    }

    static void fill(int x, int y, int w, int h, int ink) {
        if (w == 0 || h == 0) return;
        begin(GL_QUADS);
        color(ink);
        quad(x, y, w, h, 0);
        end();
    }

    static void slash(int x, int y, int w, int h, int slant, int top, int bottom) {
        begin(GL_QUADS);
        color(top);
        glVertex2i(x + slant, y);
        glVertex2i(x + w + slant, y);
        color(bottom);
        glVertex2i(x + w, y + h);
        glVertex2i(x, y + h);
        end();
    }

    static void plate(int x, int y, int w, int h, int cut, int top, int bottom) {
        if (w <= 0 || h <= 0) return;
        int c = Math.min(cut, Math.min(w, h) / 2);
        begin(GL_TRIANGLE_FAN);
        color(top);
        glVertex2i(x + c, y);
        glVertex2i(x + w - c, y);
        glVertex2i(x + w, y + c);
        color(bottom);
        glVertex2i(x + w, y + h - c);
        glVertex2i(x + w - c, y + h);
        glVertex2i(x + c, y + h);
        glVertex2i(x, y + h - c);
        color(top);
        glVertex2i(x, y + c);
        end();
    }

    static void bezel(int x, int y, int w, int h, int cut, int edge, int top, int bottom) {
        plate(x, y + 1, w, h + 1, cut, 0x80000000, 0x90000000);
        plate(x, y, w, h, cut, INK, INK);
        plate(x + 1, y + 1, w - 2, h - 2, cut - 1, edge, blend(INK, edge, 55));
        plate(x + 2, y + 2, w - 4, h - 4, Math.max(0, cut - 2), top, bottom);
    }

    static void stripes(int x, int y, int height, int direction, int ink) {
        begin(GL_QUADS);
        for (int i = 0; i < 3; i++) {
            color(alpha(ink, 240 - i * 65));
            quad(x + direction * i * 5, y, 3 * direction, height, direction * height * 0.45);
        }
        end();
    }

    static void glow(double x, double y, double rx, double ry, int ink) {
        begin(GL_TRIANGLE_FAN);
        color(ink);
        glVertex2d(x, y);
        color(alpha(ink, 0));
        for (int i = 0; i <= 48; i++) {
            double a = TAU * i / 48;
            glVertex2d(x + Math.cos(a) * rx, y + Math.sin(a) * ry);
        }
        end();
    }

    static void arc(double x, double y, double rx, double ry, double thickness,
                    double start, double span, int ink) {
        int segments = Math.max(3, (int) Math.ceil(span * 12));
        begin(GL_TRIANGLE_STRIP);
        color(ink);
        for (int i = 0; i <= segments; i++) {
            double a = start + span * i / segments;
            double dx = Math.cos(a), dy = Math.sin(a);
            glVertex2d(x + dx * rx, y + dy * ry);
            glVertex2d(x + dx * (rx - thickness), y + dy * (ry - thickness));
        }
        end();
    }

    static void grid(int x, int y, int w, int h, int color) {
        begin(GL_QUADS);
        color(alpha(color, 15));
        for (int offset = 0; offset < w / 2; offset += 14) {
            quad(x + w / 2 - offset, y, 0.45, h, 0);
            if (offset > 0) quad(x + w / 2 + offset, y, 0.45, h, 0);
        }
        for (int offset = 7; offset < h; offset += 14) quad(x, y + offset, w, 0.45, 0);
        color(alpha(color, 66));
        for (int i = 0; i <= h - 8; i += 5) {
            int length = i % 20 == 0 ? 4 : 2;
            quad(x + 2, y + i + 4, length, 0.65, 0);
            quad(x + w - 2, y + i + 4, -length, 0.65, 0);
        }
        end();
    }

    static void chevron(int x, int y, int dir, int ink) {
        begin(GL_QUADS);
        color(ink);
        quad(x + dir, y - 5, 3 * dir, 5, -5 * dir);
        quad(x - 4 * dir, y, 3 * dir, 5, 5 * dir);
        end();
    }

    // One authored sprite per skill. Bright pixels pick up the same light as the metal rim.
    enum Glyph {
        HAMMER("...+++++.....", "..+#####++...", ".+########+..", ".+##**#####+.",
               ".+**..**###*.", "..*..+##***..", "....+##*.....", "...+##*......",
               "..+##*.......", ".+##*........", "+##*.........", "##*..........", "**..........."),
        SNOW("......+......", "....+.#.+....", ".....+#+.....", ".+....#....+.",
             ".#+..+#+..+#.", "..##+...+##..", "....#.+.#....", "..##+...+##..",
             ".#+..+#+..+#.", ".+....#....+.", ".....+#+.....", "....+.#.+....", "......+......"),
        SAW(".....+++.....", "..+..###++...", "..#+######..+", ".+####**####*",
            ".+###....##*.", "+###..++..##.", "+##*..##..##*", ".##..****.##*",
            ".###....####.", "*####**###**.", "*..######**..", "...**###..*..", ".....***....."),
        BOLT("......+++++..", ".....+###+...", "....+###+....", "...+###+.....",
             "..+####+++++.", ".+########*..", ".*****###*...", ".....###*....",
             "....+##*.....", "...+##*......", "..+#*........", ".+*..........", "+............"),
        VORTEX(".....+++++...", "...+###**##..", "..+#*.....##.", ".+#..+++...#.", ".#..+****..#*",
               "+#.+##..+#.#*", "##.##.+..#.#*", "##..#*#+.#.#.", ".##..**..#*..", "..##....#*...",
               "...*#####....", "....****.....", "............."),
        DISC("....+++++....", "..+#**#**#+..", ".+#...#...#+.", ".#*..+#...*#.", "#*...##....*#",
             "#*...++#+++*#", "######.######", "#*+++##+...*#", "#*....##...*#", ".#*...#+..*#.",
             ".+#...#...#+.", "..+#**#**#+..", "....*****...."),
        WIRE("..+.......+..", ".+#+.....+#+.", "+##*+++++*##+", ".*#*#####*#*.", "..#*.....*#..",
             "..##+++++##..", "..#*#####*#..", "..##+++++##..", "..#*.....*#..", ".+#*#####*#+.",
             "+##*+++++*##+", ".***.....***.", "............."),
        LASER("......+......", "......#...+..", "..+...#..##*.", "...+....##*..", "......+##*...",
              ".....+##*....", "++##.##*.##++", "....##*......", "...##*.+.....", "..##*...+....",
              ".##*..#..+...", ".**...#......", "......+......"),
        HEART(".++...++.", "+##+.+##+", "+#######+", "#########", "*#######*", ".*#####*.", "..*###*..", "...*#*...", "....*...."),
        SWORD(".......++", "......+##", ".....+##.", "....+##..", ".+.+##...", "..###....", "..*##+...", ".#*..*...", "#*......."),
        SHIELD("....+....", "..++#++..", "+#######+", "+###*###*", "+###*###*", ".###*##*.", ".###*##*.", "..##*#*..", "....*...."),
        SHUFFLE("........+..", "........#+.", "###...####+", "...#.#..#*.", "....#...*..", "...#.#.....",
                "###...#.#+.", ".......###+", "........#*.", "........*.."),
        BACK("...+......", "..+#......", ".+########", "+#########", ".####...##", "..##....##", "...#....##", ".....####*", ".....****."),
        TROPHY("..+++++++++..", "..+#######+..", "++#########++", "+.+#######+.+",
               "#.+#######*.#", ".#*#######*#.", "..**#####**..", "....*###*....",
               ".....***.....", "......#......", ".....###.....", "...+++++++...", "..*********..");

        private final String[] rows;

        Glyph(String... rows) {
            this.rows = rows;
        }

        static Glyph forMachine(Machine type) {
            switch (type.weapon) {
                case HAMMER: return HAMMER;
                case FROST: return SNOW;
                case BLADE: return SAW;
                case ARC: return BOLT;
                case VORTEX: return VORTEX;
                case DISC: return DISC;
                case WIRE: return WIRE;
                case LASER: return LASER;
                default: throw new IllegalArgumentException(type.key);
            }
        }

        void draw(int x, int y, int ink) {
            int highlight = blend(ink, WHITE, 68);
            int shadow = blend(ink, INK, 36);
            begin(GL_QUADS);
            for (int j = 0; j < rows.length; j++) {
                String row = rows[j];
                for (int i = 0; i < row.length(); i++) {
                    char pixel = row.charAt(i);
                    if (pixel == '.') continue;
                    color(pixel == '+' ? highlight : pixel == '*' ? shadow : ink);
                    quad(x + i, y + j, 1, 1, 0);
                }
            }
            end();
        }
    }
}
