package cn.aivideo.machinearena;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;

public final class ArenaCommand extends CommandBase {
    private static final String[] KEYS = keys(Rules.TACTICAL);
    private static final String[] CLASSICS = keys(Rules.CLASSIC);

    private static String[] keys(Rules rules) {
        return Arrays.stream(rules.roster()).map(machine -> machine.key).toArray(String[]::new);
    }
    private final Map<UUID, Match> matches = new HashMap<>();
    private final Map<UUID, Tournament> cups = new HashMap<>();
    private final Random random = new Random();

    @Override public String getCommandName() { return "dq"; }
    @Override public int getRequiredPermissionLevel() { return 2; }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        MinecraftServer server = MinecraftServer.getServer();
        return (server.isSinglePlayer() && sender.getCommandSenderName().equals(server.getServerOwner()))
            || super.canCommandSenderUseCommand(sender);
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/dq [rework|classic] [film] <机器> <对手> [种子]   /dq rework <b|d> <机器> <对手> [种子]   /dq [rework|classic] cup <4|8> [种子]   /dq next  /dq stop";
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        Rules rules = args.length == 0 ? Rules.TACTICAL : Rules.fromPrefix(args[0]);
        boolean classic = rules == Rules.CLASSIC;
        int begin = rules == Rules.TACTICAL ? 0 : 1;
        String[] roster = classic ? CLASSICS : KEYS;
        if (args.length == begin + 1) {
            String[] entries = rules == Rules.REWORK ? new String[] { "random", "film", "cup", "scout", "b", "d" }
                : classic ? new String[] { "random", "film", "cup", "scout" }
                : new String[] { "random", "rework", "classic", "film", "cup", "scout", "next", "bracket", "stop" };
            String[] options = Arrays.copyOf(roster, roster.length + entries.length);
            System.arraycopy(entries, 0, options, roster.length, entries.length);
            return getListOfStringsMatchingLastWord(args, options);
        }
        if (args.length <= begin) return null;
        if (args[begin].equalsIgnoreCase("cup") && args.length == begin + 2) {
            return getListOfStringsMatchingLastWord(args, classic ? new String[] { "4" } : new String[] { "4", "8" });
        }
        if (args[begin].equalsIgnoreCase("film") || args[begin].equalsIgnoreCase("scout")
                || rules == Rules.REWORK && course(args[begin]) != null) begin++;
        if (args.length == begin + 1 || args.length == begin + 2) return getListOfStringsMatchingLastWord(args, roster);
        return null;
    }

    private static TrialCourse.Mode course(String key) {
        if ("b".equalsIgnoreCase(key)) return TrialCourse.Mode.BOUNCE;
        if ("d".equalsIgnoreCase(key)) return TrialCourse.Mode.EXCHANGE;
        return null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        UUID id = player.getUniqueID();
        Match current = matches.get(id);
        Tournament cup = cups.get(id);
        if (args.length > 0 && args[0].equalsIgnoreCase("lab")) {
            if (!Boolean.getBoolean("machinearena.lab")
                || !net.minecraft.server.MinecraftServer.getServer().isSinglePlayer()
                || !player.getCommandSenderName().equals(MinecraftServer.getServer().getServerOwner())) {
                throw new CommandException("仅限本地开发实例的管理员");
            }
            if (cup != null || (current != null && current.lab == null)) {
                throw new CommandException("请先结束当前对战");
            }
            try {
                ArenaLab lab;
                if (args.length > 1 && "new".equals(args[1])) {
                    lab = ArenaLab.open(args);
                } else {
                    ArenaLab.require(current != null, "先用 /dq lab new hammer laser 467");
                    lab = current.lab.command(args);
                }
                if (current == null || current.lab != lab) {
                    Match next = new Match(player, lab.gold, lab.blue, lab.seed, Rules.REWORK, false, null, lab.mode, lab);
                    next.spawn();
                    LabTuning.bind(next.left.getEntityId(), lab.profiles[0]);
                    LabTuning.bind(next.right.getEntityId(), lab.profiles[1]);
                    matches.put(id, next);
                    if (current != null) current.remove();
                } else {
                    current.updatePositions();
                }
                System.out.println("[ArenaLab] " + String.join(" ", args) + " " + lab.status());
                say(player, lab.status());
            } catch (IllegalArgumentException ex) {
                System.out.println("[ArenaLab] invalid " + ex.getMessage());
                throw new CommandException(ex.getMessage());
            }
            return;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("stop")) {
            if (current == null && cup == null) throw new CommandException("你还没有开赛。");
            clear(player);
            say(player, cup == null ? "本场已结束。" : "已退出淘汰赛。");
            return;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("bracket")) {
            if (cup == null) throw new CommandException("还没有赛程。在 /dq 的赛事录制页开启淘汰赛。");
            CupUpdate.send(player, cup);
            say(player, cup.label() + "  §7赛事种子 " + cup.seed + "   /dq 查看赛程");
            return;
        }
        if (current != null && current.duel.endedAt < 0) {
            throw new CommandException("上一场还在打。输入 /dq stop 可提前结束。");
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("next")) {
            if (cup == null || cup.winner() != null) throw new CommandException("没有待打的场次。");
            startCup(player, cup);
            return;
        }
        if (cup != null && cup.winner() == null) {
            throw new CommandException("淘汰赛进行中。输入 /dq next 继续，或用 /dq stop 退出。");
        }

        Rules rules = args.length == 0 ? Rules.TACTICAL : Rules.fromPrefix(args[0]);
        if (rules != Rules.TACTICAL) {
            args = Arrays.copyOfRange(args, 1, args.length);
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("cup")) {
            if (args.length < 2 || args.length > 3) throw new WrongUsageException(getCommandUsage(player));
            int size = parseInt(player, args[1]);
            if (size != 4 && size != 8 || size > rules.roster().length) {
                throw new CommandException(rules == Rules.CLASSIC ? "经典规则只支持四机赛。" : "参赛数可选 4 或 8。");
            }
            int draw = args.length == 3 ? parseInt(player, args[2]) : random.nextInt(1000000);
            startCup(player, new Tournament(rules, size, draw));
            return;
        }
        boolean film = args.length > 0 && args[0].equalsIgnoreCase("film");
        TrialCourse.Mode trial = rules == Rules.REWORK && args.length > 0 ? course(args[0]) : null;
        if (film || trial != null) args = Arrays.copyOfRange(args, 1, args.length);
        Machine left, right;
        if (trial == null && args.length == 1 && args[0].equalsIgnoreCase("random")) {
            Machine[] roster = rules.roster();
            int first = random.nextInt(roster.length);
            left = roster[first];
            right = roster[(first + 1 + random.nextInt(roster.length - 1)) % roster.length];
        } else {
            if (args.length < 2 || args.length > 3) throw new WrongUsageException(getCommandUsage(sender));
            left = Machine.byName(args[0]);
            right = Machine.byName(args[1]);
            if (left == null || right == null) throw new WrongUsageException(getCommandUsage(sender));
            if (!rules.accepts(left) || !rules.accepts(right)) {
                throw new CommandException("经典规则可选 " + String.join("、", CLASSICS));
            }
        }
        int seed = args.length == 3 ? parseInt(sender, args[2]) : random.nextInt(1000000);
        if (trial != null && !TrialCourse.supports(left, right)) {
            throw new CommandException("B/D 走位试验支持锤与激光机、切割机与电弧炉。");
        }
        start(player, left, right, seed, rules, film, null, trial);
    }

    private void startCup(EntityPlayerMP player, Tournament cup) {
        start(player, cup.gold(), cup.blue(), cup.matchSeed(), cup.rules, true, cup, null);
    }

    private void start(EntityPlayerMP player, Machine a, Machine b, int seed, Rules rules, boolean film, Tournament cup,
                       TrialCourse.Mode trial) {
        UUID id = player.getUniqueID();
        Match match = new Match(player, a, b, seed, rules, film, cup, trial, null);
        match.spawn();
        // Commit only after both entities exist. A blocked floor can be retried with /dq next.
        Match previous = matches.put(id, match);
        if (previous != null) previous.remove();
        if (cup != null) {
            cup.start();
            cups.put(id, cup);
            CupUpdate.send(player, cup);
            say(player, "§6" + cup.label() + "    §7赛事种子 " + cup.seed);
        } else if (cups.remove(id) != null) {
            CupUpdate.send(player, null);
        }
        String budget = match.plan == null ? "" : "   " + (match.plan.frames > FilmPlan.CEILING ? "§c超时 " : "§b录制 ")
            + FilmPlan.seconds(match.plan.frames) + " 秒";
        say(player, "§7" + rules.title + "   种子 " + seed + budget + "   §f/dq stop §7结束对战");
    }

    private static void say(EntityPlayerMP player, String text) {
        player.addChatMessage(new ChatComponentText(text));
    }

    private void clear(EntityPlayerMP player) {
        UUID id = player.getUniqueID();
        Match match = matches.remove(id);
        if (match != null) match.remove();
        if (cups.remove(id) != null) CupUpdate.send(player, null);
    }

    @SubscribeEvent
    public void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.player.getUniqueID();
        Match match = matches.remove(id);
        if (match != null) match.remove();
        cups.remove(id);
    }

    @SubscribeEvent
    public void changeWorld(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.player instanceof EntityPlayerMP) clear((EntityPlayerMP) event.player);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP) clear((EntityPlayerMP) event.player);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Iterator<Match> active = matches.values().iterator();
        while (active.hasNext()) {
            Match match = active.next();
            if (match.expired()) {
                match.remove();
                active.remove();
                if (match.cup != null && match.cup.playing()) {
                    cups.remove(match.owner.getUniqueID());
                    CupUpdate.send(match.owner, null);
                    say(match.owner, "场地已清理，淘汰赛已结束。");
                }
            } else {
                match.tick();
            }
        }
    }

    void close() {
        for (Match match : matches.values()) match.remove();
        matches.clear();
        cups.clear();
    }

    private static final class Match {
        final World world;
        final EntityPlayerMP owner;
        final Duel duel;
        final ArenaLab lab;
        final Tournament cup;
        final FilmPlan plan;
        int elapsed;
        final MachineEntity left, right;
        final double x, z;
        final int y;

        Match(EntityPlayerMP player, Machine a, Machine b, int seed, Rules rules, boolean film, Tournament cup,
                       TrialCourse.Mode trial, ArenaLab lab) {
            this.lab = lab;
            this.owner = player;
            this.world = player.worldObj;
            this.duel = lab == null ? new Duel(a, b, seed, rules, trial) : lab.duel;
            float view = MathHelper.wrapAngleTo180_float(player.rotationYaw);
            double yaw = Math.toRadians(view);
            double distance = duel.radius + 5;
            x = Math.round((player.posX - distance * Math.sin(yaw)) * 32) / 32.0;
            z = Math.round((player.posZ + distance * Math.cos(yaw)) * 32) / 32.0;
            y = findFloor(a, b);
            this.cup = cup;
            plan = film ? new FilmPlan(a, b, seed, rules) : null;
            left = new MachineEntity(world);
            right = new MachineEntity(world);
            left.configure(duel.left, right, player.getEntityId(), y, view, x, z, seed);
            right.configure(duel.right, left, player.getEntityId(), y, view, x, z, seed);
            updatePositions();
        }

        private int findFloor(Machine a, Machine b) {
            double r = duel.radius + 1;
            int minX = MathHelper.floor_double(x - r);
            int maxX = MathHelper.floor_double(x + r);
            int minZ = MathHelper.floor_double(z - r);
            int maxZ = MathHelper.floor_double(z + r);
            if (!world.checkChunksExist(minX, 0, minZ, maxX, 255, maxZ)) {
                throw new CommandException("前方区块还没加载完。靠近场地，或调高视距再试。");
            }
            int floor = Math.max(1, MathHelper.floor_double(owner.posY) - (owner.capabilities.isFlying ? 10 : 0));
            int height = Math.max(a.height, b.height) + 3;
            int ceiling = Math.min(world.getHeight() - height, MathHelper.floor_double(owner.posY) + 3);
            for (int i = minX; i <= maxX; i++) {
                for (int j = minZ; j <= maxZ; j++) {
                    if (Movement.square(i + 0.5 - x, j + 0.5 - z) > r * r) continue;
                    // The height map skips flowers, tall grass and other transparent blocks.
                    int top = world.getHeightValue(i, j);
                    while (top <= ceiling && !world.isAirBlock(i, top, j)) top++;
                    floor = Math.max(floor, top);
                }
            }
            if (floor > ceiling) throw new CommandException("前方有高处挡住赛场。请面向空地，或飞到开阔处再试。");
            return floor;
        }

        void spawn() {
            boolean spawned = false;
            try {
                spawned = world.spawnEntityInWorld(left) && world.spawnEntityInWorld(right);
                if (!spawned) throw new CommandException("生成机器失败，请换一片空地。");
            } finally {
                if (!spawned) remove();
            }
        }

        boolean expired() {
            return owner.isDead || owner.getHealth() <= 0 || owner.worldObj != world || !world.playerEntities.contains(owner)
                || owner.getDistanceSq(x, y, z) > 96 * 96
                || left.isDead || right.isDead || !left.addedToChunk || !right.addedToChunk
                || (duel.endedAt >= 0 && duel.tick - duel.endedAt >= (plan == null ? Duel.AFTERMATH : FilmPlan.OUTRO));
        }

        void tick() {
            boolean inProgress = duel.endedAt < 0;
            if (lab != null) {
                lab.advance();
            } else {
                int steps = plan == null ? 1 : plan.steps(elapsed++);
                for (int i = 0; i < steps; i++) duel.step();
            }
            updatePositions();
            if (inProgress && duel.endedAt >= 0) {
                String verdict = duel.left.result == Duel.DRAW ? "平局"
                    : duel.left.result == Duel.WIN ? "§6金方 " + duel.left.kind.title + " 获胜"
                    : "§b蓝方 " + duel.right.kind.title + " 获胜";
                if (cup == null) {
                    say(owner, verdict + "  §7/dq report 查看战报  ·  /dq 选机");
                } else {
                    cup.finish(duel.left.result);
                    CupUpdate.send(owner, cup);
                    String next = cup.winner() != null ? "§6" + cup.label()
                        : cup.draws() > 0 ? "§e换边加赛   /dq next" : "§b" + cup.label() + "   /dq next";
                    say(owner, verdict + "    " + next);
                }
            }
        }

        private void updatePositions() {
            int budget = plan == null ? 0 : plan.frames;
            MachineEntity.syncPair(left, right, duel, budget, elapsed);
        }

        void remove() {
            if (lab != null) {
                LabTuning.remove(left.getEntityId());
                LabTuning.remove(right.getEntityId());
            }
            left.setDead();
            right.setDead();
        }
    }
}
