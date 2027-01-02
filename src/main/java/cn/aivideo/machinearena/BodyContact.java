package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** Swept contacts in the plane of the arena, including changes in overlapping height layers. */
final class BodyContact {
    private static final double EPS = 1e-10;
    private static final double FALL = Machine.HAMMER.lift(Duel.SPECIAL, 1);

    private BodyContact() {}

    static void advance(MotionState a, MotionState b, double liftA, double liftB, boolean bounce) {
        double endA = Math.max(liftA, a.height - FALL);
        double endB = Math.max(liftB, b.height - FALL);
        // Keep the higher hammer first so the same support logic works in either slot.
        if (MachineHull.raised(b.height - a.height) || MachineHull.raised(endB - endA)) {
            move(b, a, endB, endA, bounce);
        } else {
            move(a, b, endA, endB, bounce);
        }
    }

    private static void move(MotionState a, MotionState b, double endA, double endB, boolean bounce) {
        double ax = a.vx, az = a.vz, bx = b.vx, bz = b.vz;
        boolean supported = a.path.supported;
        begin(a, b);
        begin(b, a);
        double base = MachineHull.contact(a.kind, b.kind, 0);
        double upper = MachineHull.contact(a.kind, b.kind, 1);
        double start = a.height - b.height, end = endA - endB;
        double from = 0;
        boolean raised = MachineHull.raised(start);
        boolean finishingHigh = MachineHull.raised(end);
        if (base != upper && raised != finishingHigh) {
            from = Math.max(0, Math.min(1, (1 - start) / (end - start)));
            double split = b.height + (endB - b.height) * from;
            travel(a, b, 0, from, split + 1, split, raised ? upper : base, bounce, !raised);
            if (raised && square(a.x - b.x, a.z - b.z) < base * base - EPS) {
                // A descending foot can land on the other casing before the upper faces meet.
                a.path.supported = true;
                if (!supported) {
                    point(a, b, from, true);
                    separate(a, b, bounce, true);
                }
            }
        }
        double clearance = finishingHigh || a.path.supported ? upper : base;
        travel(a, b, from, 1, endA, endB, clearance, bounce, false);
        finish(a, ax, az, bounce);
        finish(b, bx, bz, bounce);
        double dx = b.x - a.x, dz = b.z - a.z;
        double length = Math.sqrt(square(dx, dz));
        a.faceX = dx / length;
        a.faceZ = dz / length;
        b.faceX = -a.faceX;
        b.faceZ = -a.faceZ;
    }

    private static void begin(MotionState body, MotionState other) {
        body.rememberPose();
        body.path.begin(body);
        body.path.rival = other.path;
        body.vx += body.kickX;
        body.vz += body.kickZ;
    }

    private static void finish(MotionState body, double vx, double vz, boolean bounce) {
        if (bounce && body.path.deflected) {
            body.kickX = body.kickZ = 0;
        } else {
            body.vx = vx;
            body.vz = vz;
            body.kickX *= MotionState.DRAG;
            body.kickZ *= MotionState.DRAG;
        }
    }

    static void settle(MotionState a, MotionState b) {
        a.path.begin(a);
        b.path.begin(b);
        a.height = Math.max(0, a.height - FALL);
        b.height = Math.max(0, b.height - FALL);
        double base = MachineHull.contact(a.kind, b.kind, 0);
        if (square(a.x - b.x, a.z - b.z) < base * base - EPS) {
            if (a.path.height(0) > b.path.height(0)) a.height = b.height + 1;
            else b.height = a.height + 1;
        }
        point(a, b, 1, false);
    }

    private static void point(MotionState a, MotionState b, double time, boolean touch) {
        a.path.add(time, a.x, a.z, a.height, touch);
        b.path.add(time, b.x, b.z, b.height, touch);
    }

    private static void travel(MotionState a, MotionState b, double from, double to,
                               double endA, double endB, double clearance, boolean bounce, boolean rising) {
        if (from >= to) return;
        double slopeA = (endA - a.height) / (to - from);
        double slopeB = (endB - b.height) / (to - from);
        double base = MachineHull.contact(a.kind, b.kind, 0);
        double clock = from;
        for (int count = 0; count < 16 && clock < to; count++) {
            double remaining = to - clock;
            double hit = meeting(a, b, clearance);
            if (rising && hit >= remaining - EPS) hit = Double.POSITIVE_INFINITY;
            double exit = a.path.supported ? leaveSupport(a, b, base) : Double.POSITIVE_INFINITY;
            double duration = Math.min(remaining, Math.min(exit, hit));
            double wallA = ArenaRail.hit(a, b, duration);
            double wallB = ArenaRail.hit(b, a, duration);
            double step = Math.min(duration, Math.min(wallA, wallB));
            a.x += step * a.vx;
            a.z += step * a.vz;
            b.x += step * b.vx;
            b.z += step * b.vz;
            clock = step == remaining ? to : Math.min(to, clock + step);
            b.height = clock == to ? endB : b.height + step * slopeB;
            a.height = a.path.supported ? b.height + 1 : a.height + step * slopeA;
            if (exit <= step) {
                a.path.supported = false;
                clearance = base;
                endA = a.height + (to - clock) * slopeA;
            }
            boolean body = hit <= step + EPS;
            boolean edgeA = wallA <= step + EPS, edgeB = wallB <= step + EPS;
            if (!body && !edgeA && !edgeB && exit > step) break;
            a.path.rail |= edgeA;
            b.path.rail |= edgeB;
            boolean pin = body && bounce && a.path.touch >= 0 && (a.path.rail || b.path.rail);
            point(a, b, clock, body);
            if (edgeA && bounce) rail(a);
            if (edgeB && bounce) rail(b);
            if (pin) {
                leavePin(a, b, to - clock);
                leavePin(b, a, to - clock);
            } else if (body) {
                separate(a, b, bounce, false);
            }
            if (edgeA) ArenaRail.constrain(a, b);
            if (edgeB) ArenaRail.constrain(b, a);
        }
        // In a pin, consume any remaining fraction at the last admissible pose.
        a.height = a.path.supported ? endB + 1 : endA;
        b.height = endB;
        point(a, b, to, false);
    }

    // While supported, use the outgoing (second) root of the ground-contact circle.
    private static double leaveSupport(MotionState a, MotionState b, double base) {
        double x = b.x - a.x, z = b.z - a.z;
        double vx = b.vx - a.vx, vz = b.vz - a.vz;
        double speed2 = square(vx, vz);
        if (speed2 <= EPS) return Double.POSITIVE_INFINITY;
        double along = x * vx + z * vz;
        double inside = Math.max(0, base * base - square(x, z));
        return (Math.sqrt(along * along + speed2 * inside) - along) / speed2;
    }

    private static double meeting(MotionState a, MotionState b, double distance) {
        double x = b.x - a.x, z = b.z - a.z;
        double vx = b.vx - a.vx, vz = b.vz - a.vz;
        double along = x * vx + z * vz;
        if (along >= -EPS) return Double.POSITIVE_INFINITY;
        double outside = Math.max(0, square(x, z) - distance * distance);
        double disc = along * along - square(vx, vz) * outside;
        if (disc <= 0) return Double.POSITIVE_INFINITY;
        return outside / (Math.sqrt(disc) - along);
    }

    private static void separate(MotionState a, MotionState b, boolean bounce, boolean landing) {
        double dx = b.x - a.x, dz = b.z - a.z;
        double distance = Math.sqrt(square(dx, dz));
        double nx = dx / distance, nz = dz / distance;
        if (a.anchored || b.anchored) {
            if (!a.anchored) reflect(a, -nx, -nz, landing ? 0.2 : 0);
            if (!b.anchored) reflect(b, nx, nz, landing ? 0.2 : 0);
        } else if (bounce) {
            reflect(a, -nx, -nz, landing ? 0.2 : 0);
            reflect(b, nx, nz, landing ? 0.2 : 0);
        } else {
            // Piloted machines share only the closing displacement, retaining lateral motion.
            double closing = (a.vx - b.vx) * nx + (a.vz - b.vz) * nz;
            double shift = Math.max(0, closing + (landing ? 0.2 : 0)) * 0.5;
            a.vx -= shift * nx;
            a.vz -= shift * nz;
            b.vx += shift * nx;
            b.vz += shift * nz;
        }
    }

    // A faster casing caught between its rival and the rail can reach the same
    // contact repeatedly at nearly zero time. Spend the remaining speed along
    // the free tangent, without overtaking the receding face or pulling it back.
    private static void leavePin(MotionState body, MotionState other, double remaining) {
        double x = other.x - body.x, z = other.z - body.z;
        double distance = Math.sqrt(square(x, z));
        double nx = x / distance, nz = z / distance;
        double speed = Math.hypot(body.vx, body.vz);
        double receding = other.vx * nx + other.vz * nz;
        double forward = Math.max(0, Math.min(0.2 * speed, receding));
        if (body.vx * nx + body.vz * nz <= forward) return;
        double side = body.x * nz - body.z * nx;
        if (Math.abs(side) < EPS) side = body.vz * nx - body.vx * nz;
        double lateral = Math.copySign(Math.sqrt(speed * speed - forward * forward), side);
        body.vx = forward * nx - lateral * nz;
        body.vz = forward * nz + lateral * nx;
        // The cutter has an asymmetric frame. A mirrored approach can free the opposite corner.
        double blocked = ArenaRail.hit(body, other, remaining);
        if (Double.isFinite(blocked)) {
            body.vx = forward * nx + lateral * nz;
            body.vz = forward * nz - lateral * nx;
            if (ArenaRail.hit(body, other, remaining) <= blocked) {
                body.vx = forward * nx - lateral * nz;
                body.vz = forward * nz + lateral * nx;
            }
        }
        body.path.deflected = true;
    }

    private static void rail(MotionState body) {
        double radius = Math.hypot(body.x, body.z);
        reflect(body, -body.x / radius, -body.z / radius, Math.sin(Math.toRadians(55)));
    }

    // The normals point into free space. Preserve speed when reflecting or leaving a step.
    private static void reflect(MotionState body, double nx, double nz, double minimum) {
        double along = body.vx * nx + body.vz * nz;
        double speed = Math.hypot(body.vx, body.vz);
        if (along >= minimum * speed) return;
        body.path.deflected = true;
        if (-along >= minimum * speed) {
            body.vx -= 2 * along * nx;
            body.vz -= 2 * along * nz;
            return;
        }
        double tangent = Math.copySign(Math.sqrt(1 - minimum * minimum), nx * body.vz - nz * body.vx);
        body.vx = speed * (minimum * nx - tangent * nz);
        body.vz = speed * (minimum * nz + tangent * nx);
    }
}
