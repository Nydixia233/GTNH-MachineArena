package cn.aivideo.machinearena;
import java.util.*;
public class Contacts {
    public static void main(String[] args){
        for(String name:args){
            Machine a=Machine.byName(name);
            System.out.println("source "+name+" %gap<2/>3 speed lateral enemy speed lateral enemy fleeing% enemyGuard% enemyStun% selfBoost% selfStack4% stat");
            for(Machine b:Machine.ROSTER){
                double[] vals=new double[13];int n=0;
                for(int seed=0;seed<80;seed++){
                    Duel d=new Duel(a,b,seed,Rules.REWORK);
                    Duel.Fighter f=d.left,g=d.right;
                    Movement m=f.motion,h=g.motion;
                    while(d.endedAt<0) {
                        int prior=d.tick;
                        d.step();
                        if(d.tick==prior||d.tick<0||f.lastStrike!=d.tick||f.lastSpecial==d.tick)continue;
                        double gap=Math.hypot(m.x-h.x,m.z-h.z)-a.bodyRadius-b.bodyRadius-.55;
                        double own=Math.hypot(m.x-m.prevX,m.z-m.prevZ);
                        double cross=Math.abs((m.z-m.prevZ)*m.faceX-(m.x-m.prevX)*m.faceZ);
                        double other=Math.hypot(h.x-h.prevX,h.z-h.prevZ);
                        double drift=Math.abs((h.z-h.prevZ)*m.faceX-(h.x-h.prevX)*m.faceZ);
                        double away=(h.x-h.prevX)*m.faceX+(h.z-h.prevZ)*m.faceZ;
                        double[] v={gap<2?1:0,gap>3?1:0,own,cross,other,drift,away,away>.16?1:0,h.guard>0?1:0,g.stun>0?1:0,
                            f.kit.boost>0?1:0,f.kit.stacks==4?1:0,g.kit.boost>0?1:0};
                        n++;
                        for(int i=0;i<v.length;i++)vals[i]+=v[i];
                    }
                }
                System.out.printf("%-11s",b.key);
                for(double x:vals)System.out.printf("%4.0f",100*x/n);
                System.out.println();
            }
        }
    }
}
