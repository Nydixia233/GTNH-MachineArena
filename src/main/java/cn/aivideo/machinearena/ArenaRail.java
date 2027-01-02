package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** First time a rotating casing reaches the circular arena rail during a straight step. */
final class ArenaRail {
    private static final double EPS = 1e-8;

    private ArenaRail() {}

    static double excess(MotionState body) {
        return body.kind.hull.outerSquared(body.x, body.z, body.faceX, body.faceZ)
            - body.arenaRadius * body.arenaRadius;
    }

    // The opponent's lateral motion rotates the casing even when its centre stands still.
    // The derivative of a corner radius contains both centre velocities. Project the
    // outward component off this joint normal, including ties on a flat side.
    static void constrain(MotionState body, MotionState other) {
        double dx = other.x - body.x, dz = other.z - body.z;
        double distance = Math.sqrt(square(dx, dz));
        double fx = dx / distance, fz = dz / distance;
        MachineHull hull = body.kind.hull;
        for (int i = 0; i < hull.side.length; i++) {
            double ox = hull.forward[i] * fx - hull.side[i] * fz;
            double oz = hull.forward[i] * fz + hull.side[i] * fx;
            double x = body.x + ox, z = body.z + oz;
            if (square(x, z) < body.arenaRadius * body.arenaRadius - 1e-6) continue;
            double nx = x / body.arenaRadius, nz = z / body.arenaRadius;
            double lever = (ox * nz - oz * nx) / distance;
            double bx = -lever * fz, bz = lever * fx;
            double ax = nx - bx, az = nz - bz;
            // A tensioned net leaves only the free machine able to turn away from the rail.
            if (body.anchored) ax = az = 0;
            if (other.anchored) bx = bz = 0;
            double norm = square(ax, az) + square(bx, bz);
            if (norm < 1e-10) continue;
            double outward = body.vx * ax + body.vz * az + other.vx * bx + other.vz * bz;
            if (outward < -0.02) continue;
            double correction = (outward + 0.02 * (body.anchored ? Math.sqrt(norm) : 1)) / norm;
            body.vx -= correction * ax;
            body.vz -= correction * az;
            other.vx -= correction * bx;
            other.vz -= correction * bz;
            body.path.deflected = true;
        }
    }

    static double hit(MotionState body, MotionState other, double duration) {
        if (duration <= 0) return Double.POSITIVE_INFINITY;
        double endX = body.x + body.vx * duration, endZ = body.z + body.vz * duration;
        double safe = body.arenaRadius - body.kind.hull.radius;
        double far = Math.max(square(body.x, body.z), square(endX, endZ));
        if (far < safe * safe) return Double.POSITIVE_INFINITY;

        // A rotating corner can cross and return before the end of a single step.
        // Bound its departure from the chord using |n''| <= 3 |relative speed|^2 / distance^2,
        // n being the unit line of centres. Translation alone has convex squared radius.
        double x = other.x - body.x, z = other.z - body.z;
        double vx = other.vx - body.vx, vz = other.vz - body.vz;
        double speed2 = square(vx, vz);
        double t = speed2 == 0 ? 0 : Math.max(0, Math.min(duration, -(x * vx + z * vz) / speed2));
        double near = Math.max(1e-12, square(x + vx * t, z + vz * t));
        double bend = 0.75 * (Math.sqrt(far) + body.kind.hull.radius) * body.kind.hull.radius * speed2 / near;
        return crossing(body, other, 0, duration, excessAt(body, other, 0),
            excessAt(body, other, duration), bend * duration * duration);
    }

    private static double excessAt(MotionState body, MotionState other, double t) {
        double x = body.x + t * body.vx, z = body.z + t * body.vz;
        double dx = other.x + t * other.vx - x, dz = other.z + t * other.vz - z;
        double length = Math.sqrt(square(dx, dz));
        return body.kind.hull.outerSquared(x, z, dx / length, dz / length)
            - body.arenaRadius * body.arenaRadius;
    }

    private static double crossing(MotionState body, MotionState other, double from, double to,
                                   double start, double end, double bend) {
        if (Math.max(start, end) + bend < EPS) return Double.POSITIVE_INFINITY;
        if (to - from < 1e-10) return end >= EPS ? from : Double.POSITIVE_INFINITY;
        double mid = (from + to) * 0.5;
        double value = excessAt(body, other, mid);
        double first = crossing(body, other, from, mid, start, value, bend * 0.25);
        if (Double.isFinite(first)) return first;
        return crossing(body, other, mid, to, value, end, bend * 0.25);
    }
}
