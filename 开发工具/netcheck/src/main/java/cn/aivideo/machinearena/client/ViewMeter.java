package cn.aivideo.machinearena.client;

import cn.aivideo.machinearena.MachineArena;
import cn.aivideo.machinearena.MachineEntity;
import cpw.mods.fml.common.eventhandler.*;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import cpw.mods.fml.client.FMLClientHandler;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.util.ScreenShotHelper;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraft.client.audio.SoundCategory;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.*;
import static cn.aivideo.machinearena.client.ArenaMeter.mark;
import static cn.aivideo.machinearena.MachineEntity.*;

public final class ViewMeter {
    private final Minecraft mc=Minecraft.getMinecraft();
    private final File root=new File("..");
    private int ticks,frames,joined;
    private long frame;
    private String photo;
    private String screen="";
    private int port=Integer.getInteger("duel.port");
    private boolean connecting;
    private File request=new File(root,"request.txt");

    @SubscribeEvent public void client(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        ticks++;
        try{
            String page=mc.currentScreen==null?"none":mc.currentScreen.getClass().getSimpleName();
            if(!screen.equals(page)){screen=page;mark("screen "+page);}
            if(ticks==30){
                mc.gameSettings.pauseOnLostFocus=false;
                mc.gameSettings.setSoundLevel(SoundCategory.MASTER,0);
                mc.gameSettings.limitFramerate=Integer.getInteger("duel.fps",60);
                mc.gameSettings.guiScale=2;
            }
            if(ticks>60 && !connecting && mc.theWorld==null){
                connect();
            }
            if(mc.thePlayer==null||mc.theWorld==null)joined=0;
            else if(++joined==80){
                mc.displayGuiScreen(null);
                mark("ready "+mc.thePlayer.getCommandSenderName()+" "+mc.thePlayer.getEntityId()+" "+mc.displayWidth+"x"+mc.displayHeight);
            }
            if(request.isFile()){
                List<String> tasks=Files.readAllLines(request.toPath(),StandardCharsets.UTF_8);
                Files.delete(request.toPath());
                for(String action:tasks){
                    mark("do "+action);
                    run(action);
                }
            }
        } catch(Throwable ex){mark("client error "+ex);ex.printStackTrace();}
    }
    private void connect(){
        connecting=true;
        mark("connecting to local test "+port);
        FMLClientHandler handler=FMLClientHandler.instance();
        handler.setupServerList();
        handler.connectToServer(new GuiMainMenu(),new ServerData("Local QA","127.0.0.1:"+port));
    }
    private void run(String cmd) throws Exception{
        if(cmd.equals("quit")){mc.shutdown();return;}
        if(cmd.equals("connect")){if(mc.theWorld==null)connect();return;}
        if(cmd.equals("leave")){
            if(mc.theWorld!=null)mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            mc.displayGuiScreen(new GuiMainMenu());
            return;
        }
        if(cmd.equals("close")){mc.displayGuiScreen(null);return;}
        if(cmd.equals("clear")){mc.ingameGUI.getChatGUI().clearChatMessages();return;}
        if(cmd.startsWith("hide ")){mc.gameSettings.hideGUI=cmd.endsWith("1");return;}
        if(cmd.startsWith("limit ")){mc.gameSettings.limitFramerate=Integer.parseInt(cmd.substring(6));return;}
        if(cmd.startsWith("photo ")){photo=cmd.substring(6);return;}
        if(cmd.startsWith("size ")){
            String[] s=cmd.split(" ");
            for(Method method:Minecraft.class.getDeclaredMethods()){
                if((method.getName().equals("resize")||method.getName().equals("func_71370_a"))&&method.getParameterTypes().length==2){
                    method.setAccessible(true);method.invoke(mc,Integer.parseInt(s[1]),Integer.parseInt(s[2]));break;
                }
            }
            return;
        }
        if(cmd.equals("state")){
            ArenaClient c=(ArenaClient)MachineArena.proxy;
            mark("state player="+mc.thePlayer+" screen="+screen+" camera="+c.automaticView()+" restored="+(mc.renderViewEntity==mc.thePlayer)
             +" third="+mc.gameSettings.thirdPersonView+" fps="+mc.debug+" pixels="+mc.displayWidth+"x"+mc.displayHeight+" report="+(c.report!=null)+" cup="+(c.cup==null?"-":c.cup.label()));
            int count=0;
            if(mc.theWorld!=null)for(Object item:mc.theWorld.loadedEntityList)if(item instanceof MachineEntity){
                count++;
                MachineEntity m=(MachineEntity)item;
                mark("machine "+m.kind()+" "+m.getEntityId()+" side="+m.value(SIDE)+" owner="+m.value(OWNER)+" t="+m.value(TIME)+" hp="+m.value(HP)+" film="+m.filmElapsed()+"/"+m.filmLength()+" result="+m.value(RESULT));
            }
            mark("actors "+count);
            return;
        }
        if(mc.thePlayer==null){mark("no player");return;}
        if(cmd.equals("respawn")){if(mc.currentScreen instanceof GuiGameOver)mc.thePlayer.respawnPlayer();return;}
        if(cmd.startsWith("click ")){
            if(!(mc.currentScreen instanceof SelectionScreen)){mark("no selection screen");return;}
            int id=Integer.parseInt(cmd.substring(6));
            SelectionScreen picker=(SelectionScreen)mc.currentScreen;
            for(Field field:GuiScreen.class.getDeclaredFields()){
                if(!List.class.isAssignableFrom(field.getType()))continue;
                field.setAccessible(true);
                List list=(List)field.get(picker);
                if(list==null)continue;
                for(Object item:list)if(item instanceof GuiButton){
                    GuiButton b=(GuiButton)item;
                    if(b.id==id&&b.visible&&b.enabled){
                        mark("press "+id+" "+b.displayString);
                        picker.actionPerformed(b);
                        return;
                    }
                }
            }
            mark("no button "+id);return;
        }
        if(cmd.startsWith("angle ")){
            String[] v=cmd.split(" ");
            mc.thePlayer.rotationYaw=Float.parseFloat(v[1]);mc.thePlayer.rotationPitch=Float.parseFloat(v[2]);return;
        }
        if(cmd.startsWith("/")){
            if(ClientCommandHandler.instance.executeCommand(mc.thePlayer,cmd)==0)mc.thePlayer.sendChatMessage(cmd);
        }
    }
    @SubscribeEvent public void render(TickEvent.RenderTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        long now=System.nanoTime();
        if(frame!=0&&mc.theWorld!=null&&mc.thePlayer!=null&&joined>80){
            ArenaClient client=(ArenaClient)MachineArena.proxy;
            ArenaMeter.sample(mc.theWorld,frame,client.automaticView()?1:0,++frames);
        }
        frame=now;
        if(photo!=null){
            String name=photo;photo=null;
            if(!name.matches("[a-zA-Z0-9]+")||new File(root,"screenshots/"+name+".png").exists()){mark("rejected duplicate shot");return;}
            ScreenShotHelper.saveScreenshot(root,name+".png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            mark("photo "+name);
        }
    }
}
