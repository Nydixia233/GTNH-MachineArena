package cn.aivideo.machinearena;
import java.util.*;
import static cn.aivideo.machinearena.Machine.*;

public final class ArenaStudy {
    static final class Row {
        long games, ticks, secondsTicks, hits, attacks, cast, ultParts, ultHits, dodge, dodgeTries;
        long close, base, reach, extreme, medium, far, edge, wall, baseEdge, cutOff, freeClose, bothOut;
        long first, exits, safeAfter, chase, inDodge, nearRailDodge;
        long peakBurst, biggest, gapRuns, free, resets, middle, stun, front, walks;
        long maxDistTime;
        double score, distance, travel;
        int safeStreak, freeStreak, start, longest;
        boolean closed;
        int lastDodge;
        void begin() {
            closed = false; start = -1; safeStreak = 0; freeStreak = 0; longest = 0; lastDodge=0;
        }
        void measure(Duel.Fighter f, Duel.Fighter g, int tick, double gap) {
            Loadout k=f.kind.kit;
            Movement m=f.motion;
            boolean inside=gap<=k.reach;
            if (inside && start<0) start=tick;
            if (m.evadeIn>lastDodge && tick>0) {
                dodgeTries++;
                if (m.limit-StrictMath.sqrt(m.x*m.x+m.z*m.z) <=4.5) nearRailDodge++;
            }
            lastDodge=m.evadeIn;
            if (tick<60) return;
            ticks++;
            distance+=gap;
            if(inside) base++;
            if(gap<=f.kit.reach()) reach++;
            if(gap<=1.0) close++;
            if(gap>=8) medium++;
            if(gap>=12) far++;
            if(gap>=18) extreme++;
            if(gap>Math.max(k.reach,g.kind.kit.reach)) bothOut++;
            if(f.stun>0) stun++;
            if(m.dodge>0) inDodge++;
            double rail=m.limit-Math.sqrt(m.x*m.x+m.z*m.z);
            double railG=g.motion.limit-Math.sqrt(g.motion.x*g.motion.x+g.motion.z*g.motion.z);
            if(rail<=4.5) {
                edge++;
                if(inside) baseEdge++;
            }
            if(rail<=1.0) wall++;
            if(railG<=4.5 && inside) cutOff++;
            if(railG>4.5) {
                free++;
                if(inside) freeClose++;
            }
            if(inside) {
                closed=true;
                safeStreak=0;
                freeStreak=0;
            } else {
                if(closed && ++safeStreak==20) exits++;
                if(closed && safeStreak==40) safeAfter++;
                longest=Math.max(longest, safeStreak);
                if (gap>=k.reach+3) {
                    if (closed && ++freeStreak==20) resets++;
                } else freeStreak=0;
            }
            double dx=m.x-m.prevX, dz=m.z-m.prevZ;
            travel+=Math.sqrt(dx*dx+dz*dz);
            if (dx*m.faceX+dz*m.faceZ > 0.08) front++;
            if (f.casting!=Duel.SPECIAL && f.stun==0 && m.dodge==0) walks++;
        }
        void finish(Duel.Fighter f, int length) {
            games++;
            secondsTicks+=length;
            if(f.result==Duel.WIN) score+=1;
            if(f.result==Duel.DRAW) score+=0.5;
            hits+=f.stats.basicHits;
            attacks+=f.stats.basics;
            cast+=f.stats.casts;
            ultParts+=f.stats.parts;
            ultHits+=f.stats.partHits;
            dodge+=f.stats.dodges;
            first+=start;
            maxDistTime+=longest;
        }
        String print(){
            return games+","+ticks+","+secondsTicks+","+score+","+hits+","+attacks+","+cast+","+ultParts+","+ultHits+","+dodge+","+dodgeTries+","+close+","+base+","+reach+","+extreme+","+medium+","+far+","+edge+","+wall+","+baseEdge+","+cutOff+","+freeClose+","+free+","+bothOut+","+first+","+exits+","+safeAfter+","+resets+","+maxDistTime+","+inDodge+","+nearRailDodge+","+distance+","+travel+","+front;
        }
    }
    static int currentTick;
    static Duel duel;
    static final class Step {
        Movement m; int tick; boolean edge, matched;
        Step(Movement m) {
            this.m=m;
            tick=currentTick;
            edge=m.limit-Math.sqrt(m.x*m.x+m.z*m.z)<=4.5;
        }
    }
    static final class DodgeLog {
        long launched,attempts,completed,escaped,late,edge,edgeEscaped,hits,within,matched;
        String print() {
            return launched+","+attempts+","+completed+","+escaped+","+late+","+edge+","+edgeEscaped+","+hits+","+within+","+matched;
        }
    }
    static final Map<Projectile,Step> choices=new IdentityHashMap<>();
    static final Map<String,DodgeLog> events=new TreeMap<>();
    static DodgeLog log(Movement m,Projectile p){
        String key=m.kind.key+","+p.shape.name()+","+Math.max(-1,Math.min(1,p.part));
        return events.computeIfAbsent(key, v->new DodgeLog());
    }
    static void sidestep(Movement m,Projectile p) {
        Step step=new Step(m);
        choices.put(p,step);
        DodgeLog r=log(m,p);
        r.attempts++;
        if (p.duration+ p.fired-currentTick<=1) r.late++;
        if(step.edge)r.edge++;
    }
    static void register(Duel.Fighter a,Duel.Fighter b) {
        for(Projectile p:a.shots) {
            if(p.fired==currentTick) log(b.motion,p).launched++;
            if(p.finished!=currentTick || p.shape.period!=0) continue;
            DodgeLog r=log(b.motion,p);
            r.matched++;
            if(p.hit)r.hits++;
            Step s=choices.get(p);
            if(s==null) continue;
            r.completed++;
            if(!p.hit) {
                r.escaped++;
                if(s.edge) r.edgeEscaped++;
            }
            if(currentTick-s.tick<=1)r.within++;
        }
    }
    static long hash=0;
    static boolean sizeOnly, dodges;
    static double ratio;
    static void fight(Machine a, Machine b, int seed,Row l,Row r) {
        duel=new Duel(a,b,seed,Rules.REWORK);
        Movement u=duel.left.motion,v=duel.right.motion;
        double trim=u.kind.bodyRadius+v.kind.bodyRadius+0.55;
        if (sizeOnly) {
            double shift=0.68*(duel.radius-Math.ceil(15+a.bodyRadius+b.bodyRadius));
            u.prevX=u.x+=shift;
            v.prevX=v.x-=shift;
        }
        choices.clear();
        l.begin();r.begin();
        int prev=-1;
        while(duel.endedAt<0) {
            currentTick=duel.tick+1;
            if (duel.tick>=0 && duel.tick!=prev) {
                prev=duel.tick;
                double x=u.x-v.x,z=u.z-v.z;
                double gap=Math.sqrt(x*x+z*z)-trim;
                l.measure(duel.left,duel.right,duel.tick,gap);
                r.measure(duel.right,duel.left,duel.tick,gap);
                hash=hash*31+Double.doubleToLongBits(u.x);
                hash=hash*31+Double.doubleToLongBits(v.z);
                hash=hash*31+duel.left.hp*5000L+duel.right.hp;
            }
            duel.step();
            if(dodges && duel.tick==currentTick && currentTick>=0) {
                register(duel.left,duel.right);
                register(duel.right,duel.left);
            }
        }
        l.finish(duel.left,duel.endedAt);
        r.finish(duel.right,duel.endedAt);
    }
    public static void main(String[] args){
        int n=Integer.parseInt(args[0]);
        sizeOnly=Boolean.parseBoolean(args[1]);dodges=Boolean.parseBoolean(args[2]);
        Row[][] rows=new Row[8][8];
        for(Machine a:ROSTER)for(Machine b:ROSTER)rows[a.ordinal()][b.ordinal()]=new Row();
        for(Machine a:ROSTER)for(Machine b:ROSTER) {
            if(a==b)continue;
            for(int seed=0;seed<n;seed++) fight(a,b,seed,rows[a.ordinal()][b.ordinal()],rows[b.ordinal()][a.ordinal()]);
        }
        System.out.println("a,b,games,ticks,total,score,hits,attacks,cast,ultParts,ultHits,dodge,tries,close,base,reach,extreme,medium,far,edge,wall,baseEdge,cutOff,freeClose,free,bothOut,first,exits,after,resets,longest,inDodge,nearRailDodge,distance,travel,front");
        for(Machine a:ROSTER)for(Machine b:ROSTER)if(a!=b)System.out.println(a.key+","+b.key+","+rows[a.ordinal()][b.ordinal()].print());
        System.out.println("hash,"+hash);
        if(dodges) {
            System.out.println("defender,shape,part,launched,attempts,completed,escaped,late,edge,edgeEscaped,hits,within,matched");
            for(Map.Entry<String,DodgeLog> e:events.entrySet())System.out.println(e.getKey()+","+e.getValue().print());
        }
    }
}
