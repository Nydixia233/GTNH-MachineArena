package cn.aivideo.machinearena;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** The mode label can be overwritten by an intercept. Count the actual cooldown transition.
 * Compile independently against 2.1 and the candidate. Only the latter supports the control. */
public final class BurstAudit {
    private static final Field PLAN = field(Pilot.class, "hammer");
    private static final Field REST = field(PLAN == null ? Pilot.class : PLAN.getType(), "rest");
    private static final Field LENGTH = field(REST.getDeclaringClass(), "burst");
    private static final Field LASER_PLAN = field(Pilot.class, "laser");
    private static final Field TURN = LASER_PLAN == null ? null : field(LASER_PLAN.getType(), "diverted");
    private static final Field IGNORE = LASER_PLAN == null ? null : field(LASER_PLAN.getType(), "ignoreClosureAt");

    private static Field field(Class<?> type, String name) {
        try {
            Field f = type.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (NoSuchFieldException e) {
            if (type == Pilot.class) return null;
            throw new AssertionError(e);
        }
    }

    private static final class Rush {
        final int start, length;
        final double gap;
        int turn = -1, attack = -1, fired = -1, impact = -1, stop = -1;
        int interrupt = -1, defended, contact = -1, active;
        double[] atTurn;
        double closest, last;
        AttackShape move;
        Projectile shot;
        String result;

        Rush(int tick, int length, double gap) {
            this.start = tick;
            this.length = length;
            this.gap = closest = last = gap;
            if (length != 10 && length != 13) throw new AssertionError(length);
        }

        void sample(Duel duel, Duel.Fighter h, Duel.Fighter l, int prior, int change) {
            int t = duel.tick;
            if (t < start + length) {
                if (turn < 0 && change == t) turn = t;
                if (h.motion.dodge > 0 || h.motion.guard > 0) defended++;
                last = DecisionAudit.gap(duel);
                closest = Math.min(closest, last);
                if (contact < 0 && last <= Loadout.HAMMER.reach) contact = t;
            }
            if (attack < 0) {
                if (prior != Duel.NONE) return;
                if (h.castStart == t) move = AttackShape.SLAM;
                else if (h.casting == Duel.NORMAL) move = AttackShape.MALLET;
                else return;
                attack = t;
            }
            if (result != null) return;
            if (shot == null) {
                for (Projectile p : h.shots) {
                    if (p.fired == t && p.shape == move) {
                        shot = p;
                        fired = t;
                        break;
                    }
                }
            }
            if (shot != null && shot.finished == t) {
                impact = t;
                result = shot.hit ? "HIT" : "MISS";
                if (move == AttackShape.SLAM && shot.hit && l.interrupted == t) interrupt = t;
            } else if (h.interrupted == t) {
                result = shot == null ? "CANCELLED" : "CLEARED";
            }
        }

        void finish(int tick, boolean terminal) {
            stop = tick;
            if (result != null) return;
            if (attack < 0) result = terminal ? "END_IDLE" : "NO_START";
            else if (terminal) result = shot == null ? "END_WINDUP" : "END_FLIGHT";
            else throw new AssertionError("Unresolved attack before the next charge");
        }
    }

    private static double[] snapshot(Duel.Fighter h, Duel.Fighter l) {
        Movement a = h.motion, b = l.motion;
        return new double[] {
            a.x, a.z, a.vx, a.vz, h.hp, h.energy(), h.casting, h.windup, h.stun, a.guard, h.shotRevision,
            b.x, b.z, b.vx, b.vz, l.hp, l.energy(), l.casting, l.windup, l.stun, b.dodge, l.shotRevision
        };
    }

    private static List<Rush> play(int seed, int side, Rush reference) throws IllegalAccessException {
        Duel d = new Duel(side > 0 ? HAMMER : LASER, side > 0 ? LASER : HAMMER, seed, Rules.REWORK);
        Duel.Fighter h = side > 0 ? d.left : d.right;
        Duel.Fighter l = side > 0 ? d.right : d.left;
        Object plan = PLAN == null ? h.motion.pilot : PLAN.get(h.motion.pilot);
        Object laser = LASER_PLAN == null ? null : LASER_PLAN.get(l.motion.pilot);
        int only = reference == null ? -1 : reference.start;
        List<Rush> rows = new ArrayList<>();
        Rush active = null;
        while (d.endedAt < 0) {
            int rest = REST.getInt(plan), prior = h.casting;
            double before = DecisionAudit.gap(d);
            int next = d.tick + 1;
            boolean inWindow = active != null && next < active.start + active.length;
            double[] state = laser != null && (rest <= 1 || inWindow) ? snapshot(h, l) : null;
            if (reference != null && next == reference.turn) {
                if (!Arrays.equals(reference.atTurn, state)) throw new AssertionError("Different pre-turn state");
                IGNORE.setInt(laser, next);
            }
            DecisionAudit.next(d);
            if (rest != 54 && REST.getInt(plan) == 54) {
                if (active != null) {
                    active.finish(d.tick - 1, false);
                    if (only >= 0) break;
                }
                if (only < 0 || d.tick == only) {
                    active = new Rush(d.tick, LENGTH.getInt(plan), before);
                    rows.add(active);
                }
            }
            if (active != null) {
                active.sample(d, h, l, prior, laser == null ? -1 : TURN.getInt(laser));
                if (d.tick < active.start + active.length && LENGTH.getInt(plan) > 0) active.active++;
                if (active.turn == d.tick) {
                    if (state == null) throw new AssertionError("Missing visible prefix");
                    active.atTurn = state;
                }
            }
        }
        if (active != null && active.stop < 0) active.finish(d.tick, true);
        return rows;
    }

    private static String run(int seed, int side, boolean controls) {
        try {
            StringBuilder out = new StringBuilder();
            for (Rush r : play(seed, side, null)) {
                Rush alt = null;
                if (controls && r.turn >= 0) {
                    alt = play(seed, side, r).get(0);
                    if (alt.gap != r.gap || alt.length != r.length) throw new AssertionError("Different prefix");
                }
                out.append(String.format(Locale.ROOT,
                    "%d,%d,%d,%d,%d,%.6f,%.6f,%.6f,%d,%d,%d,%d,%s,%d,%d,%s,%d,%d,%d,%d,%s,%d,%.6f,%d,%s,%d,%d,%d,%d,%d%n",
                    seed, side, r.start, r.length, r.stop, r.gap, r.closest, r.last, r.contact, r.defended,
                    r.turn, r.attack, r.move, r.fired, r.impact, r.result, r.interrupt, alt == null ? -1 : alt.turn,
                    alt == null ? -1 : alt.attack, alt == null ? -1 : alt.impact, alt == null ? "-" : alt.result,
                    alt == null ? -1 : alt.contact, alt == null ? -1 : alt.closest, r.active,
                    alt == null ? "-" : alt.move, alt == null ? -1 : alt.fired, alt == null ? -1 : alt.stop,
                    alt == null ? -1 : alt.interrupt, alt == null ? -1 : alt.defended, alt == null ? -1 : alt.active));
            }
            return out.toString();
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    public static void main(String[] args) {
        System.out.println("seed,side,start,length,stop,gap,closest,last,contact,defending,turn,attack,move,lock,"
            + "impact,result,interrupt,altTurn,altAttack,altImpact,altResult,altContact,altClosest,"
            + "burstTicks,altMove,altLock,altStop,altInterrupt,altDefending,altBurstTicks");
        boolean controls = args.length > 1 && args[1].equals("controls");
        if (controls && IGNORE == null) throw new IllegalArgumentException("No laser closure control");
        IntStream.range(0, 2 * Integer.parseInt(args[0])).parallel()
            .mapToObj(i -> run(i / 2, i % 2 == 0 ? 1 : -1, controls)).forEachOrdered(System.out::print);
    }
}
