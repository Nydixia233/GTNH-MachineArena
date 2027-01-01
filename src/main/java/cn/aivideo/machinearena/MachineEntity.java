package cn.aivideo.machinearena;

import java.util.Collections;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** One transient entity per machine. The server owns combat, the client only interpolates poses. */
public final class MachineEntity extends Entity {
    public static final int TYPE = 2, SIDE = 3, RIVAL = 4, HP = 5, TIME = 6, ENERGY = 7,
        CAST = 8, WINDUP = 9, STUN = 10, CHILL = 11, BREACH = 12, STRIKE = 13, SPECIAL = 14,
        HIT = 15, DAMAGE = 16, RESULT = 17, FINISH = 18, OWNER = 19, GROUND = 20, POSE = 21,
        ARENA_X = 22, ARENA_Z = 23, SEED = 24, CAST_START = 25, VIEW = 26, MATCH_FRAME = 27,
        PASSIVE = 28, INTERRUPT = 29, SLOW_FRAME = 30, PROGRESS = 31;

    // Only the static configuration and wire entries use watcher IDs. PASSIVE is a decoded field.
    private static final int ODD_FRAME = 28;
    private final FrameWindow window = new FrameWindow();
    private int publications;
    private boolean pairReady;
    private double targetX, targetY, targetZ;
    private ContactPath renderPath;
    private int displayedPhase;
    private boolean holdPose;
    private float targetYaw;
    private int interpolation, lastPoseTick = Integer.MIN_VALUE;
    private final FighterFrame frame = new FighterFrame();
    private String received;
    private String previousShots = "";
    private BattleStats report;
    private List<Projectile> flights = Collections.emptyList();
    private Machine current;

    public MachineEntity(World world) {
        super(world);
        noClip = true;
        isImmuneToFire = true;
        // A visible portion of the floor or an outgoing projectile can be well outside this body.
        ignoreFrustumCheck = true;
    }

    @Override
    protected void entityInit() {
        for (int field : new int[] { TYPE, SIDE, RIVAL, OWNER, GROUND, ARENA_X, ARENA_Z, SEED, VIEW }) {
            dataWatcher.addObject(field, 0);
        }
        dataWatcher.addObject(MATCH_FRAME, "");
        dataWatcher.addObject(ODD_FRAME, "");
        dataWatcher.updateObject(TYPE, Machine.ROSTER[0].controller);
    }

    public int value(int field) {
        switch (field) {
            case SIDE:
                if (worldObj.isRemote && received == null) return 0;
                return dataWatcher.getWatchableObjectInt(SIDE);
            case TYPE: case RIVAL: case OWNER: case GROUND: case ARENA_X: case ARENA_Z: case SEED: case VIEW:
                return dataWatcher.getWatchableObjectInt(field);
            case CAST: case STUN: case WINDUP: case CHILL: case BREACH:
                return frame.values[field] & 255;
            case DAMAGE:
                return frame.values[field] & 0xFFFF;
            default:
                return frame.values[field];
        }
    }

    // Upper bits share the existing status updates. A zero budget is a normal-speed match.
    public int filmLength() { return frame.values[WINDUP] >>> 8 & 0xFFFFF; }

    public String trialPrefix() {
        int trial = frame.values[WINDUP] >>> 28;
        return trial == 1 ? "b " : trial == 2 ? "d " : "";
    }
    public int filmElapsed() { return frame.values[CHILL] >>> 8; }
    public int bound() { return frame.values[STUN] >>> 8 & 255; }
    public int boost() { return frame.values[BREACH] >>> 8 & 255; }
    public int guard() { return frame.values[BREACH] >>> 16 & 255; }
    public Clash.Cue reaction() { return Clash.Cue.decode(frame.values[BREACH] >>> 24); }
    public CombatEvent[] events() { return frame.events; }

    public boolean hasEvent(CombatEvent.Type type, int lifetime) {
        for (CombatEvent event : frame.events) {
            if (event.type == type && value(TIME) - event.tick < lifetime) return true;
        }
        return false;
    }

    public CombatEvent latestEvent(int lifetime) {
        CombatEvent[] events = frame.events;
        if (events.length == 0) return null;
        CombatEvent event = events[events.length - 1];
        return value(TIME) - event.tick < lifetime ? event : null;
    }

    public int displayedDamage() {
        int burst = frame.values[DAMAGE] >>> 16 & 0x7FFF;
        return burst == 0 ? value(DAMAGE) : burst;
    }
    public boolean burstCritical() { return critical() || frame.values[DAMAGE] < 0; }
    public int lastGraze() { return (frame.values[STUN] >>> 16) - 1; }
    public boolean ricochet() { return frame.values[CAST] < 0; }
    public int hydraulicPhase() { return frame.values[CAST] >>> 28 & 7; }
    public int recovery() { return frame.values[CAST] >>> 8 & 255; }
    public int recoveryStart() { return frame.values[CAST] >>> 16 & 255; }
    public boolean beyondReach() { return (frame.values[CAST] & 1 << 24) != 0; }
    public Rules rules() {
        if ((frame.values[CAST] & 1 << 27) != 0) return Rules.REWORK;
        return (frame.values[CAST] & 1 << 25) == 0 ? Rules.CLASSIC : Rules.TACTICAL;
    }
    public boolean waiting() { return (frame.values[CAST] & 1 << 26) != 0; }

    public LabTuning labTuning() { return LabTuning.visual(getEntityId()); }

    public int maximumHealth() { return labTuning().maximum(kind().health); }

    public Machine kind() {
        int meta = value(TYPE);
        return current != null && current.controller == meta ? current : Machine.byController(meta);
    }

    public List<Projectile> shots() {
        String data = frame.shots;
        if (!previousShots.equals(data)) {
            int split = data.indexOf('|');
            flights = Projectile.decode(split < 0 ? data : data.substring(0, split));
            if (split >= 0) report = BattleStats.decode(data.substring(split + 1));
            previousShots = data;
        }
        return flights;
    }

    public BattleStats report() {
        shots();
        return report;
    }

    public int passiveProgress() { return value(PROGRESS) & 255; }
    public int released() { return value(PROGRESS) >>> 8 & 255; }
    public int dodge() { return value(PROGRESS) >>> 16 & 255; }
    public boolean critical() { return (value(PROGRESS) & 1 << 24) != 0; }
    public int dodgeCooldown() { return value(PROGRESS) >>> 25; }

    public float viewYaw() { return value(VIEW) / 256f; }
    public double arenaX() { return value(ARENA_X) / 32.0; }
    public double arenaZ() { return value(ARENA_Z) / 32.0; }

    /** Local X runs left to right on the opening shot. Local Z points away from the viewer. */
    public double worldX(double x, double z) {
        double yaw = Math.toRadians(viewYaw());
        return arenaX() - x * Math.cos(yaw) - z * Math.sin(yaw);
    }

    public double worldZ(double x, double z) {
        double yaw = Math.toRadians(viewYaw());
        return arenaZ() - x * Math.sin(yaw) + z * Math.cos(yaw);
    }

    private double localX() { return (value(POSE) >> 16) / 256.0; }
    private double localZ() { return (short) value(POSE) / 256.0; }

    public float combatPartial(float partial) {
        int frame = value(SLOW_FRAME);
        return frame < 0 ? partial : (frame % Duel.SLOW_RATE + partial) / Duel.SLOW_RATE;
    }

    // Tick endpoints alone can coincide even though both machines met halfway through.
    // The automatic camera, the normal world renderer and the effects use this same path.
    private double pathTime(float partial) {
        int rate = value(SLOW_FRAME) < 0 ? 1 : Duel.SLOW_RATE;
        double time = (displayedPhase + (holdPose ? 1.0 : partial)) / rate;
        return renderPath.displayTime(time, rate);
    }

    public double renderX(float partial) {
        if (renderPath == null) return lastTickPosX + (posX - lastTickPosX) * partial;
        double t = pathTime(partial);
        return worldX(renderPath.sample(t, ContactPath.X), renderPath.sample(t, ContactPath.Z));
    }

    public double renderZ(float partial) {
        if (renderPath == null) return lastTickPosZ + (posZ - lastTickPosZ) * partial;
        double t = pathTime(partial);
        return worldZ(renderPath.sample(t, ContactPath.X), renderPath.sample(t, ContactPath.Z));
    }

    public double renderY(float partial) {
        if (renderPath == null) return lastTickPosY + (posY - lastTickPosY) * partial;
        return value(GROUND) + renderPath.sample(pathTime(partial), ContactPath.HEIGHT);
    }

    public double renderDistance(MachineEntity other, float partial) {
        return Math.hypot(renderX(partial) - other.renderX(partial), renderZ(partial) - other.renderZ(partial));
    }

    // The local X axis is mirrored in world space. Keep visual recoil inside the same rail.
    public double railGap(MachineEntity other, float partial) {
        double yaw = Math.toRadians(renderYaw(partial));
        double outer = kind().hull.outerSquared(arenaX() - renderX(partial), renderZ(partial) - arenaZ(),
            Math.sin(yaw), Math.cos(yaw));
        return Duel.radius(kind(), other.kind()) - Math.sqrt(outer);
    }

    public float renderYaw(float partial) {
        MachineEntity other = rules() == Rules.REWORK ? rival() : null;
        if (other == null) return prevRotationYaw + (rotationYaw - prevRotationYaw) * partial;
        return (float) Math.toDegrees(Math.atan2(renderX(partial) - other.renderX(partial),
            other.renderZ(partial) - renderZ(partial)));
    }

    public MachineEntity rival() {
        Entity other = worldObj.getEntityByID(value(RIVAL));
        return other instanceof MachineEntity ? (MachineEntity) other : null;
    }

    public boolean destroyed() {
        return value(RESULT) == Duel.LOSS || (value(RESULT) == Duel.DRAW && value(HP) == 0);
    }

    @Override
    public boolean shouldRenderInPass(int pass) {
        return value(SIDE) != 0 && (pass == 0 || pass == 1);
    }

    void configure(Duel.Fighter fighter, MachineEntity opponent, int ownerId, int floor, float view,
                   double x, double z, int seed) {
        dataWatcher.updateObject(TYPE, fighter.kind.controller);
        dataWatcher.updateObject(SIDE, fighter.direction);
        dataWatcher.updateObject(RIVAL, opponent.getEntityId());
        dataWatcher.updateObject(OWNER, ownerId);
        dataWatcher.updateObject(GROUND, floor);
        dataWatcher.updateObject(VIEW, Math.round(view * 256));
        dataWatcher.updateObject(ARENA_X, (int) Math.round(x * 32));
        dataWatcher.updateObject(ARENA_Z, (int) Math.round(z * 32));
        dataWatcher.updateObject(SEED, seed);
        prevRotationYaw = rotationYaw = view + 90 * fighter.direction;
        resize();
    }

    private void resize() {
        current = kind();
        setSize((float) (2 * current.bodyRadius), current.height);
        setPosition(posX, posY, posZ);
    }

    static void syncPair(MachineEntity gold, MachineEntity blue, Duel duel, int budget, int elapsed) {
        gold.sync(duel, duel.left, budget, elapsed);
        blue.sync(duel, duel.right, budget, elapsed);
        String pair = FighterFrame.encode(gold.frame, blue.frame);
        if (budget == 0 && duel.rules == Rules.REWORK) {
            int serial = gold.publications++;
            gold.dataWatcher.updateObject((serial & 1) == 0 ? MATCH_FRAME : ODD_FRAME, FrameWindow.packet(serial, pair));
        } else {
            gold.dataWatcher.updateObject(MATCH_FRAME, pair);
        }
    }

    private void sync(Duel duel, Duel.Fighter fighter, int budget, int elapsed) {
        frame.capture(duel, fighter, budget, elapsed);
        Movement body = fighter.motion;
        double height = body.path != null ? body.height : fighter.kind.lift(fighter.casting, fighter.windup);
        setPosition(worldX(body.x, body.z), value(GROUND) + height, worldZ(body.x, body.z));
        rotationYaw = viewYaw() + (float) Math.toDegrees(Math.atan2(body.faceX, body.faceZ));
    }

    // Forge can deliver the two entity updates on opposite sides of a render frame.
    // Read both poses, clocks, hit points and flights together, including for late spectators.
    private boolean receivePair(MachineEntity other) {
        if (other == null || other.isDead || other.value(RIVAL) != getEntityId()) return false;
        // Either entity can update first. Advance the shared clock once and let each entity
        // move in its own update, after the world has saved its previous coordinates.
        if (pairReady) {
            pairReady = false;
            return true;
        }
        boolean first = dataWatcher.getWatchableObjectInt(SIDE) == 1;
        MachineEntity gold = first ? this : other;
        MachineEntity blue = first ? other : this;
        String data = gold.window.next(gold.dataWatcher.getWatchableObjectString(MATCH_FRAME),
            gold.dataWatcher.getWatchableObjectString(ODD_FRAME), gold.value(RESULT) != 0);
        if (data != null && (data != received || data != other.received)) {
            FighterFrame.decode(data, gold.frame, blue.frame);
            received = other.received = data;
        }
        if (received == null || other.received == null) return false;
        other.pairReady = true;
        return true;
    }

    @Override
    public void setPositionAndRotation2(double x, double y, double z, float yaw, float pitch, int steps) {
        // Tracking still uses vanilla world coordinates. Interpolate from the synchronized pose only.
    }

    @Override
    public void onUpdate() {
        MachineEntity other = rival();
        if (!worldObj.isRemote) {
            if (ticksExisted > 3 && other == null) setDead();
            return;
        }
        if (!receivePair(other)) return;
        if (current != kind()) resize();
        if (lastPoseTick != value(TIME)) {
            renderPath = frame.path;
            displayedPhase = -1;
            int last = renderPath == null ? -1 : renderPath.count - 1;
            double x = renderPath == null ? localX() : renderPath.x(last);
            double z = renderPath == null ? localZ() : renderPath.z(last);
            double height = renderPath == null ? kind().lift(value(CAST), value(WINDUP)) : renderPath.height(last);
            targetX = worldX(x, z);
            targetZ = worldZ(x, z);
            targetY = value(GROUND) + height;
            targetYaw = viewYaw() + (float) Math.toDegrees(Math.atan2(other.localX() - x, other.localZ() - z));
            interpolation = value(SLOW_FRAME) >= 0 ? Duel.SLOW_RATE : 1;
            lastPoseTick = value(TIME);
        }
        if (renderPath != null) {
            // A repeated watcher frame holds its last pose instead of replaying the approach.
            // Keep the remaining path for subsequent slow-motion updates of this combat tick.
            int slow = value(SLOW_FRAME);
            int phase = slow < 0 ? 0 : slow % Duel.SLOW_RATE;
            holdPose = phase <= displayedPhase;
            if (holdPose) return;
            displayedPhase = phase;
            interpolation = slow < 0 ? 1 : Duel.SLOW_RATE - phase;
        }
        if (interpolation > 0) {
            setPosition(posX + (targetX - posX) / interpolation, posY + (targetY - posY) / interpolation,
                posZ + (targetZ - posZ) / interpolation);
            rotationYaw += MathHelper.wrapAngleTo180_float(targetYaw - rotationYaw) / interpolation;
            interpolation--;
        }
    }

    @Override
    public String getCommandSenderName() {
        return kind().title;
    }

    // A duel is a temporary event. Chunk saves must never revive half a fight.
    @Override public boolean writeToNBTOptional(NBTTagCompound tag) { return false; }
    @Override public boolean writeMountToNBT(NBTTagCompound tag) { return false; }
    @Override protected void writeEntityToNBT(NBTTagCompound tag) {}
    @Override protected void readEntityFromNBT(NBTTagCompound tag) { setDead(); }
}
