package cn.aivideo.machinearena.client;

import java.util.EnumMap;
import java.util.EnumSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.Vec3;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.joml.Vector3f;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;

import blockrenderer6343.client.renderer.ImmediateWorldSceneRenderer;
import blockrenderer6343.client.utils.BRUtil;
import blockrenderer6343.client.utils.ConstructableData;
import blockrenderer6343.client.world.TrackedDummyWorld;
import blockrenderer6343.integration.gregtech.GTGuiMultiblockHandler;
import cn.aivideo.machinearena.Machine;
import gregtech.GTMod;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.threads.RunnableUpdateManager;
import gregtech.common.tileentities.machines.multi.MTEIndustrialCuttingMachine;
import gregtech.common.tileentities.machines.multi.MTEIndustrialCentrifuge;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Only client-side preview worlds hold blocks. Never place a controller in the player's world. */
final class MachineModel {
    private static final EnumMap<Machine, MachineModel> MODELS = new EnumMap<>(Machine.class);
    private static final EnumSet<Machine> FAILED = EnumSet.noneOf(Machine.class);

    private final ImmediateWorldSceneRenderer scene;
    final MachineShell shell;
    private final IGregTechTileEntity controller;
    private final MTEIndustrialCuttingMachine cutter;
    private final double centerX, floorY, centerZ;
    private long lastBladeUpdate = Long.MIN_VALUE;

    static MachineModel get(Machine machine) {
        if (FAILED.contains(machine)) return null;
        try {
            return MODELS.computeIfAbsent(machine, MachineModel::new);
        } catch (RuntimeException | LinkageError error) {
            FAILED.add(machine);
            LogManager.getLogger("machinearena").error("Could not construct " + machine.key, error);
            Minecraft.getMinecraft().thePlayer.addChatMessage(new ChatComponentText(
                "§c" + machine.title + " 构建失败。请检查 GTNH 2.9.3 与 BlockRenderer6343。"));
            return null;
        }
    }

    static void clear() {
        MODELS.clear();
        FAILED.clear();
    }

    private MachineModel(Machine machine) {
        scene = new Preview().build(machine);
        TrackedDummyWorld world = scene.world;
        Vector3f size = world.getSize();
        Vector3f min = world.getMinPos();
        centerX = min.x + size.x / 2.0;
        floorY = min.y;
        centerZ = min.z + size.z / 2.0;
        controller = (IGregTechTileEntity) world.getTileEntity(0, 64, 0);
        if (controller == null || controller.getMetaTileID() != machine.controller
                || controller.getFrontFacing() != ForgeDirection.SOUTH
                || -min.x != machine.structure.offsetX || 64 - min.y != machine.height - 1 - machine.structure.offsetY
                || -min.z != machine.depth - 1 - machine.structure.offsetZ
                || size.x != machine.width || size.y != machine.height || size.z != machine.depth
                || world.blockMap.size() != machine.blocks) {
            throw new IllegalStateException(machine.title + " 的主控或结构不匹配，实测 "
                + size.x + " × " + size.y + " × " + size.z + "，" + world.blockMap.size() + " 格");
        }
        // Construction uses GT's server-side placement. From here on only tick the client animation.
        world.isRemote = true;
        updateOverlay();
        if (controller.getMetaTileEntity() instanceof MTEIndustrialCuttingMachine) {
            cutter = (MTEIndustrialCuttingMachine) controller.getMetaTileEntity();
            installBlade(cutter);
        } else {
            cutter = null;
        }
        scene.setRenderAllBlocks();
        shell = new MachineShell(machine, scene, centerX, floorY, centerZ);
    }

    // The cutting machine's window shows the actual GT blade, rendered by its own TESR.
    private static void installBlade(MTEIndustrialCuttingMachine machine) {
        machine.mInventory[machine.getControllerSlotIndex()] = ItemList.T1Sawblade.get(1);
        machine.mMachine = true;
        ByteBuf data = Unpooled.buffer();
        try {
            machine.writeToStream(data);
            machine.readFromStream(data);
        } finally {
            data.release();
        }
    }

    private void updateOverlay() {
        if (controller.getMetaTileEntity() instanceof MTEIndustrialCentrifuge) {
            controller.getMetaTileEntity().onTextureUpdate();
        }
    }

    void draw(boolean active, float partialTick) {
        draw(active, partialTick, -1, null);
    }

    void ram(Vec3 foot, double angle, double scale) {
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GL11.glTranslated(foot.xCoord, foot.yCoord, foot.zCoord);
            GL11.glRotated(-Math.toDegrees(angle), 0, 1, 0);
            GL11.glScaled(scale, scale, scale);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            GL11.glColor4f(1, 1, 1, 1);
            Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            shell.ram(scene);
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    void debris(Vec3 site, double age, boolean heavy) {
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glTranslated(site.xCoord - centerX, site.yCoord - floorY, site.zCoord - centerZ);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            shell.debris(scene, age, false, heavy, centerX, floorY, centerZ);
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    void draw(boolean active, float partialTick, double breakup, Mechanism motor) {
        if (controller.isActive() != active) {
            controller.setActive(active);
            updateOverlay();
        }
        if (cutter != null) {
            long tick = Minecraft.getMinecraft().theWorld.getTotalWorldTime();
            if (tick != lastBladeUpdate) {
                cutter.onPostTick(controller, tick);
                lastBladeUpdate = tick;
            }
        }
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_TEXTURE_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_POLYGON_BIT);
        try {
            GL11.glTranslated(-centerX, -floorY, -centerZ);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(true);
            GL11.glColor4f(1, 1, 1, 1);
            // BlockRenderer draws the two passes in one batch. Draw the blade first so the
            // translucent window blends over it instead of hiding it in the depth buffer.
            if (cutter != null && breakup < 0) {
                cutter.renderTESR(0, 64, 0, motor == null ? partialTick : motor.sawTime(partialTick));
            }
            Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            if (breakup >= 0) {
                shell.breakApart(scene, breakup, centerX, floorY, centerZ);
                shell.debris(scene, breakup, true, false, centerX, floorY, centerZ);
            } else if (motor != null) {
                shell.running(scene, motor, centerX, floorY, centerZ);
            } else {
                scene.renderBlocks(Tessellator.instance, scene.renderedBlocks, false);
            }
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    /** Use the installed NEI integration's own controller placement, channels and survival builder. */
    private static final class Preview extends GTGuiMultiblockHandler {
        ImmediateWorldSceneRenderer build(Machine machine) {
            renderer = new ImmediateWorldSceneRenderer(new TrackedDummyWorld());
            stackForm = new ItemStack(GregTechAPI.sBlockMachines, 1, machine.controller);
            constructableData = new ConstructableData();
            trigger = DEFAULT_TRIGGER.copy();
            EntityPlayer player = BRUtil.FAKE_PLAYER;
            World previous = player.worldObj;
            RunnableUpdateManager updates = GTMod.proxy.getRunnableUpdateManager();
            boolean enabled = updates.isCurrentThreadEnabled();
            try {
                player.setWorld(renderer.world);
                placeMultiblock();
                PreviewCasings.apply(renderer.world, machine);
                return renderer;
            } finally {
                updates.setCurrentThreadEnabled(enabled);
                player.setWorld(previous);
            }
        }
    }
}
