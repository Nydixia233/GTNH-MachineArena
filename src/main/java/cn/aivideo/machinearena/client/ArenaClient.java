package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;

import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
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
import cn.aivideo.machinearena.Rules;
import cn.aivideo.machinearena.Tournament;
import cn.aivideo.machinearena.Weapon;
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
    private final MachineAudio machineAudio = new MachineAudio(mc);
    private final MachineRenderer renderer = new MachineRenderer(this);
    private MachineEntity left, right;
    private MachineEntity followed;
    private boolean quiet;
    private World world;
    private boolean openMenu;
    private boolean openReport;
    MatchReport report;
    volatile Tournament cup;
    StudioPanel scout;
    Rules rules = Rules.REWORK;
    private int reportedEntity = -1;
    boolean focusedView = true;
    private ArenaCamera.Mode view = ArenaCamera.Mode.FOLLOW;
    private ArenaCamera.Mode spectatorView = ArenaCamera.Mode.FOLLOW;
    private ArenaCamera camera;
    private int lastTick = -100;

    @Override
    public void receiveCup(Tournament snapshot) {
        cup = snapshot;
    }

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
            public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
                if (args.length == 1) return getListOfStringsMatchingLastWord(args, "watch", "report", "scout", "rework", "classic");
                if (args.length == 2 && args[0].equalsIgnoreCase("watch")) {
                    return getListOfStringsMatchingLastWord(args, "off");
                }
                return null;
            }

            @Override
            public void processCommand(ICommandSender sender, String[] args) {
                if (args.length > 0 && args[0].equalsIgnoreCase("watch")) {
                    if (args.length > 2) throw new WrongUsageException("/dq watch [发起人名字|off]");
                    if (args.length == 2 && args[1].equalsIgnoreCase("off")) {
                        leaveWatch();
                        sender.addChatMessage(new ChatComponentText("已退出旁观。"));
                    } else {
                        watch(args.length == 2 ? args[1] : null);
                    }
                    return;
                }
                Rules selected = args.length == 0 ? Rules.TACTICAL : Rules.fromPrefix(args[0]);
                int at = selected == Rules.TACTICAL ? 0 : 1;
                if (at == 1 && args.length == 1) {
                    rules = selected;
                    openMenu = true;
                    openReport = false;
                } else if (args.length > at && args[at].equalsIgnoreCase("scout")) {
                    if (args.length < at + 3 || args.length > at + 5) {
                        throw new WrongUsageException("/dq [rework|classic] scout <机器> <对手> [起始种子] [局数 1～512]");
                    }
                    Machine a = Machine.byName(args[at + 1]), b = Machine.byName(args[at + 2]);
                    if (!selected.accepts(a) || !selected.accepts(b)) throw new WrongUsageException("请检查机名和对战规则。");
                    Tournament current = cup;
                    if (fighting() || current != null && current.winner() == null) {
                        throw new WrongUsageException("请先结束当前对战或赛事。");
                    }
                    int first = args.length > at + 3 ? parseInt(sender, args[at + 3]) : 0;
                    int count = args.length > at + 4 ? parseIntBounded(sender, args[at + 4], 1, 512) : StudioPanel.PAGE;
                    scout = new StudioPanel(a, b, selected, first, count);
                    openMenu = true;
                    openReport = false;
                } else if (args.length == 0 || (args.length == 1 && args[0].equalsIgnoreCase("report"))) {
                    // GuiChat closes after dispatch, so defer showing the picker until the next tick.
                    openMenu = true;
                    openReport = args.length == 1;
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
            machineAudio.stop();
            MachineModel.clear();
            camera = null;
            quiet = false;
            followed = null;
            left = right = null;
            world = mc.theWorld;
            openMenu = false;
            report = null;
            scout = null;
            cup = null;
            reportedEntity = -1;
        }
        if (world == null || mc.thePlayer == null) return;
        MachineEntity nearest = closestMatch(mc.thePlayer, null, followed);
        if (followed != null && followed != nearest) leaveWatch();
        if (nearest != left) {
            machineAudio.stop();
            left = nearest;
            lastTick = nearest == null ? -100 : nearest.value(TIME) - 1;
        }
        right = left == null ? null : left.rival();
        if (!inArena()) camera = null;
        if (inArena() && left.getEntityId() != reportedEntity && left.value(RESULT) != 0
                && right.value(RESULT) != 0 && left.report() != null && right.report() != null) {
            report = new MatchReport(left, right, watching());
            reportedEntity = left.getEntityId();
        }
        if (openMenu) {
            openMenu = false;
            boolean justEnded = cup == null && inArena() && left.value(RESULT) != 0 && reportedEntity == left.getEntityId();
            mc.displayGuiScreen(new SelectionScreen(this, left, right, (openReport || justEnded) && !fighting()));
            openReport = false;
        }
        if (right == null || quiet && !ownsMatch()) {
            machineAudio.stop();
            return;
        }
        if (mc.isGamePaused()) return;
        int now = left.value(TIME);
        if (now == lastTick) return;
        if (now <= 0 && now % 20 == 0 && (left.rules() != Rules.REWORK || inArena())) {
            mc.thePlayer.playSound("random.click", 0.26f, now == 0 ? 1.6f : 1);
        }
        if (left.rules() == Rules.REWORK) {
            machineAudio.tick(left, right, lastTick, inArena(), automaticView() ? camera : null);
            lastTick = now;
            return;
        }
        if (reached(Duel.OVERCLOCK + 1, now)) {
            mc.thePlayer.playSound("tile.piston.out", 0.36f, 0.75f);
            mc.thePlayer.playSound("random.fizz", 0.27f, 0.86f);
        }
        if (left.value(FINISH) >= 0) {
            int end = left.value(FINISH);
            if (left.destroyed() || right.destroyed()) {
                if (reached(end + BattleEffects.BREAK_TICK, now)) mc.thePlayer.playSound("machinearena:rupture", 0.69f, 1);
                if (reached(end + 12, now)) mc.thePlayer.playSound("dig.stone", 0.21f, 0.63f);
            }
            if (reached(end + 15, now)) mc.thePlayer.playSound("random.levelup", 0.24f, 0.97f);
        }
        sound(left);
        sound(right);
        lastTick = now;
    }

    private void watch(String name) {
        if (world == null || world != mc.theWorld) throw new WrongUsageException("请等场地加载后重试。");
        if (ownsMatch()) throw new WrongUsageException("你已在自己的擂台中。");
        EntityPlayer owner = name == null ? null : world.getPlayerEntityByName(name);
        if (name != null && owner == null) throw new WrongUsageException("附近找不到这位发起人。");
        MachineEntity target = closestMatch(mc.thePlayer, owner, null);
        if (target == null) throw new WrongUsageException("附近没有已加载的对战。");
        follow(target);
    }

    void watchNearest() {
        if (canWatch()) follow(left);
    }

    private void follow(MachineEntity target) {
        followed = target;
        spectatorView = ArenaCamera.Mode.FOLLOW;
        quiet = false;
        camera = null;
    }

    void leaveWatch() {
        followed = null;
        quiet = true;
        if (!ownsMatch()) {
            camera = null;
            machineAudio.stop();
        }
    }

    private MachineEntity closestMatch(EntityPlayer viewer, EntityPlayer owner, MachineEntity locked) {
        double best = 100 * 100;
        MachineEntity candidate = null;
        for (Object object : world.loadedEntityList) {
            if (!(object instanceof MachineEntity)) continue;
            MachineEntity entity = (MachineEntity) object;
            if (entity.isDead || entity.value(SIDE) != 1) continue;
            MachineEntity other = entity.rival();
            if (other == null || other.isDead) continue;
            if (entity.value(OWNER) == viewer.getEntityId()) return entity;
            if (locked != null && locked != entity) continue;
            if (owner != null && entity.value(OWNER) != owner.getEntityId()) continue;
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
        Weapon weapon = fighter.kind().weapon;
        if (reached(fighter.value(CAST_START), now)) {
            mc.thePlayer.playSound(weapon.chargeSound, 0.47f, 1);
        }
        if (fighter.lastGraze() >= 0 && reached(fighter.lastGraze(), now)) {
            mc.thePlayer.playSound("machinearena:graze", 0.55f, 1);
        }
        if (reached(fighter.value(INTERRUPT), now)) {
            mc.thePlayer.playSound("random.break", 0.26f, 0.84f);
        }
        if (fighter.kind().passive == Machine.Passive.FEEDBACK && reached(fighter.value(PASSIVE), now)) {
            mc.thePlayer.playSound("random.fizz", 0.25f, 1.53f);
        }
        for (Projectile shot : fighter.shots()) {
            if (shot.part != Projectile.RETURN && reached(shot.fired, now)) {
                if (shot.part > 0) {
                    float pitch = 1 + (shot.part - 1) * 0.075f;
                    mc.thePlayer.playSound(weapon.fireSound, 0.62f, pitch);
                } else {
                    mc.thePlayer.playSound("random.bow", 0.11f, weapon.launchPitch);
                }
            }
            if (!shot.hit && shot.finished >= 0 && reached(shot.finished, now)) {
                if (shot.slam(fighter.kind())) mc.thePlayer.playSound("random.explode", 0.22f, 0.73f);
                else mc.thePlayer.playSound("random.fizz", 0.08f, 1.81f);
            }
        }
        int strike = fighter.value(STRIKE);
        if (!reached(strike, now)) return;
        boolean skill = fighter.value(SPECIAL) == strike;
        String sample = skill ? weapon.impact : weapon.strike;
        float pitch = weapon.impactPitch;
        if (skill) {
            if (weapon == Weapon.BLADE) pitch = 0.91f + 0.15f * fighter.released();
            float echo = weapon == Weapon.BLADE ? pitch * 1.19f : weapon.echoPitch;
            mc.thePlayer.playSound(weapon.echo, weapon.echoVolume, echo);
        }
        if (fighter.value(PASSIVE) == strike) pitch *= 1.19f;
        mc.thePlayer.playSound(sample, skill ? 0.43f : 0.22f, pitch + audio.nextFloat() * 0.08f);
    }

    private boolean ownsMatch() {
        return left != null && right != null && mc.thePlayer != null
            && left.value(OWNER) == mc.thePlayer.getEntityId();
    }

    boolean watching() {
        return followed != null && left == followed && right != null;
    }

    private boolean inArena() { return ownsMatch() || watching(); }

    boolean canWatch() {
        return left != null && right != null && !inArena() && left.value(RESULT) == 0;
    }

    boolean fighting() { return inArena() && left.value(RESULT) == 0; }

    ArenaCamera.Mode mode() { return watching() ? spectatorView : view; }

    void nextMode() {
        if (watching()) spectatorView = spectatorView.next();
        else view = view.next();
    }

    boolean automaticView() {
        return mode() != ArenaCamera.Mode.FREE && inArena() && world == mc.theWorld
            && mc.renderViewEntity == mc.thePlayer && !mc.thePlayer.isDead && !mc.thePlayer.isPlayerSleeping()
            && !left.isDead && !right.isDead;
    }

    @SubscribeEvent
    public void stage(RenderWorldLastEvent event) {
        if (!automaticView()) return;
        if (camera == null) camera = new ArenaCamera();
        camera.frame(mc, left, right, mode(), event.partialTicks);
        renderer.broadcast(camera, left, right, event.partialTicks);
    }

    private boolean focused() {
        return focusedView && inArena() && mc.currentScreen == null && !mc.gameSettings.hideGUI;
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
        if (!quiet || ownsMatch()) BattleHud.draw(event.resolution, left, right, event.partialTicks, false);
    }
}
