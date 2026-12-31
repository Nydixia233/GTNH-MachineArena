package cn.aivideo.machinearena;

import java.util.*;

public class Frames {
    static void one(String pair, int seed, boolean summary) {
        String[] names = pair.split("/");
        Machine a = Machine.byName(names[0]), b = Machine.byName(names[1]);
        Duel d = new Duel(a, b, seed, Rules.REWORK);
        FilmPlan plan = new FilmPlan(a, b, seed, Rules.REWORK);
        Duel.Fighter[] sides = {d.left, d.right};
        int[] first = {0,0}, hit = {0,0}, seen = {-1,-1}, events = {0,0};
        int guardClip = 0;
        for(int frame = 0; frame < plan.frames; frame++) {
            for (int j=0; j<plan.steps(frame); j++) {
                int last = d.tick;
                d.step();
                if (last == d.tick || d.tick < 0 || d.tick > d.endedAt && d.endedAt >= 0) continue;
                for (int i=0;i<2;i++){
                    Duel.Fighter f=sides[i], g=sides[1-i];
                    String event="";
                    if (f.castStart == d.tick) {
                        if(first[i]==0) first[i]=frame;
                        event+=" cast";
                    }
                    if (f.interrupted==d.tick) event+=" interrupted";
                    if (f.lastSpecial==d.tick && seen[i]!=f.castStart) {
                        if(hit[i]==0)hit[i]=frame;
                        seen[i]=f.castStart;
                        events[i]++;
                        event+=" landed "+g.damage;
                        if(g.motion.guard>0) {
                            event+=" shield";
                            if(guardClip==0)guardClip=frame;
                        }
                    }
                    if(f.motion.guard>0&&f.motion.guard==f.kind.kit.guardTicks) event+=" defend";
                    if(f.lastGraze==d.tick)event+=" graze";
                    if(!summary && !event.isEmpty())System.out.printf(Locale.ROOT,"%d %d %s%s %.1f %.1f %.1f %.1f%n",
                        frame,d.tick,f.kind.key,event,d.left.motion.x,d.left.motion.z,d.right.motion.x,d.right.motion.z);
                }
            }
        }
        System.out.printf(Locale.ROOT,"%s %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d%n",
            pair,seed,plan.frames,plan.battleTicks,plan.remaining,plan.result,plan.comeback,plan.interrupts,
            plan.grazes,plan.clashes,plan.score(),first[0],first[1],hit[0],hit[1],events[0],events[1],guardClip,
            d.left.stats.absorbed,d.right.stats.absorbed,plan.speedLimit);
    }
    public static void main(String[] args) {
        for (String name:args) {
            String[] parts=name.split(":");
            int count=parts.length>2 ? Integer.parseInt(parts[2]):1;
            for(int i=0;i<count;i++)one(parts[0],Integer.parseInt(parts[1])+i,count>1);
        }
    }
}
