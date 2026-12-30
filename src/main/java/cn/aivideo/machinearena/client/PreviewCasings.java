package cn.aivideo.machinearena.client;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.apache.logging.log4j.LogManager;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureWalker;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;

import blockrenderer6343.client.world.TrackedDummyWorld;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.StructureProfile;
import gregtech.api.casing.Casings;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatch;

/** Read the original StructureLib element at each occupied coordinate. The actual machine
 * remains entirely in the NEI preview world. A required hatch has no casing fallback. */
final class PreviewCasings {
    private final StructureProfile profile;
    private final Map<IStructureElement<?>, Character> markers = new IdentityHashMap<>();
    private int replaced, kept;

    private PreviewCasings(StructureProfile profile) {
        this.profile = profile;
    }

    static void apply(TrackedDummyWorld world, Machine machine) {
        IGregTechTileEntity base = (IGregTechTileEntity) world.getTileEntity(0, 64, 0);
        if (base == null || base.getMetaTileID() != machine.controller) {
            throw new IllegalStateException("预览主控不符 " + machine.key);
        }
        MTEEnhancedMultiBlockBase<?> controller = (MTEEnhancedMultiBlockBase<?>) base.getMetaTileEntity();
        StructureProfile profile = machine.structure;
        PreviewCasings walk = new PreviewCasings(profile);
        walk.inspect(world, controller);
        int remaining = 0;
        for (TileEntity tile : world.tileMap.values()) if (isHatch(tile)) remaining++;
        if (remaining != walk.kept) throw new IllegalStateException("结构定义之外的舱位 " + machine.key);
        LogManager.getLogger("machinearena").info("{} casings={} required={}", machine.key, walk.replaced, walk.kept);
    }

    private void inspect(TrackedDummyWorld world, MTEEnhancedMultiBlockBase<?> controller) {
        StructureDefinition<?> definition = (StructureDefinition<?>) controller.getStructureDefinition();
        definition.getElements().forEach((marker, element) -> {
            if (profile.casing(marker) != null || profile.required(marker)) {
                if (markers.put(element, marker) != null) throw new IllegalStateException("重复的舱位定义 " + marker);
            }
        });
        definition.iterate("main", world, controller.getExtendedFacing(), 0, 64, 0,
            profile.offsetX, profile.offsetY, profile.offsetZ, IStructureWalker.ignoreBlockUnloaded(this::visit));
    }

    private static boolean isHatch(TileEntity tile) {
        return tile instanceof IGregTechTileEntity && ((IGregTechTileEntity) tile).getMetaTileEntity() instanceof MTEHatch;
    }

    private boolean visit(IStructureElement<?> element, World world, int x, int y, int z, int a, int b, int c) {
        Character marker = markers.get(element);
        boolean hatch = isHatch(world.getTileEntity(x, y, z));
        if (marker != null && profile.required(marker)) {
            if (!hatch) throw new IllegalStateException("缺失固定舱位 " + marker + " " + a + "," + b + "," + c);
            kept++;
        } else if (hatch) {
            if (marker == null) throw new IllegalStateException("未核对的舱位 " + a + "," + b + "," + c);
            Casings casing = Casings.valueOf(profile.casing(marker));
            world.removeTileEntity(x, y, z);
            world.setBlock(x, y, z, casing.getBlock(), casing.meta, 2);
            if (world.getBlock(x, y, z) != casing.getBlock() || world.getBlockMetadata(x, y, z) != casing.meta) {
                throw new IllegalStateException("机壳替换失败 " + marker);
            }
            replaced++;
        }
        return true;
    }
}
