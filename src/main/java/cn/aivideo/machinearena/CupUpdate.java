package cn.aivideo.machinearena;

import net.minecraft.entity.player.EntityPlayerMP;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** The owner receives a bracket only on a start, result or cancellation. No client supplies results. */
public final class CupUpdate implements IMessage {
    private static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("machinearena");
    private Tournament cup;
    private int[] snapshot;

    static void register() {
        CHANNEL.registerMessage(Handler.class, CupUpdate.class, 0, Side.CLIENT);
    }

    static void send(EntityPlayerMP owner, Tournament cup) {
        CupUpdate message = new CupUpdate();
        message.snapshot = cup == null ? new int[0] : cup.snapshot();
        CHANNEL.sendTo(message, owner);
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        for (int value : snapshot) buffer.writeInt(value);
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        int bytes = buffer.readableBytes();
        if (bytes == 0) return;
        if (bytes != 15 * 4 && bytes != 23 * 4) throw new IllegalArgumentException("Invalid bracket length");
        int[] values = new int[bytes / 4];
        for (int i = 0; i < values.length; i++) values[i] = buffer.readInt();
        cup = Tournament.restore(values);
    }

    public static final class Handler implements IMessageHandler<CupUpdate, IMessage> {
        @Override
        public IMessage onMessage(CupUpdate message, MessageContext context) {
            MachineArena.proxy.receiveCup(message.cup);
            return null;
        }
    }
}
