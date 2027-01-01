package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** The same integrator moves the actual pair and the pilot's local prediction.
 * Predicted poses carry no pilot, random stream or live projectiles. */
class MotionState extends Footprint {
    static final double DRAG = 0.72;
    final double limit, arenaRadius;
    LabTuning tuning = LabTuning.normal();
    double height;
    ContactPath path;
    double prevX, prevZ, prevFaceX, prevFaceZ;
    double vx, vz, kickX, kickZ;

    MotionState(Machine kind, double limit) {
        super(kind);
        this.limit = limit;
        arenaRadius = limit + kind.bodyRadius + 0.45;
    }

    void reset(Movement body, double velocityX, double velocityZ) {
        tuning = body.tuning;
        height = body.height;
        strips = body.strips;
        if (body.path != null) {
            if (path == null) path = new ContactPath();
            path.begin(body);
            path.supported = body.path.supported;
        }
        x = body.x;
        z = body.z;
        faceX = body.faceX;
        faceZ = body.faceZ;
        vx = velocityX;
        vz = velocityZ;
        kickX = body.kickX;
        kickZ = body.kickZ;
    }

    void accelerate(double dx, double dz, double steering) {
        steering = Math.min(1, steering * tuning.turn);
        vx += (dx - vx) * steering;
        vz += (dz - vz) * steering;
    }

    void recoil(double force) {
        kickX = -faceX * force;
        kickZ = -faceZ * force;
    }

    void pull(double targetX, double targetZ, double force) {
        double dx = targetX - x, dz = targetZ - z;
        double factor = Math.min(0.33, force / Math.max(0.01, Math.sqrt(square(dx, dz))));
        kickX = dx * factor;
        kickZ = dz * factor;
    }

    void rememberPose() {
        prevX = x;
        prevZ = z;
        prevFaceX = faceX;
        prevFaceZ = faceZ;
    }

    private void move() {
        rememberPose();
        x += vx + kickX;
        z += vz + kickZ;
        kickX *= DRAG;
        kickZ *= DRAG;
        double lengthSq = square(x, z);
        if (lengthSq > limit * limit) {
            double scale = limit / Math.sqrt(lengthSq);
            x *= scale;
            z *= scale;
        }
    }

    static void advance(MotionState a, MotionState b) {
        if (a.path != null && b.path != null) {
            BodyContact.advance(a, b, a.height, b.height, false);
            return;
        }
        // Classic and tactical recordings use the original centre-disc rule.
        a.move();
        b.move();
        faceAndSeparate(a, b);
    }

    static void faceAndSeparate(MotionState a, MotionState b) {
        faceAndSeparate(a, b, a.kind.bodyRadius + b.kind.bodyRadius + 0.55);
    }

    static void faceAndSeparate(MotionState a, MotionState b, double minimum) {
        double dx = b.x - a.x, dz = b.z - a.z;
        double distance = Math.sqrt(square(dx, dz));
        a.faceX = distance > 0 ? dx / distance : a.prevFaceX;
        a.faceZ = distance > 0 ? dz / distance : a.prevFaceZ;
        b.faceX = -a.faceX;
        b.faceZ = -a.faceZ;
        if (distance >= minimum) return;

        // Separate along the line of centres. If a body is against the rail, translate
        // the pair together, keeping the separation exact even for differently sized bodies.
        double push = (minimum - distance) * 0.5;
        a.x -= push * a.faceX;
        a.z -= push * a.faceZ;
        b.x -= push * b.faceX;
        b.z -= push * b.faceZ;
        double midX = (a.x + b.x) * 0.5;
        double midZ = (a.z + b.z) * 0.5;
        double shrink = Math.max(a.inset(minimum * 0.5), b.inset(minimum * 0.5));
        a.x -= midX * shrink;
        a.z -= midZ * shrink;
        b.x -= midX * shrink;
        b.z -= midZ * shrink;
    }

    // Moving the midpoint to the origin leaves each body half a separation from the origin.
    private double inset(double half) {
        double length = Math.sqrt(square(x, z));
        return length <= limit ? 0 : (length - limit) / (length - half);
    }
}
