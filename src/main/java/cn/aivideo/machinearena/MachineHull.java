package cn.aivideo.machinearena;

import java.util.ArrayList;
import java.util.List;

/** Physical casing in local coordinates. The two combatants always face one another. */
final class MachineHull {
    final int width, depth;
    private final String[][] layers;
    private final double[][] front;
    private double[] level, raised;
    final Strip[] strips;
    final double[] side, forward;
    final double radius;

    MachineHull(Machine machine) {
        width = machine.width;
        depth = machine.depth;
        String[] data = CasingBlocks.layers(machine.key);
        if (data.length != machine.height) throw new IllegalStateException(machine.key);
        layers = new String[data.length][];
        front = new double[data.length][width];
        boolean[][] footprint = new boolean[depth][width];
        int blocks = 0;
        for (int y = 0; y < data.length; y++) {
            layers[y] = data[y].split(" ");
            if (layers[y].length != depth) throw new IllegalStateException(machine.key);
            java.util.Arrays.fill(front[y], Double.NEGATIVE_INFINITY);
            for (int z = 0; z < depth; z++) {
                String row = layers[y][z];
                if (row.length() != width) throw new IllegalStateException(machine.key);
                for (int x = 0; x < width; x++) {
                    if (!occupied(x, y, z)) continue;
                    blocks++;
                    footprint[z][x] = true;
                    front[y][x] = z + 1 - depth * 0.5;
                }
            }
        }
        if (blocks != machine.blocks) throw new IllegalStateException(machine.key + " casing count");
        strips = project(footprint);
        List<Corner> corners = outline(footprint);
        side = new double[corners.size()];
        forward = new double[corners.size()];
        double farthest = 0;
        for (int i = 0; i < side.length; i++) {
            side[i] = corners.get(i).x - width * 0.5;
            forward[i] = corners.get(i).z - depth * 0.5;
            farthest = Math.max(farthest, Movement.square(side[i], forward[i]));
        }
        radius = Math.sqrt(farthest);
    }

    boolean occupied(int x, int y, int z) {
        return layers[y][z].charAt(x) == '#';
    }

    void pairWith(Machine[] roster) {
        level = new double[roster.length];
        raised = new double[roster.length];
        for (Machine other : roster) {
            level[other.ordinal()] = firstFace(other.hull, 0);
            raised[other.ordinal()] = firstFace(other.hull, 1);
        }
    }

    // Only the hammer can rise (at most 1.65 blocks). Its leading face at layer
    // offset 2 never exceeds that at offset 1. The floor rows lead below one block.
    private double firstFace(MachineHull other, int offset) {
        double distance = 0;
        for (int y = 0; y < front.length && y + offset < other.front.length; y++) {
            for (int x = 0; x < width; x++) {
                int opposite = (width + other.width) / 2 - 1 - x;
                if (opposite < 0 || opposite >= other.width) continue;
                distance = Math.max(distance, front[y][x] + other.front[y + offset][opposite]);
            }
        }
        return distance;
    }

    // A height reconstructed as (other + 1) - other can be a fraction of an ulp below one.
    static boolean raised(double difference) { return difference >= 1 - 1e-10; }

    static double contact(Machine a, Machine b, double lift) {
        if (raised(lift)) return a.hull.raised[b.ordinal()];
        if (raised(-lift)) return b.hull.raised[a.ordinal()];
        return a.hull.level[b.ordinal()];
    }

    static double contact(MotionState a, MotionState b) {
        if (a.path == null) return a.kind.bodyRadius + b.kind.bodyRadius + 0.55;
        return contact(a.kind, b.kind, a.height - b.height);
    }

    // Distance from the arena centre to the outermost occupied vertex at this facing.
    double outerSquared(double x, double z, double fx, double fz) {
        double u = z * fx - x * fz;
        double v = x * fx + z * fz;
        double farthest = 0;
        for (int i = 0; i < side.length; i++) {
            farthest = Math.max(farthest, Movement.square(u + side[i], v + forward[i]));
        }
        return farthest;
    }

    // A circular rail only needs extreme vertices. Concave weapon contacts use the strips below.
    private List<Corner> outline(boolean[][] cells) {
        List<Corner> vertices = new ArrayList<>();
        for (int x = 0; x <= width; x++) {
            for (int z = 0; z <= depth; z++) {
                if (solid(cells, x, z) || solid(cells, x - 1, z)
                        || solid(cells, x, z - 1) || solid(cells, x - 1, z - 1)) {
                    vertices.add(new Corner(x, z));
                }
            }
        }
        List<Corner> hull = new ArrayList<>();
        for (Corner point : vertices) extend(hull, 0, point);
        int start = hull.size() - 1;
        for (int i = vertices.size() - 2; i >= 0; i--) extend(hull, start, vertices.get(i));
        hull.remove(hull.size() - 1);
        return hull;
    }

    private boolean solid(boolean[][] cells, int x, int z) {
        return x >= 0 && z >= 0 && x < width && z < depth && cells[z][x];
    }

    private static void extend(List<Corner> hull, int start, Corner c) {
        while (hull.size() >= start + 2) {
            Corner a = hull.get(hull.size() - 2), b = hull.get(hull.size() - 1);
            if ((b.x - a.x) * (c.z - a.z) > (b.z - a.z) * (c.x - a.x)) break;
            hull.remove(hull.size() - 1);
        }
        hull.add(c);
    }

    private static final class Corner {
        final int x, z;

        Corner(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private Strip[] project(boolean[][] cells) {
        List<Strip> result = new ArrayList<>();
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                if (!cells[z][x]) continue;
                int end = x + 1;
                while (end < width && cells[z][end]) end++;
                double left = x - width * 0.5, right = end - width * 0.5;
                double back = z - depth * 0.5;
                Strip row = null;
                for (Strip strip : result) {
                    if (strip.left == left && strip.right == right && strip.front == back) row = strip;
                }
                if (row == null) result.add(new Strip(left, right, back));
                else row.front++;
                x = end - 1;
            }
        }
        return result.toArray(new Strip[0]);
    }

    static class Strip {
        final double left, right, back;
        double front;

        Strip(double left, double right, double back) {
            this.left = left;
            this.right = right;
            this.back = back;
            front = back + 1;
        }

        double entry(double x, double z, double u, double v, double pad) {
            double cx = (left + right) * 0.5;
            double cz = (back + front) * 0.5;
            double hit = Projectile.enter(x - cx, z - cz, u - cx, v - cz, right - cx + pad, front - cz + pad);
            if (hit < 0 || pad <= 0) return hit;
            double px = x + (u - x) * hit, pz = z + (v - z) * hit;
            double sx = closestX(px), sz = closestZ(pz);
            if (Movement.square(px - sx, pz - sz) <= pad * pad + 1e-10) return hit;
            return Projectile.meet(x - sx, z - sz, u - sx, v - sz, pad);
        }

        double closestX(double x) { return Math.max(left, Math.min(right, x)); }
        double closestZ(double z) { return Math.max(back, Math.min(front, z)); }
    }
}
