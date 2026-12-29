package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.FxGeometry.*;
import static com.gtnewhorizon.gtnhlib.util.CoordinatePacker.*;
import static org.lwjgl.opengl.GL11.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;

import blockrenderer6343.client.renderer.ImmediateWorldSceneRenderer;
import cn.aivideo.machinearena.Machine;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/** Geometry derived from the casing-only NEI preview. Shared by both sides of a mirror match.
 * No per-fighter animation state belongs in this cache. */
final class MachineShell {
    static final int BREAK_END = 36;
    private final List<Face> faces = new ArrayList<>();
    private final List<Piece> pieces = new ArrayList<>();
    private final List<Piece> chips = new ArrayList<>();
    private final double halfWidth, halfDepth;

    MachineShell(Machine type, ImmediateWorldSceneRenderer scene, double centerX, double floorY, double centerZ) {
        halfWidth = type.width / 2.0;
        halfDepth = type.depth / 2.0;
        Map<Integer, Piece> groups = new LinkedHashMap<>();
        long[] positions = scene.renderedBlocks.toLongArray();
        Arrays.sort(positions);
        for (long pos : positions) {
            int x = unpackX(pos), y = unpackY(pos), z = unpackZ(pos);
            int dx = (int) (x + 0.5 - centerX), dy = (int) (y - floorY), dz = (int) (z + 0.5 - centerZ);
            int seed = (dx * 43 + dy) * 41 + dz;
            boolean controller = x == 0 && y == 64 && z == 0;
            Vec3 center = point(dx, dy + 0.5, dz);
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                if (scene.renderedBlocks.contains(pack(x + side.offsetX, y + side.offsetY, z + side.offsetZ))) continue;
                faces.add(new Face(center, side, seed, controller));
            }
            int group = group(type, dx, dy, dz);
            groups.computeIfAbsent(group, k -> new Piece(k)).add(pos);
            if (!controller && dy <= 2 && (type == Machine.HAMMER || chips.size() < 12)) {
                Piece chip = new Piece(seed);
                chip.add(pos);
                chips.add(chip);
            }
        }
        pieces.addAll(groups.values());
    }

    // Keep the crown, ram and uprights of the hammer recognisable during the initial break.
    private static int group(Machine type, int x, int y, int z) {
        if (type == Machine.HAMMER) {
            if (y < 2) return 10 + (x + 2) / 2 + (z + 2) / 2 * 3;
            if (x == 0 && z == 0 && y <= 6) return 1;
            if (Math.abs(x) == 2) return x < 0 ? 2 : 3;
            return 0;
        }
        int span = type == Machine.ARC ? 4 : 2;
        return 100 + (x + type.width / 2) / span + (z + type.depth / 2) / span * 16 + y / 3 * 256;
    }

    void ice(Vec3 contact, double elapsed, double fade) {
        for (Face face : faces) {
            double distance = face.center.distanceTo(contact);
            double front = elapsed - 1.18 * distance - random(face.seed) * 2.2;
            if (front < 0) continue;
            double growth = smooth(front / 3.6) * fade;
            double coverage = 0.63 + 0.26 * random(face.seed + 11);
            if (face.controller) coverage *= 0.33;
            face.draw(FROST, growth * coverage);
            if (face.controller || face.side == ForgeDirection.DOWN || random(face.salt + 12) > 0.21) continue;
            // Small icicles grow from the exposed lip, never across the empty centre of a machine.
            double length = (0.25 + 0.59 * random(face.salt + 3)) * growth;
            Vec3 start = along(face.a, face.d, 0.2 + 0.6 * random(face.salt + 4));
            if (face.side == ForgeDirection.UP) {
                crystal(start, face.salt, length, length * 0.28, 0.91 * growth);
            } else if (start.yCoord > 0.5) {
                crystal(start, face.salt, -length * 0.82, length * 0.17, 0.91 * growth);
            }
        }
    }

    // Additive light on the existing shell, with smooth falloff shared by adjacent faces.
    void light(Vec3 center, double radius, int rgb, double alpha) {
        double inverse = 1.0 / (radius * radius);
        double cutoff = (radius + 1) * (radius + 1);
        for (Face face : faces) {
            if (face.center.squareDistanceTo(center) > cutoff) continue;
            litVertex(face.a, center, inverse, rgb, alpha);
            litVertex(face.b, center, inverse, rgb, alpha);
            litVertex(face.c, center, inverse, rgb, alpha);
            litVertex(face.c, center, inverse, rgb, alpha);
            litVertex(face.d, center, inverse, rgb, alpha);
            litVertex(face.a, center, inverse, rgb, alpha);
        }
    }

    private static void litVertex(Vec3 p, Vec3 center, double inverse, int rgb, double alpha) {
        double falloff = Math.max(0, 1 - p.squareDistanceTo(center) * inverse);
        color(rgb, alpha * falloff * falloff);
        vertex(p);
    }

    void seams(double age) {
        for (Face face : faces) {
            double strength = smooth((age - random(face.seed + 23) * 3.1) / 2.4);
            face.draw(SEAM, strength * (0.59 + random(face.salt) * 0.41));
        }
    }

    private static final class Face {
        final Vec3 center, a, b, c, d;
        final ForgeDirection side;
        final boolean controller;
        final int seed, salt;

        Face(Vec3 p, ForgeDirection normal, int seed, boolean controller) {
            this.center = p;
            this.side = normal;
            this.seed = seed;
            this.salt = seed * 13 + normal.ordinal();
            this.controller = controller;
            double edge = 0.507;
            Vec3 mid = p.addVector(0.519 * normal.offsetX, 0.519 * normal.offsetY, 0.519 * normal.offsetZ);
            double x = normal.offsetX == 0 ? edge : 0;
            double z = normal.offsetX == 0 ? 0 : edge;
            double up = normal.offsetY == 0 ? edge : 0;
            double back = normal.offsetY == 0 ? 0 : edge;
            a = mid.addVector(-x, -up, -z - back);
            b = mid.addVector(-x, up, -z + back);
            c = mid.addVector(x, up, z + back);
            d = mid.addVector(x, -up, z - back);
        }

        void draw(int tile, double alpha) {
            switch (salt & 3) {
                case 0: quad(tile, a, b, c, d, WHITE, alpha); break;
                case 1: quad(tile, d, c, b, a, WHITE, alpha); break;
                case 2: quad(tile, b, a, d, c, WHITE, alpha); break;
                default: quad(tile, c, d, a, b, WHITE, alpha); break;
            }
        }
    }

    /** Called with the block atlas bound and the preview's translation already applied. */
    void breakApart(ImmediateWorldSceneRenderer scene, double age, double cx, double floor, double cz) {
        scene.setRenderAllFaces(true);
        try {
            for (Piece piece : pieces) {
                double x = piece.x - cx, y = piece.y - floor, z = piece.z - cz;
                double delay = y < 2 ? 8 + random(piece.key) * 3 : random(piece.key) * 1.5;
                double t = Math.max(0, age - delay);
                double life = 17 + 7 * random(piece.key + 22);
                if (t >= life) continue;
                double p = t / life;
                double scale = 1 - smooth((p - 0.46) / 0.54);
                double angle = Math.atan2(z, x) + (random(piece.key + 4) - 0.5) * 1.15;
                double reach = (4 + 5.2 * random(piece.key + 2)) * (1 - (1 - p) * (1 - p));
                double lift = (y < 2 ? 7 : 12) * p * (1 - p) - (y + 3) * p * p;
                double turn = t * (random(piece.key + 9) - 0.5) * 24;
                // Keep the ram under the leaning crown until it tears free.
                if (piece.key == 0 || piece.key == 1) {
                    angle = 1.23;
                    reach *= piece.key == 0 ? 0.48 : 0.23;
                    turn = 3.48 * t;
                    lift *= 0.69;
                } else if (piece.key == 2 || piece.key == 3) {
                    reach *= 0.58;
                    turn = (piece.key == 2 ? -3.76 : -2.94) * t;
                }
                piece.draw(scene, reach * Math.cos(angle), Math.max(-y + 0.45 * scale, lift),
                    reach * Math.sin(angle), scale, turn, piece.key <= 3 ? 1.8 : Math.sin(angle));
            }
        } finally {
            scene.setRenderAllFaces(false);
        }
    }

    // Reuse tiny samples of the real casing material. These are draw calls, never falling-block entities.
    void debris(ImmediateWorldSceneRenderer scene, double age, boolean explosion,
                double cx, double floor, double cz) {
        if (chips.isEmpty() || age < 0 || age > 28) return;
        scene.setRenderAllFaces(true);
        try {
            int count = explosion ? 48 : 38;
            for (int i = 0; i < count; i++) {
                Piece chip = chips.get((i * 7 + 3) % chips.size());
                double p = (age - 1.65 * random(i + 8)) / (12 + random(i + 16) * 12);
                if (p <= 0 || p >= 1) continue;
                double angle = i * 2.399963 + random(i) * 0.57;
                double dx = (halfWidth * 0.53 + p * (1.76 - 0.76 * p) * (4 + 6.7 * random(55 + i))) * Math.cos(angle);
                double dz = (halfDepth * 0.52 + p * (1.56 - 0.56 * p) * (3 + 5 * random(40 + i))) * Math.sin(angle);
                double height = (explosion ? 3.0 : 0.38) * (1 - p)
                    + (2.5 + 6.8 * random(i + 101)) * p * (1 - p) * 4;
                double scale = (0.12 + 0.51 * random(i + 71)) * (1 - smooth((p - 0.7) / 0.3));
                chip.draw(scene, cx - chip.x + dx, floor - chip.y + height, cz - chip.z + dz,
                    scale, 360 * p * (1 + random(i + 82)) + i * 47, Math.cos(angle));
            }
        } finally {
            scene.setRenderAllFaces(false);
        }
    }

    private static final class Piece {
        final int key;
        final LongArrayList blocks = new LongArrayList();
        double x, y, z;

        Piece(int key) {
            this.key = key;
        }

        void add(long pos) {
            blocks.add(pos);
            double w = 1.0 / blocks.size();
            x = mix(x, unpackX(pos) + 0.5, w);
            y = mix(y, unpackY(pos) + 0.5, w);
            z = mix(z, unpackZ(pos) + 0.5, w);
        }

        void draw(ImmediateWorldSceneRenderer scene, double dx, double dy, double dz,
                  double scale, double turn, double tilt) {
            glPushMatrix();
            try {
                glTranslated(x + dx, y + dy, z + dz);
                glRotated(turn, tilt, 0.43 * tilt, 1);
                glScaled(scale, scale, scale);
                glTranslated(-x, -y, -z);
                scene.renderBlocks(Tessellator.instance, blocks, false);
            } finally {
                glPopMatrix();
            }
        }
    }
}
