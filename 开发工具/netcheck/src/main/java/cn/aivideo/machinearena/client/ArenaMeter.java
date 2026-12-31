package cn.aivideo.machinearena.client;

import cn.aivideo.machinearena.MachineEntity;
import cpw.mods.fml.common.*;
import cpw.mods.fml.common.event.*;
import cpw.mods.fml.common.eventhandler.*;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import java.io.*;
import static cn.aivideo.machinearena.MachineEntity.*;

@Mod(modid="arenameter",name="Local Arena Meter",version="1",acceptableRemoteVersions="*",dependencies="after:machinearena")
public class ArenaMeter {
    private static PrintWriter log;
    private long started;
    private int tick;
    static void mark(String s){System.out.println("[DuelQA] "+s);}
    @Mod.EventHandler public void init(FMLInitializationEvent event)throws Exception{
        if(!Boolean.getBoolean("duel.meter")) return;
        File f=new File(System.getProperty("duel.meter.file"));
        if (!f.createNewFile()) throw new IOException("File exists "+f);
        log=new PrintWriter(new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f),"UTF-8")));
        if(event.getSide().isClient()){
            log.println("time,us,actors,mode,tick,hpA,hpB,poseA,poseB,frame,budget,owner,usedMiB");
            FMLCommonHandler.instance().bus().register(new ViewMeter());
        }else{
            log.println("time,us,actors,players,tick,hpA,hpB,poseA,poseB,frame,budget,owner,usedMiB");
            FMLCommonHandler.instance().bus().register(this);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(()->log.close(),"Close meter"));
        mark("meter "+event.getSide());
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public void begin(TickEvent.ServerTickEvent e){
        if(e.phase==TickEvent.Phase.START) started=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void end(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||started==0)return;
        World w=MinecraftServer.getServer().worldServerForDimension(0);
        if(w==null)return;
        sample(w,started,w.playerEntities.size(),++tick);
    }
    static void sample(World w,long start,int mode,int iteration){
        long now=System.nanoTime();
        int n=0;
        MachineEntity a=null,b=null;
        for(Object o:w.loadedEntityList)if(o instanceof MachineEntity){
            MachineEntity m=(MachineEntity)o;
            if(m.isDead)continue;
            n++;
            if(m.value(SIDE)==1){a=m;b=m.rival();}
        }
        Runtime rt=Runtime.getRuntime();
        log.println(System.currentTimeMillis()+","+((now-start)/1000)+","+n+","+mode+","+
            (a==null||b==null?"-999,0,0,0,0,0,0,0":a.value(TIME)+","+a.value(HP)+","+b.value(HP)+","+a.value(POSE)+","+b.value(POSE)+","+a.filmElapsed()+","+a.filmLength()+","+a.value(OWNER))+
            ","+((rt.totalMemory()-rt.freeMemory())>>20));
        if(iteration%40==0)log.flush();
    }
}
