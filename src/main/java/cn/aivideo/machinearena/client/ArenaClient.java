package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;

import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineArena;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class ArenaClient extends MachineArena.Common {
    private final Minecraft mc = Minecraft.getMinecraft();
    private final Random audio = new Random();
    private final MachineRenderer renderer = new MachineRenderer(this);
    private MachineEntity left, right;
    private World world;
    private boolean openMenu;
    boolean focusedView = true;
    ArenaCamera.Mode view = ArenaCamera.Mode.FOLLOW;
    private ArenaCamera camera;
    private int lastTick = -100;

    @Override
    public void register() {
        if (!Loader.isModLoaded("blockrenderer6343")) {
            throw new IllegalStateException("机器斗蛐蛐需要 GTNH 2.9.3 自带的 BlockRenderer6343。");
        }
        RenderingRegistry.registerEntityRenderingHandler(MachineEntity.class, renderer);
        FMLCommonHandler.instance().bus().register(this);
        MinecraftForge.EVENT_BUS.register(this);
        ClientCommandHandler.instance.registerCommand(new CommandBase() {
            @Override public String getCommandName() { return "dq"; }
            @Override public String getCommandUsage(ICommandSender sender) { return "/dq"; }
            @Override public int getRequiredPermissionLevel() { return 0; }

            @Override
            public void processCommand(ICommandSender sender, String[] args) {
                if (args.length == 0) {
                    // GuiChat closes after dispatch, so defer showing the picker until the next tick.
                    openMenu = true;
                } else {
                    mc.thePlayer.sendChatMessage("/dq " + String.join(" ", args));
                }
            }
        });
    }

    @SubscribeEvent
    public void update(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (mc.theWorld != world) {
            MachineModel.clear();
            camera = null;
            left = right = null;
            world = mc.theWorld;
            openMenu = false;
        }
        if (world == null || mc.thePlayer == null) return;
        MachineEntity nearest = closestMatch(mc.thePlayer);
        if (nearest != left) {
            left = nearest;
            lastTick = nearest == null ? -100 : nearest.value(TIME) - 1;
        }
        right = left == null ? null : left.rival();
        if (!ownsMatch()) camera = null;
        if (openMenu) {
            openMenu = false;
            mc.displayGuiScreen(new SelectionScreen(this, left, right));
        }
        if (right == null || mc.isGamePaused()) return;
        int now = left.value(TIME);
        if (now == lastTick) return;
        if (now <= 0 && now % 20 == 0) {
            mc.thePlayer.playSound("random.click", 0.26f, now == 0 ? 1.6f : 1);
        }
        if (reached(Duel.OVERCLOCK + 1, now)) {
            mc.thePlayer.playSound("tile.piston.out", 0.36f, 0.75f);
            mc.thePlayer.playSound("random.fizz", 0.27f, 0.86f);
        }
        if (left.value(FINISH) >= 0) {
            int after = now - left.value(FINISH);
            if (after == BattleEffects.BREAK_TICK) mc.thePlayer.playSound("random.explode", 0.38f, 1.04f);
            if (after == 12) mc.thePlayer.playSound("dig.stone", 0.21f, 0.63f);
            if (after == 15) mc.thePlayer.playSound("random.levelup", 0.28f, 0.97f);
        }
        sound(left);
        sound(right);
        lastTick = now;
    }

    private MachineEntity closestMatch(EntityPlayer viewer) {
        double best = 100 * 100;
        MachineEntity candidate = null;
        for (Object object : world.loadedEntityList) {
            if (!(object instanceof MachineEntity)) continue;
            MachineEntity entity = (MachineEntity) object;
            if (entity.isDead || entity.value(SIDE) != 1) continue;
            MachineEntity other = entity.rival();
            if (other == null || other.isDead) continue;
            if (entity.value(OWNER) == viewer.getEntityId()) return entity;
            double distance = viewer.getDistanceSq(entity.arenaX(), entity.value(GROUND), entity.arenaZ());
            if (distance < best) {
                best = distance;
                candidate = entity;
            }
        }
        return candidate;
    }

    private boolean reached(int event, int now) {
        return lastTick < event && event <= now && now - event <= 2;
    }

    private void sound(MachineEntity fighter) {
        int now = fighter.value(TIME);
        if (now < 0) return;
        if (reached(fighter.value(CAST_START), now)) {
            mc.thePlayer.playSound("tile.piston.in", 0.22f, 0.84f);
        }
        if (reached(fighter.value(INTERRUPT), now)) {
            mc.thePlayer.playSound("random.break", 0.26f, 0.84f);
        }
        if (fighter.kind().passive == Machine.Passive.FEEDBACK && reached(fighter.value(PASSIVE), now)) {
            mc.thePlayer.playSound("random.fizz", 0.25f, 1.53f);
        }
        for (Projectile shot : fighter.shots()) {
            if (shot.part != Projectile.RETURN && reached(shot.fired, now)) {
                boolean special = shot.part > 0;
                float pitch = 0.78f + fighter.kind().ordinal() * 0.18f + shot.part * 0.06f;
                mc.thePlayer.playSound("random.bow", special ? 0.22f : 0.11f, pitch);
            }
            if (!shot.hit && shot.finished >= 0 && reached(shot.finished, now)) {
                if (shot.slam(fighter.kind())) mc.thePlayer.playSound("random.explode", 0.22f, 0.73f);
                else mc.thePlayer.playSound("random.fizz", 0.08f, 1.81f);
            }
        }
        int strike = fighter.value(STRIKE);
        if (!reached(strike, now)) return;
        boolean skill = fighter.value(SPECIAL) == strike;
        String sample;
        float pitch;
        switch (fighter.kind().skill) {
            case SLAM:
                sample = skill ? "random.anvil_land" : "dig.stone";
                pitch = 0.72f;
                if (skill) mc.thePlayer.playSound("random.explode", 0.18f, 0.63f);
                break;
            case JET:
                sample = skill ? "dig.glass" : "step.snow";
                pitch = 0.88f;
                if (skill) mc.thePlayer.playSound("random.fizz", 0.23f, 1.26f);
                break;
            case ARC:
                sample = skill ? "fireworks.blast" : "random.fizz";
                pitch = 0.78f;
                if (skill) mc.thePlayer.playSound("random.fizz", 0.21f, 0.67f);
                break;
            case SLASH:
                sample = "mob.sheep.shear";
                pitch = skill ? 0.91f + 0.15f * fighter.released() : 0.76f;
                if (skill) mc.thePlayer.playSound("random.anvil_use", 0.11f, pitch * 1.19f);
                break;
            default: return;
        }
        if (fighter.value(PASSIVE) == strike) pitch *= 1.19f;
        mc.thePlayer.playSound(sample, skill ? 0.43f : 0.22f, pitch + audio.nextFloat() * 0.08f);
    }

    private boolean ownsMatch() {
        return left != null && right != null && mc.thePlayer != null
            && left.value(OWNER) == mc.thePlayer.getEntityId();
    }

    boolean fighting() {
        return ownsMatch() && left.value(RESULT) == 0;
    }

    boolean automaticView() {
        return view != ArenaCamera.Mode.FREE && ownsMatch() && world == mc.theWorld
            && mc.renderViewEntity == mc.thePlayer && !mc.thePlayer.isDead && !mc.thePlayer.isPlayerSleeping()
            && !left.isDead && !right.isDead;
    }

    @SubscribeEvent
    public void stage(RenderWorldLastEvent event) {
        if (!automaticView()) return;
        if (camera == null) camera = new ArenaCamera();
        camera.frame(mc, left, right, view, event.partialTicks);
        renderer.broadcast(camera, left, right, event.partialTicks);
    }

    private boolean focused() {
        return focusedView && ownsMatch() && mc.currentScreen == null && !mc.gameSettings.hideGUI;
    }

    @SubscribeEvent
    public void hand(RenderHandEvent event) {
        if (focused() || mc.currentScreen instanceof SelectionScreen || automaticView()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void focusedOverlay(RenderGameOverlayEvent.Pre event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        boolean picking = mc.currentScreen instanceof SelectionScreen;
        if (!picking && !focused()) return;
        // This replaces the HUD for the current frame only. Chat, menus and F1 remain vanilla.
        event.setCanceled(true);
        mc.entityRenderer.setupOverlayRendering();
        if (picking) return;
        BattleHud.draw(event.resolution, left, right, event.partialTicks, true);
    }

    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || mc.gameSettings.hideGUI
                || mc.currentScreen instanceof SelectionScreen || left == null || right == null) return;
        BattleHud.draw(event.resolution, left, right, event.partialTicks, false);
    }
}
