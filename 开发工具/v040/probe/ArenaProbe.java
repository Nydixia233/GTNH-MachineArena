package cn.aivideo.machinearena.client;

import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import net.minecraft.client.renderer.entity.RenderManager;
import blockrenderer6343.client.renderer.ImmediateWorldSceneRenderer;
import blockrenderer6343.client.world.TrackedDummyWorld;
import cpw.mods.fml.common.*;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.gui.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.*;
import net.minecraftforge.client.ClientCommandHandler;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL12;
import org.lwjgl.BufferUtils;
import java.nio.ByteBuffer;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.*;

@Mod(modid = "arprobe", name = "Arena QA", version = "1", acceptableRemoteVersions = "*")
public class ArenaProbe {
    private int frames, ticks, ready;
    private boolean loading, prepared, tested;
    private String pending;
    private GuiScreen rotating;
    private int startX, startY, travel, duration;
    private long started;
    private GameCapture video;
    // Kept optional so legacy probes still compile against compile-camera.jar.
    public interface MatchLog {
        void serverFrame(MinecraftServer server);
        void sample(Minecraft mc, int index, ArenaCamera camera);
        void finish();
    }
    private volatile MatchLog match;
    private static final class Frame {
        final byte[] bytes;
        int index;
        Frame(int size){bytes=new byte[size];}
    }

    private static final class GameCapture {
        final String name;
        final int width, height;
        final ByteBuffer pixels;
        final Process encoder;
        final BlockingQueue<Frame> free = new ArrayBlockingQueue<>(20);
        final BlockingQueue<Frame> output = new LinkedBlockingQueue<>();
        final Frame done=new Frame(0);
        final int[] gpu=new int[2];
        Frame pending;
        int buffer;
        long start;
        int last=-1, unique, written, longestGap, noBuffer, sameSlot;
        long lastNanos;
        volatile boolean stopped;

        GameCapture(File root, String name,int width,int height) throws IOException {
            if(!name.matches("[A-Za-z0-9_]+")) throw new IOException("bad filename");
            this.name=name;
            this.width=width;
            this.height=height;
            pixels=BufferUtils.createByteBuffer(width*height*4);
            for(int i=0;i<20;i++)free.add(new Frame(pixels.capacity()));
            File outputFile = new File(root,name+".mp4");
            if(outputFile.exists())throw new IOException("already recorded");
            for(int i=0;i<2;i++){
                gpu[i]=GL15.glGenBuffers();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,gpu[i]);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER,(long)pixels.capacity(),GL15.GL_STREAM_READ);
            }
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
            encoder=new ProcessBuilder(new File(root, "tools/ffmpeg-modern.exe").getCanonicalPath(),"-hide_banner","-loglevel","warning",
                "-n","-f","rawvideo","-pixel_format","bgra","-video_size",width+"x"+height,"-framerate","60",
                "-i","pipe:0","-vf","vflip,scale=in_range=full:out_range=tv:out_color_matrix=bt709,format=yuv420p",
                "-colorspace","bt709","-color_primaries","bt709","-color_trc","bt709",
                "-c:v","h264_nvenc","-preset","p4","-tune","hq","-rc","constqp","-qp","14",
                "-an","-movflags","+faststart",outputFile.getAbsolutePath())
                .redirectErrorStream(true).redirectOutput(new File(root,name+".log")).start();
            Thread worker=new Thread(this::stream,"QA video writer");
            worker.setDaemon(true);
            worker.start();
        }

        void stream(){
            try{
                try(OutputStream pipe=encoder.getOutputStream()){
                    Frame previous=null;
                    while(true){
                        Frame next=output.take();
                        if(next==done)break;
                        if(previous!=null){
                            while(written<next.index){pipe.write(previous.bytes);written++;}
                            free.add(previous);
                        }
                        pipe.write(next.bytes);written++;
                        previous=next;
                    }
                }
                int exit=encoder.waitFor();
                log("encoded "+name+" code="+exit+" frames="+written+" unique="+unique+" largestGap="+longestGap
                    +" last="+last+" noBuffer="+noBuffer+" sameSlot="+sameSlot);
            } catch(Exception failure){
                log("failure writing "+name+" "+failure);
            } finally {stopped=true;}
        }

        int frame(){
            long now=System.nanoTime();
            if(start==0){start=now;log("sync "+name+" "+soundBytes()+" start");}
            int index=(int)((now-start)*60L/1000000000L);
            if(stopped)return -1;
            if(index<=last){sameSlot++;return -1;}
            Frame space=free.poll();
            if(space==null){noBuffer++;return -1;}
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,gpu[buffer]);
            GL11.glReadPixels(0,0,width,height,GL12.GL_BGRA,GL11.GL_UNSIGNED_BYTE,0L);
            buffer=1-buffer;
            readPending();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
            if(index-last>1)log("video gap "+name+" "+last+"-"+index);
            longestGap=Math.max(longestGap,index-last);
            space.index=index;
            unique++;
            pending=space;
            last=index;
            lastNanos=now;
            return index;
        }
        void readPending(){
            if(pending==null)return;
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,gpu[buffer]);
            pixels.clear();
            GL15.glGetBufferSubData(GL21.GL_PIXEL_PACK_BUFFER,0,pixels);
            pixels.get(pending.bytes);
            output.add(pending);
            pending=null;
        }
        void finish(){
            log("sync "+name+" "+soundBytes()+" end "+last+" startNs="+start+" lastNs="+lastNanos+" sampleNs="+System.nanoTime());
            buffer=1-buffer;
            readPending();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
            for(int id:gpu)GL15.glDeleteBuffers(id);
            output.add(done);
        }
    }
    private int loggedTick=Integer.MIN_VALUE;
    private int observedTick=Integer.MIN_VALUE;

    private void state(Minecraft mc) {
        for(Object item:mc.theWorld.loadedEntityList){
            if(!(item instanceof MachineEntity))continue;
            MachineEntity a=(MachineEntity)item;
            MachineEntity b=a.rival();
            int now=a.value(6);
            if(now==observedTick||a.value(3)!=1||b==null)continue;
            observedTick=now;
            log("stateTick "+video.name+" "+now+" "+a.value(21)+" "+b.value(21)+" "+a.value(5)+" "+b.value(5)
                +" "+a.value(30)+" "+a.value(7)+" "+b.value(7)+" "+a.value(13)+" "+b.value(13)+" "+a.value(14)
                +" "+b.value(14)+" "+a.value(18));
        }
    }

    private Field arenaCamera;
    private ArenaCamera currentCamera() {
        try {
            if(arenaCamera==null){
                arenaCamera=ArenaClient.class.getDeclaredField("camera");
                arenaCamera.setAccessible(true);
            }
            return (ArenaCamera)arenaCamera.get(cn.aivideo.machinearena.MachineArena.proxy);
        } catch(ReflectiveOperationException err){ throw new IllegalStateException(err); }
    }

    private void markFight(Minecraft mc) {
        for(Object item:mc.theWorld.loadedEntityList){
            if(!(item instanceof cn.aivideo.machinearena.MachineEntity))continue;
            cn.aivideo.machinearena.MachineEntity actor=(cn.aivideo.machinearena.MachineEntity)item;
            int now=actor.value(6);
            if(now==loggedTick||actor.value(3)!=1||actor.rival()==null)continue;
            loggedTick=now;
            MachineEntity other=actor.rival();
            ArenaCamera cam=currentCamera();
            if(cam==null)return;
            log("track "+video.name+" "+video.last+" "+now+" "+actor.value(21)+" "+other.value(21)
                +" "+actor.value(5)+" "+other.value(5)+" "+actor.value(30)+" "+actor.value(7)+" "+other.value(7)
                +" "+cam.posX+" "+cam.posY+" "+cam.posZ+" "+cam.rotationYaw+" "+cam.rotationPitch
                +" "+actor.arenaX()+" "+actor.value(20)+" "+actor.arenaZ());
            for(MachineEntity ent: new MachineEntity[]{actor,other}){
                for(Projectile s:ent.shots()){
                    if(s.fired==now||s.finished==now) log("flight "+video.name+" "+video.last+" "+now+" "+ent.value(3)
                        +" "+s.fired+" "+s.part+" "+s.finished+" "+s.hit+" "+s.x+" "+s.z+" "+s.dx+" "+s.dz+" "+s.travel);
                }
            }
            if(now==actor.value(13)||now==actor.rival().value(13)||now==actor.value(18)||now%20==0){
                log("event "+video.name+" "+video.last+" tick="+now+" sound="+soundBytes()
                    +" hit="+actor.value(13)+"/"+actor.rival().value(13)
                    +" special="+actor.value(14)+"/"+actor.rival().value(14)
                    +" end="+actor.value(18));
            }
        }
    }

    private int scriptTick;
    private final Map<Integer,List<String>> script=new TreeMap<>();

    private void runScript(File commands) throws Exception {
        scriptTick=0;
        script.clear();
        for(String line:Files.readAllLines(commands.toPath(),StandardCharsets.UTF_8)){
            String[] parts=line.split(" ",2);
            if(parts.length==2)script.computeIfAbsent(Integer.valueOf(parts[0]),unused->new ArrayList<>()).add(parts[1]);
        }
        Files.delete(commands.toPath());
    }
    private final File root = new File("..");
    @Mod.EventHandler
    public void boot(FMLInitializationEvent event) {
        if (Boolean.getBoolean("machinearena.qa")) FMLCommonHandler.instance().bus().register(this);
    }

    static void log(String s) { System.out.println("[ArenaQA] " + s); }
    static long soundBytes() {
        return new File(System.getenv("ARENA_CAPTURE")).length();
    }
    private static void callScreen(GuiScreen gui, String normal, String srg, int x, int y, boolean dragging) throws Exception {
        Class<?>[] params=dragging?new Class<?>[]{int.class,int.class,int.class,long.class}
            :new Class<?>[]{int.class,int.class,int.class};
        Method method;
        try{method=GuiScreen.class.getDeclaredMethod(normal,params);}
        catch(NoSuchMethodException missing){method=GuiScreen.class.getDeclaredMethod(srg,params);}
        method.setAccessible(true);
        if(dragging)method.invoke(gui,x,y,0,100L);
        else method.invoke(gui,x,y,0);
    }
    private void fail(Throwable e) {
        log("failure " + e);
        e.printStackTrace();
        try (PrintWriter p = new PrintWriter(new File(root,"error.txt"), "UTF-8")) {e.printStackTrace(p);} catch (IOException ignored) {}
    }
    // Read the published pair before ArenaCommand advances or removes it.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void snapshot(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MatchLog active = match;
        if (active != null) active.serverFrame(MinecraftServer.getServer());
    }

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || prepared) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager().playerEntityList.isEmpty()) return;
        EntityPlayerMP player = (EntityPlayerMP) server.getConfigurationManager().playerEntityList.get(0);
        if (++ready < 25) return;
        prepared = true;
        World world = player.worldObj;
        world.getGameRules().setOrCreateGameRule("doDaylightCycle","false");
        world.getGameRules().setOrCreateGameRule("doMobSpawning","false");
        world.setWorldTime(3800L);
        world.getWorldInfo().setRaining(false);
        world.getWorldInfo().setThundering(false);
        int h = world.getHeightValue(0,0);
        player.capabilities.allowFlying=true;
        player.capabilities.isFlying=true;
        player.sendPlayerAbilities();
        player.playerNetServerHandler.setPlayerLocation(0.5,h+7,0.5,0,13);
        log("world height=" + h + " creative=" + player.capabilities.isCreativeMode);
    }

    private void dump() throws Exception {
        Field field = MachineModel.class.getDeclaredField("scene");
        field.setAccessible(true);
        try(PrintWriter out = new PrintWriter(new File(root,"models.tsv"),"UTF-8")) {
            for(Machine kind:Machine.ROSTER) {
                try {
                    MachineModel model = MachineModel.get(kind);
                    TrackedDummyWorld stage = ((ImmediateWorldSceneRenderer)field.get(model)).world;
                    World w = stage;
                    int nx=(int)stage.getMinPos().x, ny=(int)stage.getMinPos().y, nz=(int)stage.getMinPos().z;
                    log(kind + " count=" + stage.blockMap.size() + " origin=" + nx + "," + ny + "," + nz);
                    for(int x=0;x<kind.width;x++) for(int y=0;y<kind.height;y++) for(int z=0;z<kind.depth;z++){
                        Block block=w.getBlock(nx+x,ny+y,nz+z);
                        if(block==net.minecraft.init.Blocks.air)continue;
                        Object tile = w.getTileEntity(nx+x,ny+y,nz+z);
                        String info = tile==null?"-":tile.getClass().getSimpleName();
                        if(tile instanceof gregtech.api.interfaces.tileentity.IGregTechTileEntity){
                            gregtech.api.interfaces.tileentity.IGregTechTileEntity m=(gregtech.api.interfaces.tileentity.IGregTechTileEntity)tile;
                            info=m.getMetaTileID()+"@"+m.getFrontFacing();
                            if(m.getMetaTileID()==15540){
                                Object saw=m.getMetaTileEntity();
                                String values="remote="+w.isRemote;
                                for(String name:new String[]{"renderSawbladeTier","activeTicks","bladeRotation","stopAllRendering","mMachine"}){
                                    Field attr=null;
                                    for(Class<?> c=saw.getClass();c!=null;c=c.getSuperclass()){
                                        try{ attr=c.getDeclaredField(name);break; } catch(NoSuchFieldException ignored){}
                                    }
                                    if(attr!=null){attr.setAccessible(true);values+=" "+name+"="+attr.get(saw);}
                                }
                                log("cutter "+values);
                            }
                        }
                        out.println(kind.key+"\t"+x+"\t"+y+"\t"+z+"\t"+Block.blockRegistry.getNameForObject(block)+"\t"+w.getBlockMetadata(nx+x,ny+y,nz+z)+"\t"+info);
                    }
                } catch(Throwable t) { fail(t); }
            }
        }
        log("data ok");
    }

    @SubscribeEvent public void client(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        Minecraft mc=Minecraft.getMinecraft();
        try {
            if (!loading && ++ticks>40 && mc.theWorld==null) {
                loading=true;
                WorldSettings cfg = new WorldSettings(36491L,WorldSettings.GameType.CREATIVE,false,false,WorldType.FLAT);
                cfg.func_82750_a("2;7,2x3,2;1;").enableCommands();
                log("loading flat test world");
                mc.launchIntegratedServer("ArenaProbe","ArenaProbe",cfg);
                return;
            }
            if (mc.theWorld==null || mc.thePlayer==null || !prepared || ++ticks<100) return;
            if(!tested){
                tested=true;
                mc.displayGuiScreen(null);
                log("ready");
                return;
            }
            if(match!=null)match.sample(mc,-1,null);
            else if(video!=null)state(mc);
            File request = new File(root,"request.txt");
            File scriptFile=new File(root,"script.txt");
            if(scriptFile.isFile())runScript(scriptFile);
            List<String> jobs=new ArrayList<>();
            List<String> scheduled=script.remove(++scriptTick);
            if(scheduled!=null)jobs.addAll(scheduled);
            if(request.isFile()) {
                jobs.addAll(Files.readAllLines(request.toPath(),StandardCharsets.UTF_8));
                Files.delete(request.toPath());
            }
            if(!jobs.isEmpty()){
                for(String cmd:jobs){
                    log("do " + cmd);
                    if(cmd.equals("quit")){mc.shutdown();return;}
                    if(cmd.equals("sound")){
                        if(soundBytes()<4096)throw new IOException("Missing QA audio wave");
                        mc.gameSettings.setSoundLevel(SoundCategory.MUSIC,0);
                        mc.gameSettings.setSoundLevel(SoundCategory.RECORDS,0);
                        mc.gameSettings.setSoundLevel(SoundCategory.AMBIENT,0);
                        mc.gameSettings.setSoundLevel(SoundCategory.WEATHER,0);
                        mc.gameSettings.setSoundLevel(SoundCategory.MASTER,0.84f);
                        log("effects active "+soundBytes());
                        continue;
                    }
                    if(cmd.equals("mute")){mc.gameSettings.setSoundLevel(SoundCategory.MASTER,0);continue;}
                    if(cmd.startsWith("limit ")){mc.gameSettings.limitFramerate=Integer.parseInt(cmd.substring(6));continue;}
                    if(cmd.startsWith("record ")||cmd.startsWith("record22 ")){
                        if(video!=null)throw new IOException("recording busy");
                        String name=cmd.substring(cmd.indexOf(' ')+1);
                        MatchLog next=null;
                        if(cmd.startsWith("record22 ")){
                            next=Class.forName("cn.aivideo.machinearena.client.MatchTrace").asSubclass(MatchLog.class)
                                .getConstructor(String.class).newInstance(name);
                        }
                        loggedTick=observedTick=Integer.MIN_VALUE;
                        video=new GameCapture(root,name,mc.displayWidth,mc.displayHeight);
                        match=next;
                        continue;
                    }
                    if(cmd.equals("endvideo")){
                        if(video!=null)video.finish();
                        if(match!=null)match.finish();
                        video=null;
                        match=null;
                        continue;
                    }
                    if(cmd.equals("close")){mc.displayGuiScreen(null); continue;}
                    if(cmd.equals("list")){int count=0; for(Object item:mc.theWorld.loadedEntityList) {
                        Entity e=(Entity)item; if(e instanceof cn.aivideo.machinearena.MachineEntity) {
                            count++;
                            cn.aivideo.machinearena.MachineEntity actor=(cn.aivideo.machinearena.MachineEntity)e;
                            log(actor.toString()+" hp="+actor.value(5)+" tick="+actor.value(6)+" cast="+actor.value(8)+" result="+actor.value(17)+" end="+actor.value(18)+" yaw="+e.rotationYaw);
                            cn.aivideo.machinearena.MachineEntity other=actor.rival();
                            if(actor.value(3)==1 && other!=null){
                                Entity opposite=other;
                                double dx=opposite.posX-e.posX,dz=opposite.posZ-e.posZ,dist=Math.hypot(dx,dz);
                                double yaw=Math.toRadians(e.rotationYaw),opp=Math.toRadians(opposite.rotationYaw);
                                double gap=dist-0.5*(actor.kind().depth+other.kind().depth);
                                log(String.format(java.util.Locale.ROOT,"axis %s/%s tick=%d yaw=%.5f/%.5f opposite=%.8f toward=%.8f/%.8f gap=%.4f cross=%.5f",
                                    actor.kind().key,other.kind().key,actor.value(6),e.rotationYaw,opposite.rotationYaw,Math.cos(yaw-opp),
                                    (dz*Math.cos(yaw)-dx*Math.sin(yaw))/dist,(dx*Math.sin(opp)-dz*Math.cos(opp))/dist,
                                    gap,dx*Math.cos(yaw)+dz*Math.sin(yaw)));
                            }
                        }
                    }log("entities="+count);continue;}
                    if(cmd.startsWith("third ")){mc.gameSettings.thirdPersonView=Integer.parseInt(cmd.substring(6));continue;}
                    if(cmd.equals("view")){
                        log("view restored="+(mc.renderViewEntity==mc.thePlayer)+" third="+mc.gameSettings.thirdPersonView+" hand="+mc.gameSettings.hideGUI+" player="+mc.thePlayer+" cameraPitch="+RenderManager.instance.playerViewX);
                        continue;
                    }
                    if(cmd.startsWith("slot ")){mc.thePlayer.inventory.currentItem=Integer.parseInt(cmd.substring(5));continue;}
                    if(cmd.startsWith("fov ")){mc.gameSettings.fovSetting=Float.parseFloat(cmd.substring(4));continue;}
                    if(cmd.equals("state")){
                        log("screen="+mc.currentScreen+" pos="+mc.thePlayer+" yaw="+mc.thePlayer.rotationYaw+" pitch="+mc.thePlayer.rotationPitch+" flying="+mc.thePlayer.capabilities.isFlying+" paused="+mc.isGamePaused()+" FPS="+mc.debug);
                        continue;
                    }
                    if(cmd.equals("dump")){dump();continue;}
                    if(cmd.startsWith("glide ")){
                        String[] parts=cmd.split(" ");
                        rotating=mc.currentScreen;
                        startX=Integer.parseInt(parts[1]);
                        startY=Integer.parseInt(parts[2]);
                        travel=Integer.parseInt(parts[3]);
                        duration=Integer.parseInt(parts[4]);
                        started=System.nanoTime();
                        callScreen(rotating,"mouseClicked","func_73864_a",startX,startY,false);
                        continue;
                    }
                    if(cmd.startsWith("drag ")||cmd.startsWith("press ")){
                        String[] parts=cmd.split(" ");
                        GuiScreen gui=mc.currentScreen;
                        int x=Integer.parseInt(parts[1]),y=Integer.parseInt(parts[2]);
                        callScreen(gui,"mouseClicked","func_73864_a",x,y,false);
                        if(parts.length==4){
                            x+=Integer.parseInt(parts[3]);
                            callScreen(gui,"mouseClickMove","func_146273_a",x,y,true);
                        }
                        if(mc.currentScreen==gui)callScreen(gui,"mouseMovedOrUp","func_146286_b",x,y,false);
                        continue;
                    }
                    if(cmd.startsWith("size ")){
                        String[] parts=cmd.split(" ");
                        Method resize;
                        try{resize=Minecraft.class.getDeclaredMethod("resize",int.class,int.class);}
                        catch(NoSuchMethodException missing){resize=Minecraft.class.getDeclaredMethod("func_71370_a",int.class,int.class);}
                        resize.setAccessible(true);
                        resize.invoke(mc,Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));
                        continue;
                    }
                    if(cmd.startsWith("photo ")){pending=cmd.substring(6);continue;}
                    if(cmd.startsWith("clear")){mc.ingameGUI.getChatGUI().clearChatMessages();continue;}
                    if(cmd.startsWith("angle ")){
                        String[] parts=cmd.split(" ");
                        mc.thePlayer.rotationYaw=Float.parseFloat(parts[1]);
                        mc.thePlayer.rotationPitch=Float.parseFloat(parts[2]);
                        continue;
                    }
                    if(cmd.startsWith("hide ")){mc.gameSettings.hideGUI=cmd.endsWith("1");continue;}
                    if(cmd.startsWith("scale ")){mc.gameSettings.guiScale=Integer.parseInt(cmd.substring(6));continue;}
                    if(cmd.startsWith("click ")){
                        Method button=null;
                        for(Method candidate:mc.currentScreen.getClass().getDeclaredMethods()){
                            if(Arrays.equals(candidate.getParameterTypes(),new Class<?>[]{GuiButton.class})){
                                button=candidate;
                                break;
                            }
                        }
                        if(button==null)throw new IllegalStateException("Missing button callback");
                        button.setAccessible(true);
                        int id=Integer.parseInt(cmd.substring(6));
                        boolean clicked=false;
                        for(Field f:GuiScreen.class.getDeclaredFields()){
                            if(f.getType()!=List.class)continue;
                            f.setAccessible(true);
                            List<?> buttons=(List<?>)f.get(mc.currentScreen);
                            if(buttons==null||buttons.isEmpty()||!(buttons.get(0) instanceof GuiButton))continue;
                            for(Object b:buttons){
                                GuiButton value=(GuiButton)b;
                                if(value.id==id && value.enabled && value.visible) {
                                    button.invoke(mc.currentScreen,value);
                                    clicked=true;
                                    log("clicked "+id);
                                    break;
                                }
                            }
                            break;
                        }
                        if(!clicked)throw new IllegalStateException("Unavailable button "+id);
                        continue;
                    }
                    if(cmd.startsWith("/")){
                        if(ClientCommandHandler.instance.executeCommand(mc.thePlayer,cmd)==0)mc.thePlayer.sendChatMessage(cmd);
                    }
                }
            }
        } catch(Throwable e){fail(e);}
    }

    @SubscribeEvent public void photo(TickEvent.RenderTickEvent e){
        if(e.phase==TickEvent.Phase.START && rotating!=null){
            try{
                double progress=Math.min(1,(System.nanoTime()-started)/(duration*1000000.0));
                int x=startX+(int)Math.round(travel*(1-Math.cos(progress*Math.PI))*.5);
                callScreen(rotating,"mouseClickMove","func_146273_a",x,startY,true);
                if(progress>=1){
                    callScreen(rotating,"mouseMovedOrUp","func_146286_b",x,startY,false);
                    rotating=null;
                }
            } catch(Throwable failure){rotating=null;fail(failure);}
        }
        if(e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getMinecraft();
        if(video!=null){
            try{
                int index=video.frame();
                if(index>=0&&mc.theWorld!=null){
                    if(match!=null)match.sample(mc,index,currentCamera());
                    else markFight(mc);
                }
            }catch(Throwable failure){fail(failure);}
        }
        if(pending!=null) {
            String name=pending;
            pending=null;
            log("photo " + ScreenShotHelper.saveScreenshot(root,name+".png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer()));
        }
    }
}
