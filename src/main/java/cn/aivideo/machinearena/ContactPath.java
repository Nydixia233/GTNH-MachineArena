package cn.aivideo.machinearena;

import java.util.Arrays;

/** The turns within one 20 Hz step. Both bodies record the same instants. */
final class ContactPath {
    static final int X = 1, Z = 2, HEIGHT = 3;
    private static final int STRIDE = 4;
    private double[] points = new double[4 * STRIDE];
    int count;
    int touch = -1;
    ContactPath rival;
    boolean deflected;
    boolean rail;
    boolean supported;

    void begin(MotionState m) {
        count = 0;
        touch = -1;
        deflected = false;
        rail = false;
        supported = false;
        add(0, m.x, m.z, m.height, false);
    }

    void add(double time, double x, double z, double height, boolean contact) {
        if (count > 0 && time == time(count - 1)) count--;
        int at = count * STRIDE;
        if (at == points.length) points = Arrays.copyOf(points, at * 2);
        points[at] = time;
        points[at + 1] = x;
        points[at + 2] = z;
        points[at + 3] = height;
        if (contact && touch < 0) touch = count;
        count++;
    }

    double time(int i) { return points[i * STRIDE]; }
    double x(int i) { return points[i * STRIDE + 1]; }
    double z(int i) { return points[i * STRIDE + 2]; }
    double height(int i) { return points[i * STRIDE + 3]; }

    boolean needsDetail() {
        return count > 2 || touch >= 0 || height(0) > 0 || height(count - 1) > 0;
    }

    // Cover one 60 Hz frame plus scheduling jitter at the contact pose. Keep both tick endpoints exact.
    double displayTime(double partial, int slowRate) {
        if (touch <= 0) return partial;
        double hold = 0.45 / slowRate;
        double at = time(touch);
        double before = partial / (1 - hold);
        double after = (partial - hold) / (1 - hold);
        return Math.max(after, Math.min(at, before));
    }

    double sample(double t, int component) {
        int i = 1;
        while (i < count - 1 && time(i) < t) i++;
        if (t == time(i)) return points[i * STRIDE + component];
        double f = (t - time(i - 1)) / (time(i) - time(i - 1));
        int end = i * STRIDE + component;
        return points[end - STRIDE] + (points[end] - points[end - STRIDE]) * f;
    }

    void append(StringBuilder out) {
        out.append(touch).append(',');
        for (int i = 0; i < count * STRIDE; i++) out.append(points[i]).append(',');
    }

    static ContactPath read(String[] fields, int start) {
        int size = fields.length - start - 1;
        if (size < 2 * STRIDE || size % STRIDE != 0) throw new IllegalArgumentException("Invalid path length");
        ContactPath result = new ContactPath();
        result.count = size / STRIDE;
        result.touch = Integer.parseInt(fields[start]);
        result.points = new double[size];
        for (int i = 0; i < size; i++) {
            double value = Double.parseDouble(fields[start + 1 + i]);
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Invalid path coordinate");
            if (i >= STRIDE && i % STRIDE == 0 && value <= result.points[i - STRIDE]) {
                throw new IllegalArgumentException("Unordered path");
            }
            result.points[i] = value;
        }
        if (result.touch < -1 || result.touch >= result.count || result.time(0) != 0
                || result.time(result.count - 1) != 1) throw new IllegalArgumentException("Invalid contact path");
        return result;
    }
}
