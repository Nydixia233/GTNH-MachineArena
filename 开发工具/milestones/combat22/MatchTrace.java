package cn.aivideo.machinearena.client;

import cn.aivideo.machinearena.MachineArena;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.lang.reflect.Field;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.ArenaProbe.log;
import static cn.aivideo.machinearena.client.ArenaProbe.soundBytes;

/** QA-only observer. One recording owns one pair, from countdown to its detached report. */
public final class MatchTrace implements ArenaProbe.MatchLog {
    private final String name;
    private final ArenaClient client = (ArenaClient) MachineArena.proxy;
    private final MatchReport previous = client.report;
    private final Field left = clientField("left");
    private final Field right = clientField("right");
    private final Field reported = clientField("reportedEntity");
    private MachineEntity gold, blue;
    private String lastState, lastFrame;
    private boolean reportedPair;
    private int accepted, lastIndex = -1;
    private String view;
    private int lastEvent = Integer.MIN_VALUE;

    public MatchTrace(String name) {
        this.name = name;
        log("observe22 " + name + " server");
    }

    private static Field clientField(String name) {
        try {
            Field field = ArenaClient.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    // Accessed only from the integrated server thread. Bind independently
    // of client arrival so that even the initial countdown can be checked.
    private MachineEntity serverGold;
    private int serial;

    @Override
    public void serverFrame(MinecraftServer server) {
        if (server == null || server.getConfigurationManager().playerEntityList.isEmpty()) return;
        EntityPlayerMP player = (EntityPlayerMP) server.getConfigurationManager().playerEntityList.get(0);
        if (serverGold == null) {
            for (Object entity : player.worldObj.loadedEntityList) {
                if (!(entity instanceof MachineEntity)) continue;
                MachineEntity a = (MachineEntity) entity;
                if (!a.isDead && a.value(SIDE) == 1 && a.value(OWNER) == player.getEntityId() && a.value(RESULT) == 0) {
                    serverGold = a;
                    break;
                }
            }
        }
        MachineEntity a = serverGold;
        if (a == null || a.isDead) return;
        MachineEntity b = a.rival();
        if (b == null || b.isDead || !paired(a, b, player.getEntityId())) {
            log("serverMismatch22 " + name + " " + serial);
            return;
        }
        log("server22 " + name + " " + a.getEntityId() + " " + b.getEntityId() + " " + a.value(OWNER)
            + " " + serial++ + " " + pose(a, b) + " " + combat(a, b));
    }

    private static boolean paired(MachineEntity a, MachineEntity b, int owner) {
        return a.rival() == b && b.rival() == a && a.value(SIDE) == 1 && b.value(SIDE) == -1
            && a.value(OWNER) == owner && b.value(OWNER) == owner && a.value(SEED) == b.value(SEED)
            && a.rules() == b.rules() && a.value(TIME) == b.value(TIME)
            && a.value(SLOW_FRAME) == b.value(SLOW_FRAME) && a.value(FINISH) == b.value(FINISH)
            && a.filmLength() == b.filmLength() && a.filmElapsed() == b.filmElapsed();
    }

    private static String pose(MachineEntity a, MachineEntity b) {
        return a.value(TIME) + " " + a.value(POSE) + " " + b.value(POSE) + " " + a.value(HP) + " " + b.value(HP)
            + " " + a.value(SLOW_FRAME) + " " + a.value(ENERGY) + " " + b.value(ENERGY);
    }

    private static String combat(MachineEntity a, MachineEntity b) {
        return a.value(STRIKE) + " " + b.value(STRIKE) + " " + a.value(SPECIAL) + " " + b.value(SPECIAL)
            + " " + a.value(FINISH) + " " + a.value(CAST_START) + " " + b.value(CAST_START)
            + " " + a.filmLength() + " " + a.filmElapsed() + " " + a.value(SEED) + " " + a.value(TYPE)
            + " " + b.value(TYPE) + " " + a.rules().ordinal() + " " + a.value(CAST) + " " + b.value(CAST)
            + " " + a.value(WINDUP) + " " + b.value(WINDUP) + " " + a.value(INTERRUPT) + " " + b.value(INTERRUPT)
            + " " + a.released() + " " + b.released() + " " + a.value(HIT) + " " + b.value(HIT)
            + " " + a.value(RESULT) + " " + b.value(RESULT);
    }

    @Override
    public void sample(Minecraft mc, int index, ArenaCamera camera) {
        try {
            MachineEntity a = (MachineEntity) left.get(client);
            MachineEntity b = (MachineEntity) right.get(client);
            if (a == null || b == null || a.isDead || b.isDead || a.value(SIDE) == 0 || b.value(SIDE) == 0) return;
            if (gold == null && a.value(RESULT) != 0) return;
            if (a.worldObj != mc.theWorld || b.worldObj != mc.theWorld || !paired(a, b, mc.thePlayer.getEntityId())) {
                throw new IllegalStateException("Mismatched owner or pair in " + name);
            }
            if (gold == null) {
                gold = a;
                blue = b;
                log("pair22 " + name + " " + a.getEntityId() + " " + b.getEntityId() + " " + a.value(OWNER)
                    + " " + a.kind().key + " " + b.kind().key + " " + a.rules() + " " + a.value(SEED)
                    + " " + a.filmLength() + " " + a.value(TIME));
            } else if (gold != a || blue != b) {
                throw new IllegalStateException("Second pair in " + name);
            }
            if (!reportedPair && a.value(RESULT) != 0 && b.value(RESULT) != 0
                    && client.report != null && client.report != previous && reported.getInt(client) == a.getEntityId()
                    && a.report() != null && b.report() != null) {
                log("report22 " + name + " " + a.getEntityId() + " " + b.getEntityId() + " " + a.value(FINISH)
                    + " " + a.value(RESULT) + " " + b.value(RESULT) + " " + a.report().encode()
                    + " " + b.report().encode() + " " + client.report.command(false, true, false));
                reportedPair = true;
            }
            if (index < 0 || camera != null && client.automaticView()) {
                record(index, camera);
            }
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public void finish() {
        log("tail22 " + name + " " + lastIndex + " " + accepted + " " + lastFrame + " " + reportedPair);
    }

    // A slow tick may occur on several server frames. Film playback can also skip a tick.
    private void record(int index, ArenaCamera camera) {
        MachineEntity a = gold, b = blue;
        int now = a.value(TIME);
        String key = now + "/" + a.value(SLOW_FRAME) + "/" + a.filmElapsed();
        if (index >= 0) {
            accepted++;
            lastIndex = index;
            Minecraft mc = Minecraft.getMinecraft();
            String current = client.mode() + " " + mc.gameSettings.hideGUI + " " + (mc.currentScreen == null);
            if (!current.equals(view)) log("view22 " + name + " " + index + " " + current);
            view = current;
        }
        if (key.equals(index < 0 ? lastState : lastFrame)) return;
        String base = pose(a, b);
        String cues = combat(a, b);
        if (index < 0) {
            lastState = key;
            log("stateTick " + name + " " + base + " " + cues);
            return;
        }
        lastFrame = key;
        log("track " + name + " " + index + " " + base + " " + camera.posX + " " + camera.posY + " "
            + camera.posZ + " " + camera.rotationYaw + " " + camera.rotationPitch + " " + a.arenaX()
            + " " + a.value(GROUND) + " " + a.arenaZ() + " " + cues);
        if (now == lastEvent) return;
        lastEvent = now;
        flights(a, now, index);
        flights(b, now, index);
        if (now == a.value(STRIKE) || now == b.value(STRIKE) || now == a.value(FINISH) || now % 20 == 0) {
            log("event " + name + " " + index + " tick=" + now + " sound=" + soundBytes()
                + " sampleNs=" + System.nanoTime() + " hit=" + a.value(STRIKE) + "/" + b.value(STRIKE)
                + " special=" + a.value(SPECIAL) + "/" + b.value(SPECIAL) + " end=" + a.value(FINISH));
        }
    }

    private void flights(MachineEntity entity, int tick, int index) {
        for (Projectile shot : entity.shots()) {
            if (shot.fired == tick || shot.finished == tick) {
                log("flight " + name + " " + index + " " + tick + " " + entity.value(SIDE) + " " + shot.fired
                    + " " + shot.part + " " + shot.finished + " " + shot.hit + " " + shot.x + " " + shot.z
                    + " " + shot.dx + " " + shot.dz + " " + shot.travel);
            }
        }
    }
}
