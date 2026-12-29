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
        ARENA_X = 22, ARENA_Z = 23, SEED = 24, CAST_START = 25, VIEW = 26, FLIGHTS = 27,
        PASSIVE = 28, INTERRUPT = 29, SLOW_FRAME = 30, PROGRESS = 31;

    private double targetX, targetY, targetZ;
    private float targetYaw;
    private int interpolation, lastPoseTick = Integer.MIN_VALUE, shotRevision;
    private String previousShots = "";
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
        for (int field = TYPE; field <= PROGRESS; field++) {
            if (field == FLIGHTS) dataWatcher.addObject(field, "");
            else dataWatcher.addObject(field, 0);
        }
        dataWatcher.updateObject(TYPE, Machine.ROSTER[0].controller);
        dataWatcher.updateObject(SLOW_FRAME, -1);
    }

    public int value(int field) {
        return dataWatcher.getWatchableObjectInt(field);
    }

    public Machine kind() {
        int meta = value(TYPE);
        return current != null && current.controller == meta ? current : Machine.byController(meta);
    }

    public List<Projectile> shots() {
        String data = dataWatcher.getWatchableObjectString(FLIGHTS);
        if (!previousShots.equals(data)) {
            flights = Projectile.decode(data);
            previousShots = data;
        }
        return flights;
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

    public MachineEntity rival() {
        Entity other = worldObj.getEntityByID(value(RIVAL));
        return other instanceof MachineEntity ? (MachineEntity) other : null;
    }

    public boolean destroyed() {
        return value(RESULT) == Duel.LOSS || (value(RESULT) == Duel.DRAW && value(HP) == 0);
    }

    @Override
    public boolean shouldRenderInPass(int pass) {
        return pass == 0 || pass == 1;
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

    void sync(Duel duel, Duel.Fighter fighter) {
        Movement body = fighter.motion;
        // Keep the high precision pose with the combat clock. Vanilla movement packets skip
        // small moves and quantize turns to a byte, which is noticeable on a 19-block body.
        int gridX = (int) Math.round(body.x * 256);
        int gridZ = (int) Math.round(body.z * 256);
        dataWatcher.updateObject(POSE, gridX << 16 | gridZ & 0xFFFF);
        double height = fighter.kind.lift(fighter.casting, fighter.windup);
        setPosition(worldX(body.x, body.z), value(GROUND) + height, worldZ(body.x, body.z));
        rotationYaw = viewYaw() + (float) Math.toDegrees(Math.atan2(body.faceX, body.faceZ));
        dataWatcher.updateObject(HP, fighter.hp);
        dataWatcher.updateObject(TIME, duel.tick);
        dataWatcher.updateObject(ENERGY, fighter.energy());
        dataWatcher.updateObject(CAST, fighter.casting);
        dataWatcher.updateObject(WINDUP, fighter.windup);
        dataWatcher.updateObject(STUN, fighter.stun);
        dataWatcher.updateObject(CHILL, fighter.chill);
        dataWatcher.updateObject(BREACH, fighter.breach);
        dataWatcher.updateObject(STRIKE, fighter.lastStrike);
        dataWatcher.updateObject(SPECIAL, fighter.lastSpecial);
        dataWatcher.updateObject(CAST_START, fighter.castStart);
        dataWatcher.updateObject(PASSIVE, fighter.lastPassive);
        dataWatcher.updateObject(INTERRUPT, fighter.interrupted);
        dataWatcher.updateObject(SLOW_FRAME, duel.slowFrame);
        // The last seven bits hold the server's randomized cooldown (0–102 arena ticks).
        dataWatcher.updateObject(PROGRESS, fighter.passiveProgress() | fighter.released << 8
            | body.dodge << 16 | (fighter.hitCritical ? 1 << 24 : 0) | body.evadeIn << 25);
        if (shotRevision != fighter.shotRevision) {
            dataWatcher.updateObject(FLIGHTS, Projectile.encode(fighter.shots));
            shotRevision = fighter.shotRevision;
        }
        dataWatcher.updateObject(HIT, fighter.lastHit);
        dataWatcher.updateObject(DAMAGE, fighter.damage);
        dataWatcher.updateObject(RESULT, fighter.result);
        dataWatcher.updateObject(FINISH, duel.endedAt);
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
        if (current != kind()) resize();
        if (other == null) return;
        if (lastPoseTick != value(TIME)) {
            double x = localX(), z = localZ();
            targetX = worldX(x, z);
            targetZ = worldZ(x, z);
            targetY = value(GROUND) + kind().lift(value(CAST), value(WINDUP));
            targetYaw = viewYaw() + (float) Math.toDegrees(Math.atan2(other.localX() - x, other.localZ() - z));
            interpolation = value(SLOW_FRAME) >= 0 ? Duel.SLOW_RATE : 1;
            lastPoseTick = value(TIME);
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
