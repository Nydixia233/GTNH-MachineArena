package cn.aivideo.machinearena;

import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** Replay measured steering velocities through each jar's own arena integrator.
 * The shadow pair never feeds positions, impulses or decisions back to the duel. */
public final class RangeAudit {
    private static final class Run {
        int length, longest, start = -1;
        void sample(boolean active, int tick) {
            length = active ? length + 1 : 0;
            if (length > longest) {
                longest = length;
                start = tick + 1 - length;
            }
        }
    }

    /** One control removes forced impulses. The other removes the laser drive as well. */
    private static final class Shadow {
        final Movement laser, rival;
        final double spacing;
        int farTicks, innerTicks;

        Shadow(Duel.Fighter l, Duel.Fighter r, double radius) {
            laser = new Movement(LASER, l.direction, radius, () -> 0, Rules.REWORK);
            rival = new Movement(r.kind, r.direction, radius, () -> 0, Rules.REWORK);
            spacing = LASER.bodyRadius + r.kind.bodyRadius + 0.55;
        }

        void start(Movement l, Movement r) {
            copy(laser, l);
            copy(rival, r);
            farTicks = innerTicks = 0;
        }

        private void copy(Movement dest, Movement src) {
            dest.x = src.x;
            dest.z = src.z;
            dest.faceX = src.faceX;
            dest.faceZ = src.faceZ;
        }

        void step(Movement l, Movement r, boolean drive) {
            laser.vx = drive ? l.vx : 0;
            laser.vz = drive ? l.vz : 0;
            rival.vx = r.vx;
            rival.vz = r.vz;
            Movement.advance(laser, rival);
            double gap = Math.sqrt(Movement.square(laser.x - rival.x, laser.z - rival.z)) - spacing;
            farTicks = gap >= 8 ? farTicks + 1 : 0;
            innerTicks = room(laser) >= 7 ? innerTicks + 1 : 0;
        }
    }

    private static final class Separation {
        final Shadow withDrive, stationary;
        final boolean outward;
        int count, driven, other, neither, reverse;
        boolean tracking;

        Separation(Duel.Fighter l, Duel.Fighter r, double radius, boolean outward) {
            withDrive = new Shadow(l, r, radius);
            stationary = new Shadow(l, r, radius);
            this.outward = outward;
        }

        void measure(Movement laser, Movement rival, boolean origin, int sustained) {
            // Reset at the last tick inside basic reach (or the last tick on the rim).
            if (origin) {
                tracking = true;
                withDrive.start(laser, rival);
                stationary.start(laser, rival);
            } else if (tracking) {
                withDrive.step(laser, rival, true);
                stationary.step(laser, rival, false);
                if (sustained < 4) return;
                tracking = false;
                count++;
                boolean moving = (outward ? withDrive.farTicks : withDrive.innerTicks) >= 4;
                boolean idle = (outward ? stationary.farTicks : stationary.innerTicks) >= 4;
                if (moving && !idle) driven++;
                else if (moving) other++;
                else if (idle) reverse++;
                else neither++;
            }
        }
    }

    private final Duel duel;
    private StringBuilder events;
    private String match;
    private int lastClose = -1, pendingBeam = -1, pendingCharge = -1;
    private double priorGap;
    private int priorEnergy, priorHp, priorRivalHp;
    private final Duel.Fighter laser, rival;
    private final Run near = new Run(), wall = new Run(), far = new Run(), inner = new Run();
    private final Run rim = new Run();
    private final Separation escape, recenter;
    private int samples, farRuns, longRuns, farFire, farHit, farEtch, farEtchHit, fireInLane;
    private int entries, returns, afterDrive;
    private boolean fromFar, afterEscape, losing, leading;
    private Projectile pulse, laneShot;
    private int hitsInLane, returnLaserHit, returnMeleeHit, returnBothHit, returnToFar;
    private boolean exchanging, laserHit, meleeHit;
    private int controlled, focusing, maxControlled, maxFocusing;

    private RangeAudit(Machine opponent, int seed, boolean reverse) {
        duel = new Duel(reverse ? LASER : opponent, reverse ? opponent : LASER, seed, Rules.REWORK);
        laser = reverse ? duel.left : duel.right;
        rival = reverse ? duel.right : duel.left;
        escape = new Separation(laser, rival, duel.radius, true);
        recenter = new Separation(laser, rival, duel.radius, false);
    }

    private static double room(Movement m) {
        return m.limit - Math.sqrt(Movement.square(m.x, m.z));
    }

    private void move(double gap, boolean stunned, boolean charging) {
        samples++;
        Movement m = laser.motion;
        double margin = room(m);
        rim.sample(margin <= 4.5, duel.tick);
        int previous = wall.longest;
        wall.sample(margin <= 1, duel.tick);
        if (wall.length == 0) {
            controlled = focusing = 0;
        } else {
            if (stunned) controlled++;
            else if (charging || laser.castStart == duel.tick) focusing++;
            if (wall.longest > previous) {
                maxControlled = controlled;
                maxFocusing = focusing;
            }
        }
        inner.sample(margin >= 7, duel.tick);
        boolean leaving = near.length > 0 && gap > rival.kind.kit.reach;
        int previousFar = far.length;
        near.sample(gap <= rival.kind.kit.reach, duel.tick);
        far.sample(gap >= 8, duel.tick);
        if (near.length > 0) lastClose = duel.tick;
        if (leaving) mark("LEAVE", duel.tick - 1, gap);
        if (previousFar > 0 && far.length == 0) mark("BREAK", duel.tick - previousFar, gap);
        if (far.length == 1) farRuns++;
        if (far.length == 20) longRuns++;
        if (far.length == 4) {
            fromFar = true;
            if (exchanging) returnToFar++;
            exchanging = false;
        }
        if (near.length == 1) {
            mark(fromFar ? "RETURN" : "CLOSE", duel.tick, gap);
            entries++;
            if (fromFar) {
                returns++;
                exchanging = true;
                laserHit = meleeHit = false;
            }
            if (afterEscape) afterDrive++;
            fromFar = afterEscape = false;
        }
        int prior = escape.driven;
        int priorCount = escape.count;
        escape.measure(m, rival.motion, near.length > 0, far.length);
        recenter.measure(m, rival.motion, margin <= 4.5, inner.length);
        if (escape.driven > prior) afterEscape = true;
        if (far.length == 4) {
            String event = escape.count == priorCount ? "FAR" : "ESCAPE";
            if (escape.driven > prior) event = "DRIVE";
            mark(event, duel.tick - 3, gap);
        }
    }

    // Count damage from re-entry into basic range until the next four
    // consecutive far ticks or the end of the duel. Include the KO frame.
    private void exchange(int laserBefore, int meleeBefore) {
        if (!exchanging || laserHit && meleeHit) return;
        if (!laserHit && rival.hp < meleeBefore) {
            laserHit = true;
            returnLaserHit++;
        }
        if (!meleeHit && laser.hp < laserBefore) {
            meleeHit = true;
            returnMeleeHit++;
        }
        if (laserHit && meleeHit) returnBothHit++;
    }

    // tick is the observed state. origin is the start of a far run, a shot's
    // firing tick or the charge start. Only DRIVE and ESCAPE follow basic reach.
    // The pre-step snapshot is before recharge and decisions. The rest is after
    // movement and damage. A charge uses the pre-step distance, a shot the latter.
    private void mark(String event, int origin, double gap) {
        if (events == null) return;
        events.append(match).append(duel.tick).append(',').append(event).append(',').append(origin)
            .append(',').append(Math.round(gap * 10000)).append(',').append(gap >= 8 ? 1 : 0)
            .append(',').append(far.length).append(',').append(laser.hp)
            .append(',').append(rival.hp).append(',').append(laser.energy())
            .append(',').append(lastClose).append(',').append(escape.count)
            .append(',').append(Math.round(priorGap * 10000)).append(',').append(priorGap >= 8 ? 1 : 0)
            .append(',').append(priorEnergy).append(',').append(priorHp).append(',').append(priorRivalHp);
        if (event.equals("LOCK") || event.equals("BEAM")) {
            for (Projectile shot : laser.shots) {
                if (shot.fired != duel.tick) continue;
                events.append(',').append(shot.x).append(',').append(shot.z)
                    .append(',').append(shot.dx).append(',').append(shot.dz).append(',').append(shot.radius)
                    .append('\n');
                return;
            }
            // A same-tick interrupt or KO can already have removed the ray.
        }
        events.append(",,,,,\n");
    }

    private void attacks(double gap, int cast, int windup, boolean stunned) {
        if (laser.castStart == duel.tick) {
            pendingCharge = duel.tick;
            mark("CHARGE", duel.tick, gap);
        }
        // The two attacks commit before damage is resolved. A same-tick
        // interruption or KO may remove an unfinished shot from the list.
        if (!stunned && cast == Duel.SPECIAL && windup == 9) mark("LOCK", laser.castStart, gap);
        if (!stunned && cast == Duel.SPECIAL && windup == 1) mark("RELEASE", laser.castStart, gap);
        if (!stunned && cast == Duel.NORMAL && windup == 1) {
            pendingBeam = duel.tick;
            mark("BEAM", duel.tick, gap);
        }
        for (Projectile shot : laser.shots) {
            if (shot.finished != duel.tick) continue;
            if (shot.shape == AttackShape.BEAM) {
                mark(shot.hit ? "BEAM_HIT" : "BEAM_MISS", shot.fired, gap);
                pendingBeam = -1;
            } else if (shot.shape == AttackShape.ETCH) {
                mark(shot.hit ? "ETCH_HIT" : "ETCH_MISS", laser.castStart, gap);
                pendingCharge = -1;
            }
        }
        if (laser.interrupted == duel.tick) {
            mark("INTERRUPT", laser.castStart, gap);
            pendingCharge = -1;
        }
        if (laser.hp < priorHp || rival.hp < priorRivalHp) mark("DAMAGE", duel.tick, gap);
    }

    private void shots(double gap) {
        for (Projectile p : laser.shots) {
            if (p.shape == AttackShape.BEAM && p.fired == duel.tick && gap >= 8) {
                pulse = p;
                farFire++;
                if (duel.endedAt < 0 && far.length >= 4) {
                    laneShot = p;
                    fireInLane++;
                }
            }
            if (p.finished != duel.tick) continue;
            if (p == pulse && p.hit) farHit++;
            if (p == laneShot && p.hit) hitsInLane++;
            if (p.shape == AttackShape.ETCH && gap >= 8) {
                farEtch++;
                if (p.hit) farEtchHit++;
            }
        }
    }

    private String play(int seed) {
        while (duel.endedAt < 0) {
            // prepare() counts down stun before steering. An impact can change
            // both flags later in the tick, after the observed movement.
            boolean stunned = laser.stun > 1;
            boolean charging = laser.casting == Duel.SPECIAL;
            int laserBefore = laser.hp, meleeBefore = rival.hp;
            DecisionAudit.next(duel);
            if (duel.tick < 60) continue;
            double gap = DecisionAudit.gap(duel);
            if (duel.endedAt < 0) {
                move(gap, stunned, charging);
                double l = (double) laser.hp / LASER.health;
                double r = (double) rival.hp / rival.kind.health;
                if (l <= 0.20 && r - l >= 0.10) losing = true;
                if (r <= 0.20 && l - r >= 0.10) leading = true;
            }
            exchange(laserBefore, meleeBefore);
            shots(gap);
        }
        int comeback = losing && laser.result == Duel.WIN ? 1 : 0;
        int reversed = leading && rival.result == Duel.WIN ? 1 : 0;
        return rival.kind.key + "," + seed + "," + rival.direction + "," + duel.endedAt + "," + samples
            + "," + near.longest + "," + wall.longest + "," + far.longest + "," + farRuns + "," + longRuns
            + "," + farFire + "," + farHit + "," + fireInLane + "," + farEtch + "," + farEtchHit
            + "," + entries + "," + returns + "," + escape.count + "," + escape.driven + "," + escape.other
            + "," + escape.neither + "," + escape.reverse + "," + afterDrive + "," + recenter.count
            + "," + recenter.driven + "," + recenter.other + "," + recenter.neither + "," + recenter.reverse
            + "," + comeback + "," + reversed + "," + near.start + "," + wall.start + "," + far.start
            + "," + maxControlled + "," + maxFocusing + "," + (wall.longest - maxControlled - maxFocusing)
            + "," + rim.longest + "," + rim.start + "," + hitsInLane + "," + returnLaserHit
            + "," + returnMeleeHit + "," + returnBothHit + "," + returnToFar;
    }

    private String timeline(int seed) {
        events = new StringBuilder();
        match = rival.kind.key + "," + seed + "," + rival.direction + ",";
        while (duel.endedAt < 0) {
            priorHp = laser.hp;
            priorRivalHp = rival.hp;
            priorEnergy = laser.energy();
            priorGap = DecisionAudit.gap(duel);
            boolean stunned = laser.stun > 1;
            int cast = laser.casting, windup = laser.windup;
            DecisionAudit.next(duel);
            if (duel.tick < 0) continue;
            double gap = DecisionAudit.gap(duel);
            // Start attack accounting at tick zero so no projectile is orphaned.
            // Geometry uses the same warm-up as the summary, plus the KO tick.
            if (duel.tick >= 60) move(gap, stunned, cast == Duel.SPECIAL);
            attacks(gap, cast, windup, stunned);
        }
        double gap = DecisionAudit.gap(duel);
        if (pendingBeam >= 0) mark("BEAM_PENDING", pendingBeam, gap);
        if (pendingCharge >= 0) mark("CHARGE_PENDING", pendingCharge, gap);
        mark("END", duel.endedAt, gap);
        return events.toString();
    }

    private static void timelines(String[] args) {
        System.out.println("opponent,seed,meleeSide,tick,event,origin,gapE4,far,run,hp,enemyHp,eu,lastClose,escape,"
            + "priorGapE4,priorFar,priorEu,priorHp,priorEnemyHp,rayX,rayZ,rayDx,rayDz,radius");
        if (args.length == 2) {
            int count = Integer.parseInt(args[1]);
            for (Machine m : new Machine[] { HAMMER, CUTTER, MIXER }) {
                IntStream.range(0, 2 * count).parallel()
                    .mapToObj(i -> new RangeAudit(m, i / 2, i % 2 != 0).timeline(i / 2))
                    .forEachOrdered(System.out::print);
            }
            return;
        }
        if (args.length < 4 || args.length % 3 != 1) throw new IllegalArgumentException("events gold blue seed ...");
        for (int i = 1; i < args.length; i += 3) {
            Machine gold = Machine.byName(args[i]), blue = Machine.byName(args[i + 1]);
            int seed = Integer.parseInt(args[i + 2]);
            Machine melee = gold == LASER ? blue : gold;
            if ((gold != LASER && blue != LASER) || !melee.kit.melee()) {
                throw new IllegalArgumentException("Expected a laser and a melee opponent");
            }
            System.out.print(new RangeAudit(melee, seed, gold == LASER).timeline(seed));
        }
    }

    public static void main(String[] args) {
        if (args[0].equals("events")) {
            timelines(args);
            return;
        }
        System.out.println("opponent,seed,meleeSide,endTick,samples,maxNear,maxWall,maxFar,farRuns,far20,"
            + "farShots,farHits,shotsAfter4,farRelease,farReleaseHits,entries,returns,escapes,driven,other,"
            + "neither,reverse,returnAfterDrive,centers,driveCenter,otherCenter,neitherCenter,reverseCenter,"
            + "comeback,reversed,nearStart,wallStart,farStart,wallStunned,wallCharging,wallOther,"
            + "maxRim,rimStart,hitsAfter4,returnLaserHit,returnMeleeHit,returnBothHit,returnToFar");
        for (Machine m : new Machine[] { HAMMER, CUTTER, MIXER }) {
            IntStream.range(0, Integer.parseInt(args[0]) * 2).parallel()
                .mapToObj(i -> new RangeAudit(m, i / 2, i % 2 != 0).play(i / 2))
                .forEachOrdered(System.out::println);
        }
    }
}
