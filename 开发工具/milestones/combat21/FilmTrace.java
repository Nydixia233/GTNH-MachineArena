package cn.aivideo.machinearena;
import static cn.aivideo.machinearena.Machine.*;
import java.util.*;

public final class FilmTrace {
    private static int pose(Movement m) {
        return ((int)Math.round(256*m.x) << 16) | ((int)Math.round(256*m.z) & 0xFFFF);
    }

    private static String detail(Duel d, Duel.Fighter f, Duel.Fighter target, Projectile s, int seed) {
        Movement m=f.motion,n=target.motion;
        return String.format(Locale.ROOT,"%s/%s %d tick=%d %s damage=%d distance=%.2f start=%.2f,%.2f drop=%.2f,%.2f other=%.2f,%.2f collision=%.3f,%.3f",
            f.kind.key, target.kind.key, seed, d.tick, s.hit ? "HIT" : "MISS", s.hit ? target.damage:0, AttackShape.distance(n,s.atX(s.duration),s.atZ(s.duration)),m.x,m.z,
            s.atX(s.duration),s.atZ(s.duration),n.x,n.z,s.contactX,s.contactZ);
    }
    private static void search() {
        for(Machine kind:new Machine[]{CUTTER,CRYO,CENTRIFUGE,MIXER,LASER,HAMMER,ARC,WIRE}){
            int missed=0,first=999, bestTick=999;
            String candidate=null, clean=null;
            for (int seed=0;seed<600;seed++) {
                Duel d=new Duel(HAMMER,kind,seed,Rules.REWORK);
                boolean done=false;
                while(d.tick<480 && !done) {
                    d.step();
                    for (Projectile s:d.left.shots) {
                        if(s.shape!=AttackShape.SLAM || s.finished!=d.tick) continue;
                        done=true;
                        if(!s.hit){
                            if(d.tick<first) {
                                first=d.tick;
                                candidate=detail(d,d.left,d.right,s,seed);
                            }
                            missed++;
                        }else if(d.tick<bestTick && d.right.damage>=kind.health*.118
                            && d.left.motion.x<d.right.motion.x-6 && Math.abs(d.left.motion.z-d.right.motion.z)<3 &&
                            Math.hypot(s.atX(s.duration),s.atZ(s.duration))<d.radius-10 &&
                            d.tick-d.right.lastSpecial>30) {
                            bestTick=d.tick;
                            clean=detail(d,d.left,d.right,s,seed);
                        }
                    }
                }
            }
            System.out.printf("%s misses=%d, %s%n",kind,missed,candidate);
            if(clean!=null)System.out.println(clean);
        }
    }

    private static void trace(String id,Machine a,Machine b,int seed,Rules rules){
        Duel d=new Duel(a,b,seed,rules);
        FilmPlan p=new FilmPlan(a,b,seed,rules);
        for(int frame=0;frame<=p.frames;frame++){
            Duel.Fighter l=d.left,r=d.right;
            System.out.printf(Locale.ROOT,"%s %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d %d%n",id,frame,d.tick,
                pose(l.motion),pose(r.motion),l.hp,r.hp,d.slowFrame,l.energy(),r.energy(),l.castStart,r.castStart,
                l.lastSpecial,r.lastSpecial,l.lastStrike,r.lastStrike,l.damage,r.damage,d.endedAt);
            if(d.slowFrame<1) {
                for(Duel.Fighter f:new Duel.Fighter[]{l,r}) for(Projectile s:f.shots)
                    if(s.slam(f.kind)&&s.finished==d.tick)System.err.println(id+" "+frame+" "+detail(d,f,f==l?r:l,s,seed));
            }
            if (frame < p.frames) {
                for(int j=0;j<p.steps(frame);j++) d.step();
            } else if (d.tick != d.endedAt + FilmPlan.OUTRO) throw new AssertionError("Wrong tail");
        }
    }
    public static void main(String[] args) {
        if(args.length==0)search();
        for(String arg:args){
            String[] parts=arg.split("/");
            trace(parts[0], Machine.byName(parts[1]), Machine.byName(parts[2]), Integer.parseInt(parts[3]), parts.length>4 ? Rules.valueOf(parts[4]) : Rules.REWORK);
        }
    }
}
