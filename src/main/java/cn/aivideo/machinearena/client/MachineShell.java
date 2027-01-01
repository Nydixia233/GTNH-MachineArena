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
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Weapon;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Rules;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/** Geometry derived from the casing-only NEI preview. Shared by both sides of a mirror match.
 * No per-fighter animation state belongs in this cache. */
final class MachineShell {
    static final int BREAK_END = 36;
    private final List<Face> faces = new ArrayList<>();
    private final List<Face> worn = new ArrayList<>();
    private final List<Fracture> cracks = new ArrayList<>();
    private final List<Piece> pieces = new ArrayList<>();
    private final List<Piece> chips = new ArrayList<>();
    private final LongArrayList frame = new LongArrayList(), glass = new LongArrayList();
    private final LongArrayList[] parts = { new LongArrayList(), new LongArrayList(), new LongArrayList() };
    private Piece die, coil;
    private final Face[] vents = new Face[3];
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
            if (!type.occupied(dx + type.width / 2, dy, dz + type.depth / 2)) {
                throw new IllegalStateException(type.title + " 的实际结构和碰撞轮廓不匹配");
            }
            int partIndex = movingPart(type, dx, dy, dz);
            if (partIndex >= 0) parts[partIndex].add(pos);
            else if (window(type, dx, dy, dz)) glass.add(pos);
            else frame.add(pos);
            int seed = (dx * 43 + dy) * 41 + dz;
            boolean controller = x == 0 && y == 64 && z == 0;
            Vec3 center = point(dx, dy + 0.5, dz);
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                if (scene.renderedBlocks.contains(pack(x + side.offsetX, y + side.offsetY, z + side.offsetZ))) continue;
                Face face = new Face(center, side, seed, controller, partIndex >= 0);
                faces.add(face);
                if (!controller && side != ForgeDirection.DOWN && face.wear < 3 * 0.095) {
                    worn.add(face);
                    if (partIndex < 0 && face.wear < 0.137) cracks.add(new Fracture(face));
                }
            }
            int group = group(type, dx, dy, dz);
            groups.computeIfAbsent(group, k -> new Piece(k)).add(pos);
            // The graphite punch and first solenoid above it in the GTNH 2.9.3 centre column.
            if (type == Machine.HAMMER && dx == 0 && dz == 0 && (dy == 3 || dy == 4)) {
                Piece part = new Piece(seed);
                part.add(pos);
                if (dy == 3) die = part;
                else coil = part;
            }
            if (!controller && dy <= 2 && (type.weapon == Weapon.HAMMER || chips.size() < 12)) {
                Piece chip = new Piece(seed);
                chip.add(pos);
                chips.add(chip);
            }
        }
        pieces.addAll(groups.values());
        // Find exposed casing near three different roof corners. The centres of hollow
        // structures, the controller face and the middle of the laser column stay clear.
        for (int i = 0; i < vents.length; i++) {
            Vec3 corner = point(i == 1 ? halfWidth : -halfWidth, type.height, i == 2 ? halfDepth : -halfDepth);
            for (Face face : faces) {
                if (face.controller || face.side != ForgeDirection.UP) continue;
                if (vents[i] == null || face.center.squareDistanceTo(corner) < vents[i].center.squareDistanceTo(corner)) {
                    vents[i] = face;
                }
            }
        }
    }

    // Local coordinates of the actual 2.9.3 graphite punch, electrodes and compressor caps.
    private static int movingPart(Machine type, int x, int y, int z) {
        if (type == Machine.HAMMER && x == 0 && z == 0 && y == 3) return 0;
        if (type == Machine.ARC && y >= 5 && y <= 9 && x >= -3 && x <= -1 && z == (x == -2 ? 2 : 4)) {
            return x + 3;
        }
        if (type == Machine.CRYO && y == 3 && x == 0 && Math.abs(z) <= 2 && z % 2 == 0) return z / 2 + 1;
        return -1;
    }

    private static boolean window(Machine type, int x, int y, int z) {
        if (type == Machine.MIXER) return Math.abs(x) <= 1 && Math.abs(z) == 1 && y >= 1 && y <= 5;
        if (type == Machine.WIRE) return Math.abs(x) <= 1 && (y == 2 || y == 1 && Math.abs(z) == 1);
        return type == Machine.LASER && x == 0 && z == 1 && y >= 1 && y <= 3;
    }

    void running(ImmediateWorldSceneRenderer scene, Mechanism motor, double cx, double floor, double cz) {
        scene.renderBlocks(Tessellator.instance, frame, false);
        if (!glass.isEmpty()) {
            glPushMatrix();
            try {
                glTranslated(cx, floor, cz);
                motor.behindGlass();
            } finally {
                glPopMatrix();
            }
            scene.renderBlocks(Tessellator.instance, glass, false);
        }
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            glPushMatrix();
            scene.setRenderAllFaces(true);
            try {
                motor.movePart(i, floor);
                scene.renderBlocks(Tessellator.instance, parts[i], false);
            } finally {
                scene.setRenderAllFaces(false);
                glPopMatrix();
            }
        }
    }

    // Keep the crown, ram and uprights of the hammer recognisable during the initial break.
    private static int group(Machine type, int x, int y, int z) {
        if (type.weapon == Weapon.HAMMER) {
            if (y < 2) return 10 + (x + 2) / 2 + (z + 2) / 2 * 3;
            if (x == 0 && z == 0 && y <= 6) return 1;
            if (Math.abs(x) == 2) return x < 0 ? 2 : 3;
            return 0;
        }
        int span = type.bodyRadius > 10 ? 4 : 2;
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

    // Choose the highest exposed block under the strike, or the nearest rim over an opening.
    Vec3 impactSurface(double localX, double localZ) {
        double best = Double.POSITIVE_INFINITY;
        Vec3 surface = null;
        for (Face face : faces) {
            if (face.side != ForgeDirection.UP) continue;
            Vec3 block = face.center;
            double x = Math.max(block.xCoord - 0.5, Math.min(block.xCoord + 0.5, localX));
            double z = Math.max(block.zCoord - 0.5, Math.min(block.zCoord + 0.5, localZ));
            double dx = localX - x, dz = localZ - z;
            double distance = dx * dx + dz * dz;
            double top = block.yCoord + 0.57;
            if (surface == null || distance < best || distance == best && top > surface.yCoord) {
                best = distance;
                surface = point(x, top, z);
            }
        }
        return surface;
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

    void scorches(int stage, boolean enhanced, double time) {
        if (enhanced && stage < 2) return;
        for (Face face : worn) {
            if (enhanced && face.moving) continue;
            if (face.wear < stage * 0.095) face.draw(CHAR, 0.36 + 0.13 * stage);
            if (!enhanced && stage == 3 && face.wear < 0.061) face.draw(SEAM, 0.56);
        }
        if (!enhanced || stage < 3) return;
        for (Fracture crack : cracks) {
            if (stage == 4 || crack.face.wear < 0.067) crack.draw(stage == 4, time);
        }
    }

    /** Precompute the paths once. Heat pulses through existing splits, without moving
     * their endpoints whenever a different camera or the next damage stage is shown. */
    private static final class Fracture {
        final Face face;
        final Vec3 start, bend, fork, end, branch;
        final double phase;

        Fracture(Face face) {
            this.face = face;
            int seed = face.salt;
            phase = face.center.yCoord * 0.74 + random(seed + 13) * 2.15;
            boolean flipped = (seed & 1) == 1;
            Vec3 a = face.a, b = flipped ? face.d : face.b;
            Vec3 c = face.c, d = flipped ? face.b : face.d;
            start = along(a, b, 0.11 + 0.62 * random(seed + 2));
            end = along(d, c, 0.37 + 0.55 * random(seed + 3));
            bend = along(along(a, d, 0.32), along(b, c, 0.32), 0.17 + 0.22 * random(seed + 4));
            fork = along(along(a, d, 0.59), along(b, c, 0.59), 0.58 + 0.26 * random(seed + 5));
            branch = along(a, d, 0.58 + 0.32 * random(seed + 8));
        }

        void draw(boolean failing, double time) {
            double heat = 0.78 + 0.17 * Math.sin(phase + time * 0.27);
            if (failing) {
                glow(bend, 1.29, 0xFF1905, 0.73 * heat);
                glow(fork, 0.86, 0xFF4209, 0.64 * heat);
                stroke(start, end, 0.11, 0.079, 0xA9220C, 0.46 * heat);
            }
            vein(start, bend, 0.057, failing, heat);
            vein(bend, fork, 0.065, failing, heat);
            vein(fork, end, 0.043, failing, heat);
            vein(bend, branch, 0.029, failing, heat);
        }

        private static void vein(Vec3 a, Vec3 b, double width, boolean failing, double heat) {
            stroke(a, b, width * 1.56, width, 0x200D0B, 0.85);
            stroke(a, b, width, 0.6 * width, failing ? 0xFF3509 : 0xAF441F, heat);
            if (failing) stroke(a, b, width * 0.45, width * 0.16, 0xFFD96C, heat);
        }
    }

    // Attach short heat marks to the nearest real, exposed casing rather than to empty
    // space inside the footprint. Death, misses and guard sparks have their own cues.
    void contact(MachineEntity victim, MachineEntity source, double time) {
        double age = time - victim.value(MachineEntity.HIT);
        if (age < 0 || age >= 10) return;
        boolean guard = victim.guard() > 0;
        Weapon weapon = source.kind().weapon;
        boolean hot = !guard && (weapon == Weapon.BLADE || weapon == Weapon.LASER);
        if (!hot && age > 5) return;
        for (Projectile shot : source.shots()) {
            if (shot.contactTick < 0 || shot.contactTick != victim.value(MachineEntity.HIT)) continue;
            Vec3 hit = point(shot.contactX, Math.min(2.2, victim.height * 0.8), shot.contactZ);
            Face nearest = null;
            double best = Double.MAX_VALUE;
            for (Face face : faces) {
                if (face.controller || face.moving || face.side == ForgeDirection.DOWN) continue;
                double distance = face.center.squareDistanceTo(hit);
                if (distance < best) {
                    best = distance;
                    nearest = face;
                }
            }
            if (nearest == null) return;
            double intensity = 1 - smooth(age / (hot ? 10 : 5));
            int tint = guard ? 0x95ECFF : hot ? 0xFF731E : source.kind().color;
            light(nearest.center, guard ? 2.91 : 2.14, tint, intensity * (guard ? 0.48 : 0.33));
            if (hot) {
                Vec3 a = along(nearest.a, nearest.b, shot.variant < 0 ? 0.82 : 0.18);
                Vec3 b = along(nearest.d, nearest.c, shot.variant < 0 ? 0.18 : 0.82);
                if (weapon == Weapon.LASER) {
                    a = along(nearest.a, nearest.d, 0.32);
                    b = along(nearest.b, nearest.c, 0.66);
                }
                beam(a, b, 0.103 * intensity, tint, intensity);
                glow(along(a, b, 0.5), 1.27, tint, intensity * 0.72);
            }
            return;
        }
    }

    void exhaust(MachineEntity actor, int stage, double time) {
        boolean enhanced = actor.rules() == Rules.REWORK;
        for (int i = 0; i < Math.min(stage, vents.length); i++) {
            if (vents[i] == null) continue;
            Vec3 origin = local(actor, vents[i].center.addVector(0, 0.56, 0));
            double scale = actor.kind().width > 10 ? 1.66 : 1;
            int seed = vents[i].salt;
            if (enhanced) {
                double shift = (random(seed + 92) - 0.5) * 0.54;
                origin = offset(origin, local(actor, shift, 0, (i - 1) * 0.17));
            }
            int smoke = stage == 1 ? 0xACB8C0 : stage == 2 ? 0x635F62 : 0x413B3D;
            if (enhanced) {
                scale *= 0.85 + random(seed + 48) * 0.33;
                if (stage == 2) smoke = 0x8C9398;
                if (stage >= 3) smoke = 0x584F4B;
            }
            for (int j = 0; j < 5; j++) {
                double p = (time / (stage == 1 ? 36 : 28) + random(seed) + j * 0.2) % 1;
                double size = (0.61 + 1.1 * p) * scale;
                double alpha = smooth(p * 5) * (1 - smooth(p)) * (0.17 + 0.16 * stage);
                Vec3 puff = polar(origin, seed + p, p * scale, (0.15 + 2.95 * p) * scale);
                sprite(SMOKE, puff, size, size, j * 1.91 + p, smoke, alpha);
            }
            double burst = (time + random(seed + 1) * 30) % 37;
            if (stage < 2) {
                if (enhanced && burst < 6) sparks(origin, 0xF9C178, 4, 0.89 * scale, burst / 6);
                continue;
            }
            if (enhanced && burst < 11) {
                Vec3 edge = local(actor, along(vents[i].b, vents[i].c, 0.59));
                Vec3 arc = polar(edge, seed + 0.33, 1.05 * scale, 0.42 * scale);
                double pulse = Math.sin(Math.PI * burst / 11);
                ArcEffects.bolt(origin, arc, time, seed, 0.052 * scale, 0.52 * scale, pulse, null);
                ArcEffects.bolt(arc, edge, time, 3 * seed, 0.027 * scale, 0.34 * scale, pulse, null);
            }
            if (burst < 9) sparks(origin, actor.kind().color, 7, 1.4 * scale, burst / 9);
            if (enhanced && stage >= 3) {
                burn(origin, seed, time, scale * (i == 0 ? 1 : i == 1 ? 0.72 : 0.53), stage == 4);
            } else if (stage == 3) {
                double flicker = 0.77 + 0.17 * Math.sin(seed + time * 0.72);
                glow(origin, 1.67 * scale, 0xFF6721, flicker * 0.61);
                sprite(FLAME, origin.addVector(0, 0.33, 0), 0.98 * scale, 1.39 * scale * flicker,
                    0.18 * Math.sin(time * 0.42 + seed), WHITE, 0.89);
            }
        }
    }

    private static void burn(Vec3 at, int seed, double time, double scale, boolean failing) {
        double slow = Math.sin(seed + time * 0.27);
        double power = 0.69 + slow * 0.21 + Math.cos(time * 0.81 + seed) * 0.09;
        double size = scale * (failing ? 1.17 : 0.93);
        glow(at, 1.62 * size, failing ? 0xFF2609 : 0xFF7024, power * 0.83);
        for (int i = 0; i < 3; i++) {
            double p = (time / (9 + i) + random(seed + 17) + i / 3.0) % 1;
            double rise = p * size;
            double span = size * (0.75 - 0.33 * p) * power;
            double alpha = smooth(p * 9) * (1 - smooth((p - 0.56) / 0.44));
            double lean = 0.23 * Math.sin(time * 0.28 + seed + i * 3.11);
            Vec3 tip = at.addVector(lean * (0.52 + rise), (0.16 + 1.27 * rise) * power, rise * 0.21);
            sprite(FLAME, tip, span, span * (1.37 + 0.74 * p), -lean, i == 1 ? 0xFFA167 : WHITE, 0.93 * alpha);
            if (failing) {
                Vec3 cinder = tip.addVector(0.23 * i, 1.53 * rise, -0.45 * rise);
                stroke(cinder, cinder.addVector(0, 0.27, -0.16), 0.035, 0.012, 0xFFAC4B, alpha);
            }
        }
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
        final boolean controller, moving;
        final int seed, salt;
        final double wear;

        Face(Vec3 p, ForgeDirection normal, int seed, boolean controller, boolean moving) {
            this.moving = moving;
            this.center = p;
            this.side = normal;
            this.seed = seed;
            this.salt = seed * 13 + normal.ordinal();
            this.wear = random(seed + 407);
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

    void ram(ImmediateWorldSceneRenderer scene) {
        if (die == null || coil == null) return;
        scene.setRenderAllFaces(true);
        try {
            die.drawAt(scene, 0, 0.84, 0, 2.64, 1.68, 0, 0);
            coil.drawAt(scene, 0, 2.49, 0, 1.63, 1.62, 0, 0);
        } finally {
            scene.setRenderAllFaces(false);
        }
    }

    // Reuse tiny samples of the real casing material. These are draw calls, never falling-block entities.
    void debris(ImmediateWorldSceneRenderer scene, double age, boolean explosion, boolean heavy,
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
                // The larger slabs finish a short second arc before the dust clears.
                if (heavy && i % 3 == 0) {
                    double first = clamp(p / 0.67);
                    double bounce = clamp((p - 0.67) / 0.33);
                    double lift = (2.31 + random(i + 11) * 3.91) * 4 * first * (1 - first);
                    scale = (0.46 + 0.36 * random(i + 26)) * (1 - smooth((p - 0.82) / 0.18));
                    height = scale * 0.57 + lift + 3.41 * bounce * (1 - bounce);
                }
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
            drawAt(scene, x + dx, y + dy, z + dz, scale, scale, turn, tilt);
        }

        void drawAt(ImmediateWorldSceneRenderer scene, double cx, double cy, double cz,
                    double width, double height, double turn, double tilt) {
            glPushMatrix();
            try {
                glTranslated(cx, cy, cz);
                glRotated(turn, tilt, 0.43 * tilt, 1);
                glScaled(width, height, width);
                glTranslated(-x, -y, -z);
                scene.renderBlocks(Tessellator.instance, blocks, false);
            } finally {
                glPopMatrix();
            }
        }
    }
}
