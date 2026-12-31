package cn.aivideo.machinearena;

import java.lang.reflect.Field;
import java.util.stream.IntStream;

import static cn.aivideo.machinearena.Machine.*;

/** Count waiting at the decision instant, before hits can fill the meter or clear a defense.
 * Works with both the baseline and the candidate. No state is changed by the observer. */
public final class ChargeAudit {
    private static final Field CHARGE = field(Rework.class, "charge");
    private static final Field ORDER = field(Pilot.class, "order");
    private static final int FULL = number(field(Rework.class, "MAX_CHARGE"), null);

    private static Field field(Class<?> type, String name) {
        try {
            Field f = type.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (NoSuchFieldException e) {
            if (type == Pilot.class && name.equals("order")) return null; // 2.1.0
            throw new AssertionError(e);
        }
    }

    private static int number(Field field, Object owner) {
        try {
            return field.getInt(owner);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    private static String order(Duel.Fighter actor) {
        if (ORDER == null) return "LEGACY_WAIT";
        try {
            return ORDER.get(actor.motion.pilot).toString();
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    private static final class Meter {
        final Duel.Fighter actor;
        final Loadout kit;
        final String prefix;
        int full = -1, fullTicks;
        int waits, ready, firstReady = -1, lastReady = -1, windows, pulses, defense;
        int counter, saved, contact, reposition, lethal, risk, locked;
        int priorCasting;
        boolean charged, inReach;

        Meter(Duel.Fighter fighter, String prefix) {
            actor = fighter;
            kit = fighter.kind.kit;
            this.prefix = prefix + fighter.kind.key + ",";
        }

        void before(double gap) {
            priorCasting = actor.casting;
            // Only the natural increment precedes a hammer/laser choice. Impacts follow both orders.
            charged = priorCasting != Duel.SPECIAL && number(CHARGE, actor.kit) + kit.natural >= FULL;
            inReach = gap <= kit.reach + (actor.kind == HAMMER && actor.kit.stacks > 0 ? 2 : 0);
        }

        void sample(Duel d, StringBuilder out) {
            boolean opened = actor.castStart == d.tick;
            boolean waiting = (actor.attackState() & (1 << 26)) != 0;
            if (!charged && opened) throw new AssertionError("Unexpected meter at start");
            if (!charged && waiting) {
                switch (order(actor)) {
                    case "COUNTER": counter++; break;
                    case "SAVE_SWING": saved++; break;
                    case "REPOSITION": contact++; break;
                    default: throw new AssertionError("Unclassified wait at " + d.tick);
                }
            }
            if (full < 0) {
                if (!charged && actor.energy() < Duel.MAX_EU) {
                    if (d.endedAt >= 0 && counter + saved + contact > 0) write(d, "PARTIAL", out);
                    return;
                }
                full = d.tick;
            }
            if (charged) fullTicks++;
            if (charged && priorCasting == Duel.NONE && ORDER != null) {
                String decision = order(actor);
                if (decision.equals("BASIC") || decision.equals("FINISH")) pulses++;
            }
            if (charged && waiting) waitAt(d.tick);
            if (!opened && actor.energy() == Duel.MAX_EU && d.endedAt < 0) return;
            String result;
            if (opened) result = "CAST";
            else if (d.endedAt < 0) result = "DRAIN";
            else if (actor.hp == 0) result = "DEAD";
            else result = "SURVIVED";
            write(d, result, out);
        }

        void waitAt(int tick) {
            // The wait bit requires canStart(). FINISH_DEFENSE includes walking.
            waits++;
            switch (order(actor)) {
                case "FINISH_DEFENSE": case "COUNTER": defense++; return;
                case "REPOSITION": reposition++; break;
                case "LETHAL": lethal++; break;
                case "INTERRUPT_RISK": case "TOO_LATE": risk++; break;
                case "LOCKED_ATTACK": locked++; break;
                case "LEGACY_WAIT": break; // v2.1 decides before choosing a defense.
                default: throw new AssertionError("Unknown wait at " + tick);
            }
            if (!inReach) return;
            ready++;
            if (firstReady < 0) firstReady = tick;
            // Nominal non-overlapping opportunities. A real attack changes recovery and future decisions.
            if (lastReady < 0 || tick - lastReady >= kit.interval) {
                lastReady = tick;
                windows++;
            }
        }

        void write(Duel d, String result, StringBuilder out) {
            int delay = kit.preparation(0, 0) + (actor.kind == LASER ? 5 : 2);
            int settle = firstReady >= 0 && firstReady + delay <= d.tick ? 1 : 0;
            out.append(prefix).append(full).append(',').append(d.tick).append(',').append(full < 0 ? 0 : d.tick - full)
                .append(',').append(result).append(',').append(waits).append(',').append(defense)
                .append(',').append(ready).append(',').append(firstReady).append(',').append(windows)
                .append(',').append(settle).append(',').append(pulses).append(',').append(actor.hp)
                .append(',').append(counter).append(',').append(saved).append(',').append(reposition)
                .append(',').append(lethal).append(',').append(risk).append(',').append(locked)
                .append(',').append(contact).append(',').append(fullTicks).append('\n');
            full = -1;
            fullTicks = 0;
            counter = saved = contact = 0;
            waits = ready = windows = pulses = defense = 0;
            reposition = lethal = risk = locked = 0;
            firstReady = lastReady = -1;
        }
    }

    private static String play(Machine m, int seed, boolean reverse) {
        Duel d = new Duel(reverse ? LASER : m, reverse ? m : LASER, seed, Rules.REWORK);
        Duel.Fighter l = reverse ? d.left : d.right;
        Duel.Fighter r = reverse ? d.right : d.left;
        String prefix = m.key + "," + seed + "," + r.direction + ",";
        Meter laser = new Meter(l, prefix);
        Meter hammer = m == HAMMER ? new Meter(r, prefix) : null;
        StringBuilder out = new StringBuilder();
        while (d.endedAt < 0) {
            double gap = DecisionAudit.gap(d);
            laser.before(gap);
            if (hammer != null) hammer.before(gap);
            DecisionAudit.next(d);
            if (d.tick < 0) continue;
            laser.sample(d, out);
            if (hammer != null) hammer.sample(d, out);
        }
        return out.toString();
    }

    public static void main(String[] args) {
        System.out.println("opponent,seed,meleeSide,actor,full,end,elapsed,result,wait,defending,"
            + "inRangeWait,firstInRange,windows,timeForContact,startsWhileFull,hp,"
            + "earlyCounter,earlySave,reposition,lethal,risk,locked,earlyContact,fullTicks");
        int first = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        for (Machine m : new Machine[] { HAMMER, CUTTER, MIXER }) {
            IntStream.range(0, Integer.parseInt(args[0]) * 2).parallel()
                .mapToObj(i -> play(m, first + i / 2, i % 2 != 0)).forEachOrdered(System.out::print);
        }
    }
}
