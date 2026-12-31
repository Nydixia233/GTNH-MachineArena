package cn.aivideo.machinearena;
import java.util.*;
import java.util.stream.IntStream;

public class Measure {
    static final Machine[] kinds=Machine.ROSTER;
    static final int n=kinds.length;
    static class Side {
        double seconds,meanGap,score;
        int samples,near,edge,wall,far,stun,dash,protect,absorbed,shots;
        int holds,out,departures,exit2,first,prior,guarded;
        int[] hits=new int[AttackShape.values().length];
        int[] all=hits.clone(),evade=hits.clone(),miss=hits.clone();
        IdentityHashMap<Projectile,Boolean> tracked=new IdentityHashMap<>();
        void begin() {
            out=0;
            prior=0;
            first=-1;
            tracked.clear();
        }
        void mark(Duel.Fighter f,Duel.Fighter opponent, int tick, double gap) {
            Movement m=f.motion;
            if (first<0 && gap<=f.kind.kit.reach)first=tick;
            if(tick>0 && m.evadeIn>prior) {
                if(m.guard>0)protect++;
                else dash++;
            }
            prior=m.evadeIn;
            if(m.guard>0 && f.lastHit==tick)guarded++;
            if(f.castStart==tick)holds++;
            for(Projectile p:opponent.shots){
                int k=p.shape.ordinal();
                if(p.evaded)tracked.put(p,true);
                boolean sample=p.shape.period==0?p.finished==tick:tick>p.fired && (tick-p.fired-1)%p.shape.period==0 && tick<=p.duration+p.fired;
                if(!sample)continue;
                all[k]++;
                if(p.hit)hits[k]++;
                if(tracked.remove(p)!=null){
                    evade[k]++;
                    if(!p.hit)miss[k]++;
                }
            }
            if(tick<60)return;
            samples++;
            meanGap+=gap;
            if(gap<=f.kind.kit.reach){near++;out=0;}
            else {
                if(++out==20)departures++;
                if(out==40)exit2++;
            }
            if(m.limit-Math.sqrt(m.x*m.x+m.z*m.z)<=4.5)edge++;
            if(m.limit-Math.sqrt(m.x*m.x+m.z*m.z)<=1)wall++;
            if(gap>=8)far++;
            if(f.stun>0)stun++;
        }
        void finish(Duel.Fighter f,int length) {
            seconds+=length/20.;
            score+=f.result==Duel.WIN?1:f.result==Duel.DRAW?.5:0;
            absorbed+=f.stats.absorbed;
            shots+=f.stats.basics;
        }
        void print(Machine a,Machine b,int count){
            StringJoiner fields=new StringJoiner(",");
            fields.add(a.key).add(b.key).add(Integer.toString(count));
            for(double v:new double[]{seconds,score,meanGap,samples,near,far,edge,wall,stun,dash,protect,guarded,absorbed,departures,exit2,holds,shots})fields.add(Double.toString(v));
            for(AttackShape shape:AttackShape.values()){
                int i=shape.ordinal();
                fields.add(""+all[i]).add(""+hits[i]).add(""+evade[i]).add(""+miss[i]);
            }
            System.out.println(fields);
        }
    }
    static void simulate(Machine a,Machine b,int seed, Side l,Side r){
        l.begin();r.begin();
        Duel d=new Duel(a,b,seed,Rules.REWORK);
        while(d.endedAt<0){
            int old=d.tick;
            d.step();
            if(d.tick==old||d.tick<0||d.tick==d.endedAt)continue;
            Movement u=d.left.motion,v=d.right.motion;
            double gap=Math.sqrt(Movement.square(u.x-v.x,u.z-v.z))-(a.bodyRadius+b.bodyRadius+0.55);
            l.mark(d.left,d.right,d.tick,gap);
            r.mark(d.right,d.left,d.tick,gap);
        }
        l.finish(d.left,d.endedAt);
        r.finish(d.right,d.endedAt);
    }
    public static void main(String[] args) {
        int seeds=Integer.parseInt(args[0]);
        Side[] rows=new Side[n*n];
        IntStream.range(0,n*n).parallel().forEach(i->{
            int a=i/n,b=i%n;
            if(a>=b)return;
            Side l=new Side(),r=new Side();
            for(int s=0;s<seeds;s++){
                simulate(kinds[a],kinds[b],s,l,r);
                simulate(kinds[b],kinds[a],s,r,l);
            }
            rows[i]=l;rows[b*n+a]=r;
        });
        String header="a,b,n,seconds,score,gap,samples,near,far,edge,wall,stun,dash,protect,guarded,absorbed,exits,exit2,casts,shots";
        for(AttackShape s:AttackShape.values())header+=","+s+"all,"+s+"hit,"+s+"evade,"+s+"miss";
        System.out.println(header);
        for(int i=0;i<n*n;i++)if(rows[i]!=null)rows[i].print(kinds[i/n],kinds[i%n],seeds*2);
    }
}
