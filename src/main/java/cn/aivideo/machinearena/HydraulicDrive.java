package cn.aivideo.machinearena;

/** A single visible lock, followed by at most ten ticks of powered travel. */
final class HydraulicDrive {
    private static final int COOLDOWN = 100;
    private static final int FORECAST = 12;
    private static final int WARNING = 6;
    private static final int DURATION = 10;
    private static final double SPEED = 1.2;

    private final Duel.Fighter hammer;
    private final Duel.Fighter rival;
    private int readyAt = COOLDOWN;
    private int launchAt = -1;
    private int remaining;
    private double targetX, targetZ;

    HydraulicDrive(Duel.Fighter first, Duel.Fighter second) {
        hammer = first.kind == Machine.HAMMER ? first : second;
        rival = first == hammer ? second : first;
    }

    // Called after the combat clock advances, before either fighter prepares an attack.
    void prepare(int tick, double clearance) {
        Movement body = hammer.motion;
        Movement other = rival.motion;
        if (body.cruise != null && (hammer.stun > 0 || hammer.bound > 0 || body.dodge > 0
                || body.guard > 0 || hammer.casting == Duel.SPECIAL)) {
            launchAt = -1;
            remaining = 0;
            body.hydraulicPhase = 0;
            return;
        }
        double gap = Math.hypot(body.x - other.x, body.z - other.z) - clearance;
        if (tick >= readyAt && launchAt < 0 && hammer.casting == Duel.NONE
                && hammer.stun == 0 && hammer.recoveryLeft() <= FORECAST && gap > hammer.kit.reach()
                && (body.cruise == null || body.cruise.canIntercept(tick, gap))) {
            Observation seen = body.pilot.rival;
            double vx = body.cruise == null ? other.x - other.prevX : seen.vx;
            double vz = body.cruise == null ? other.z - other.prevZ : seen.vz;
            targetX = other.x + vx * FORECAST;
            targetZ = other.z + vz * FORECAST;
            launchAt = tick + WARNING;
            readyAt = tick + COOLDOWN;
        }

        if (launchAt == tick) {
            launchAt = -1;
            if (hammer.stun == 0 && hammer.casting != Duel.SPECIAL && gap > hammer.kit.basicReach()) {
                launch(body, tick);
            }
        }
        body.hydraulicPhase = launchAt > tick ? WARNING + 1 - (launchAt - tick) : 0;
        if (remaining > 0) body.hydraulicPhase = 7;
    }

    void advance() {
        hammer.motion.kickX = hammer.motion.kickZ = rival.motion.kickX = rival.motion.kickZ = 0;
        BodyContact.advance(hammer.motion, rival.motion, hammer.kind.lift(hammer.casting, hammer.windup), 0, true);
    }

    private void launch(Movement body, int tick) {
        double dx = targetX - body.x;
        double dz = targetZ - body.z;
        double distance = Math.hypot(dx, dz);
        if (distance < 1e-9) return;
        double factor = SPEED / distance;
        body.vx = dx * factor;
        body.vz = dz * factor;
        remaining = DURATION;
        if (body.cruise != null) hammer.signal(CombatEvent.Type.RUSH, tick, 0);
    }

    int cooldown(int tick) {
        return Math.max(0, readyAt - tick);
    }

    void finishTick() {
        if (remaining == 0) return;
        Movement body = hammer.motion;
        remaining--;
        if (remaining == 0 || body.path.deflected || hammer.casting == Duel.SPECIAL) {
            double scale = Ricochet.speed(Machine.HAMMER) / Math.max(1e-9, Math.hypot(body.vx, body.vz));
            body.vx *= scale;
            body.vz *= scale;
            remaining = 0;
        }
    }
}
