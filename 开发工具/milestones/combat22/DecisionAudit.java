package cn.aivideo.machinearena;

import java.util.Locale;

/**
 * Read completed server ticks, including those compressed out of FilmPlan. Compiles
 * against the original 2.1.0 dev jar as well as the candidate. No game hooks.
 */
public final class DecisionAudit {
    private DecisionAudit() {}

    // Replay the entire prefix so private timers, cooldown rolls and projectiles
    // have precisely the same history. Never copy a client snapshot into a duel.
    static Duel prefix(Machine gold, Machine blue, int seed, int through) {
        Duel duel = new Duel(gold, blue, seed, Rules.REWORK);
        while (duel.tick < through && duel.endedAt < 0) duel.step();
        if (duel.tick != through || duel.endedAt >= 0) {
            throw new IllegalArgumentException("Branch outside live duel at " + through);
        }
        return duel;
    }

    static double gap(Duel duel) {
        Movement a = duel.left.motion, b = duel.right.motion;
        return Math.sqrt(Movement.square(a.x - b.x, a.z - b.z))
            - (a.kind.bodyRadius + b.kind.bodyRadius + 0.55);
    }

    static void next(Duel duel) {
        int tick = duel.tick;
        if (duel.endedAt >= 0) throw new IllegalStateException("Duel finished");
        do {
            duel.step();
        } while (duel.tick == tick);
    }

    private static String attacks(Duel.Fighter fighter, int tick) {
        StringBuilder list = new StringBuilder();
        for (Projectile p : fighter.shots) {
            if (p.finished >= 0 && p.finished < tick) continue;
            if (list.length() > 0) list.append('|');
            list.append(p.shape).append(':').append(p.fired).append(':').append(p.part)
                .append(':').append(p.fired + (int) p.duration)
                .append(':').append(p.atX(p.duration)).append(':').append(p.atZ(p.duration))
                .append(':').append(p.radius);
            if (p.evaded) list.append(":dash");
            if (p.finished == tick) list.append(p.hit ? ":hit" : ":miss");
        }
        return list.toString();
    }

    private static void row(Duel duel, Duel.Fighter fighter, double priorGap, int priorHp, int priorEU) {
        Movement m = fighter.motion;
        int state = fighter.attackState();
        System.out.printf(Locale.ROOT,
            "%d,%d,%s,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%d,%d,%d,%d,%d,%d,%b,%b,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%s%n",
            duel.tick, fighter.direction, fighter.kind.key, priorGap, gap(duel), m.x, m.z, m.vx, m.vz,
            fighter.hp, priorHp - fighter.hp, priorEU, fighter.energy(), fighter.casting, fighter.windup,
            (state & (1 << 26)) != 0, (state & (1 << 24)) != 0, (state >>> 8) & 255,
            fighter.castStart, fighter.lastStrike, fighter.lastSpecial, fighter.interrupted,
            fighter.stun, fighter.bound, fighter.chill, m.dodge, m.guard, m.evadeIn, fighter.kit.stacks,
            attacks(fighter, duel.tick));
    }

    private static void trace(Machine gold, Machine blue, int seed) {
        trace(prefix(gold, blue, seed, -1));
    }

    static void trace(Duel duel) {
        System.out.println("tick,side,machine,beforeGap,gap,x,z,vx,vz,hp,loss,beforeEU,eu,cast,left,waiting,"
            + "outOfRange,recovery,castStart,lastHitGiven,lastSpecialHit,interrupted,stun,bound,chill,"
            + "dodge,guard,evadeIn,stacks,outgoing");
        while (duel.endedAt < 0) {
            double before = gap(duel);
            int hpA = duel.left.hp, hpB = duel.right.hp;
            int euA = duel.left.energy(), euB = duel.right.energy();
            next(duel);
            row(duel, duel.left, before, hpA, euA);
            row(duel, duel.right, before, hpB, euB);
        }
    }

    private static int pose(Movement m) {
        return ((int) Math.round(m.x * 256) << 16) | ((int) Math.round(m.z * 256) & 0xffff);
    }

    // The four-argument form keeps the first capture format. Supplying
    // the rules appends the actual server frame, identity and combat cues.
    private static void frames(Machine gold, Machine blue, int seed, boolean film, Rules rules, boolean extended) {
        frames(new Duel(gold, blue, seed, rules), gold, blue, seed, film, rules, extended);
    }

    static void frames(Duel duel, Machine gold, Machine blue, int seed, boolean film, Rules rules, boolean extended) {
        FilmPlan plan = film ? new FilmPlan(gold, blue, seed, rules) : null;
        int tail = film ? FilmPlan.OUTRO : Duel.AFTERMATH;
        Duel.Fighter a = duel.left, b = duel.right;
        for (int index = 0; ; index++) {
            String extra = "";
            if (extended) {
                extra = " " + index + " " + (film ? plan.frames : 0) + " " + (film ? index : 0)
                    + " " + seed + " " + gold.controller + " " + blue.controller + " " + rules.ordinal()
                    + " " + a.casting + " " + b.casting + " " + a.windup + " " + b.windup
                    + " " + a.interrupted + " " + b.interrupted + " " + a.released + " " + b.released
                    + " " + a.lastHit + " " + b.lastHit + " " + a.result + " " + b.result;
                if (duel.endedAt >= 0 && duel.tick == duel.endedAt + tail) extra += report(a) + report(b);
            }
            System.out.printf(Locale.ROOT, "%d %d %d %d %d %d %d %d %d %d %d %d %d %d %d%s%n",
                duel.tick, pose(a.motion), pose(b.motion), a.hp, b.hp, duel.slowFrame,
                a.energy(), b.energy(), a.lastStrike, b.lastStrike, a.lastSpecial, b.lastSpecial,
                duel.endedAt, a.castStart, b.castStart, extra);
            if (duel.endedAt >= 0 && duel.tick >= duel.endedAt + tail) {
                if (film && plan.frames != index) throw new AssertionError("Film length mismatch");
                return;
            }
            int steps = film ? plan.steps(index) : 1;
            for (int step = 0; step < steps; step++) duel.step();
        }
    }

    private static String report(Duel.Fighter fighter) {
        String[] fields = fighter.stats.encode().split(",");
        return " " + fields.length + " " + String.join(" ", fields);
    }

    // Change only availability of active defense for one impact. Walking and
    // re-aiming remain legal. This measures a cooldown intervention, not the
    // best possible direction and not an estimate available to a live pilot.
    private static void compare(Machine gold, Machine blue, int seed, int side, int start, int impact) {
        if (Math.abs(side) != 1 || start > impact || start < 0) throw new IllegalArgumentException();
        for (boolean hold : new boolean[] { false, true }) {
            Duel duel = prefix(gold, blue, seed, start - 1);
            Duel.Fighter defender = side == 1 ? duel.left : duel.right;
            Duel.Fighter enemy = side == 1 ? duel.right : duel.left;
            Movement m = defender.motion;
            if (m.dodge > 1 || m.guard > 1 || m.evadeIn > 1) {
                throw new IllegalArgumentException("Defense unavailable at " + start);
            }
            int before = defender.hp;
            if (hold) m.evadeIn = impact - start + 2;
            int dash = -1;
            while (duel.tick < impact && duel.endedAt < 0) {
                next(duel);
                if (m.dodge == defender.kind.kit.dashTicks && m.dodge > 0) dash = duel.tick;
            }
            System.out.printf(Locale.ROOT, "%d,%d,%d,%s,%d,%d,%d,%d,%d,%.5f,%.5f,%s%n",
                side, start, impact, hold ? "cooldown" : "live", dash, duel.tick, before - defender.hp,
                defender.stun, defender.interrupted, m.x, m.z, attacks(enemy, duel.tick));
        }
    }

    public static void main(String[] args) {
        if (args.length < 3) throw new IllegalArgumentException("gold blue seed [frames|film [RULES]|side/from/to ...]");
        Machine gold = Machine.byName(args[0]), blue = Machine.byName(args[1]);
        int seed = Integer.parseInt(args[2]);
        if (args.length == 3) {
            trace(gold, blue, seed);
            return;
        }
        if (args.length <= 5 && (args[3].equals("frames") || args[3].equals("film"))) {
            Rules rules = args.length == 5 ? Rules.valueOf(args[4]) : Rules.REWORK;
            frames(gold, blue, seed, args[3].equals("film"), rules, args.length == 5);
            return;
        }
        System.out.println("side,start,impact,branch,dash,tick,loss,stun,interrupted,x,z,incoming");
        for (int i = 3; i < args.length; i++) {
            String[] parts = args[i].split("/");
            if (parts.length != 3) throw new IllegalArgumentException(args[i]);
            compare(gold, blue, seed, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]));
        }
    }
}
