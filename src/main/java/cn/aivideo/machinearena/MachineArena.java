package cn.aivideo.machinearena;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.Mod.EventHandler;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppingEvent;
import cpw.mods.fml.common.registry.EntityRegistry;

@Mod(modid = "machinearena", name = "GTNH 机器斗蛐蛐", version = "2.2.0-preview.26", acceptedMinecraftVersions = "[1.7.10]",
     dependencies = "required-after:gregtech;required-after:structurelib;after:blockrenderer6343")
public final class MachineArena {
    @SidedProxy(clientSide = "cn.aivideo.machinearena.client.ArenaClient",
                serverSide = "cn.aivideo.machinearena.MachineArena$Common")
    public static Common proxy;
    private final ArenaCommand arena = new ArenaCommand();

    public static class Common {
        public void register() {}
        public void receiveCup(Tournament cup) {}
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        CupUpdate.register();
        EntityRegistry.registerModEntity(MachineEntity.class, "duelist", 0, this, 128, 1, false);
        proxy.register();
    }

    @EventHandler
    public void start(FMLServerStartingEvent event) {
        event.registerServerCommand(arena);
        FMLCommonHandler.instance().bus().register(arena);
    }

    @EventHandler
    public void stop(FMLServerStoppingEvent event) {
        FMLCommonHandler.instance().bus().unregister(arena);
        arena.close();
    }
}
