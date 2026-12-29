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

public final class ArenaCommand extends CommandBase {
    private static final String[] KEYS = Arrays.stream(Machine.ROSTER).map(machine -> machine.key).toArray(String[]::new);
    private final Map<UUID, Match> matches = new HashMap<>();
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
        return "/dq <" + String.join("|", KEYS) + "> <对手> [种子]  /dq random  /dq stop";
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (args.length == 1) {
            String[] commands = Arrays.copyOf(KEYS, KEYS.length + 2);
            commands[KEYS.length] = "random";
            commands[KEYS.length + 1] = "stop";
            return getListOfStringsMatchingLastWord(args, commands);
        }
        if (args.length == 2) return getListOfStringsMatchingLastWord(args, KEYS);
        return null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        UUID id = player.getUniqueID();
        Match current = matches.get(id);
        if (args.length == 1 && args[0].equalsIgnoreCase("stop")) {
            if (current == null) throw new CommandException("你还没有开赛。");
            current.remove();
            matches.remove(id);
            sender.addChatMessage(new ChatComponentText("本场已结束。"));
            return;
        }

        Machine left, right;
        if (args.length == 1 && args[0].equalsIgnoreCase("random")) {
            Machine[] roster = Machine.ROSTER;
            int first = random.nextInt(roster.length);
            left = roster[first];
            right = roster[(first + 1 + random.nextInt(roster.length - 1)) % roster.length];
        } else {
            if (args.length < 2 || args.length > 3) throw new WrongUsageException(getCommandUsage(sender));
            left = Machine.byName(args[0]);
            right = Machine.byName(args[1]);
            if (left == null || right == null) throw new WrongUsageException(getCommandUsage(sender));
        }

        if (current != null && current.duel.endedAt < 0) {
            throw new CommandException("上一场还在打。输入 /dq stop 可提前结束。");
        }
        int seed = args.length == 3 ? parseInt(sender, args[2]) : random.nextInt(1000000);
        Match match = new Match(player, left, right, seed);
        match.spawn();
        if (current != null) current.remove();
        matches.put(id, match);
        player.addChatMessage(new ChatComponentText("§7本场种子 " + seed + "   §f/dq stop §7结束对战"));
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
            } else {
                match.tick();
            }
        }
    }

    void close() {
        for (Match match : matches.values()) match.remove();
        matches.clear();
    }

    private static final class Match {
        final World world;
        final EntityPlayerMP owner;
        final Duel duel;
        final MachineEntity left, right;
        final double x, z;
        final int y;

        Match(EntityPlayerMP player, Machine a, Machine b, int seed) {
            this.owner = player;
            this.world = player.worldObj;
            this.duel = new Duel(a, b, seed);
            float view = MathHelper.wrapAngleTo180_float(player.rotationYaw);
            double yaw = Math.toRadians(view);
            double distance = duel.radius + 5;
            x = Math.round((player.posX - distance * Math.sin(yaw)) * 32) / 32.0;
            z = Math.round((player.posZ + distance * Math.cos(yaw)) * 32) / 32.0;
            y = findFloor(a, b);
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
            return owner.isDead || owner.worldObj != world || !world.playerEntities.contains(owner)
                || owner.getDistanceSq(x, y, z) > 96 * 96
                || left.isDead || right.isDead || !left.addedToChunk || !right.addedToChunk
                || (duel.endedAt >= 0 && duel.tick - duel.endedAt >= Duel.AFTERMATH);
        }

        void tick() {
            boolean inProgress = duel.endedAt < 0;
            duel.step();
            updatePositions();
            if (inProgress && duel.endedAt >= 0) {
                String verdict = duel.left.result == Duel.DRAW ? "平局"
                    : duel.left.result == Duel.WIN ? "§6金方 " + duel.left.kind.title + " 获胜"
                    : "§b蓝方 " + duel.right.kind.title + " 获胜";
                owner.addChatMessage(new ChatComponentText(verdict + "  §7/dq 再选一场"));
            }
        }

        private void updatePositions() {
            left.sync(duel, duel.left);
            right.sync(duel, duel.right);
        }

        void remove() {
            left.setDead();
            right.setDead();
        }
    }
}
