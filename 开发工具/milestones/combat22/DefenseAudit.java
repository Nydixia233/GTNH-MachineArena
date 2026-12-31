package cn.aivideo.machinearena;

import java.util.Locale;
import java.util.function.Supplier;

import static cn.aivideo.machinearena.Machine.*;

/** Run alongside the combatTest classes. No writer or scenario data in the mod. */
public final class DefenseAudit {
    private static final int AUTO = -2, HOLD = -1;
    private final boolean routes;

    private DefenseAudit(boolean routes) {
        this.routes = routes;
        System.out.println(routes
            ? "case,tick,actor,option,selected,move,x,z,delay,first,direct,follow,worst,stun,restricted,control,"
                + "cooldown,position,edgeRisk,risk,gap,room,strike,reply,counter,net,roomTick"
            : "case,tick,actor,hp,energy,rivalEU,rivalCast,route,move,order,count,expected,worst,counter,strike,"
                + "reply,eligible,readyAfterExit,started,fired,landed,firstHurt,firstLoss,atStartLoss,atHitLoss,atHitDealt,roomAtHit,"
                + "nextDodge,through,actualEnd,totalLoss,totalDealt,bound,guard,stun,etch,etchHit,survived,"
                + "defendedAgain,nextMove,finalHP,finalEnemyHP,result");
    }

    private void options(String name, Duel.Fighter actor, int tick, DefensePlan plan) {
        for (int i = 0; i < plan.count; i++) {
            DefensePlan.Path p = plan.paths[i];
            System.out.printf(Locale.ROOT, "%s,%d,%s,%d,%b,%s,%.5f,%.5f,%d,%s,%d,%d,%d,%d,%b,"
                    + "%.3f,%.3f,%.3f,%.3f,%.3f,%.4f,%.4f,%d,%d,%.3f,%.3f,%d%n",
                name, tick, actor.kind.key, i, i == plan.selected, p.move, p.x, p.z, p.delay,
                p.first == null ? "-" : p.first.shape, p.direct, p.follow, p.worst, p.stun, p.restricted,
                p.control, p.cooldown, p.position, p.edgeRisk, p.risk, p.gap, p.room, p.strike, p.reply,
                p.counter, p.risk - p.counter, tick + p.roomAt - 1);
        }
    }

    // Read each completed decision once. Reused paths from an earlier tick are stale.
    private void recordTurn(Duel.Fighter fighter, int tick) {
        DefensePlan plan = fighter.motion.pilot.defense;
        if (plan != null && plan.evaluated == tick) {
            options(fighter.direction == 1 ? "gold" : "blue", fighter, tick, plan);
        }
    }

    private void timeline(Duel duel) {
        while (duel.endedAt < 0) {
            DecisionAudit.next(duel);
            recordTurn(duel.left, duel.tick);
            recordTurn(duel.right, duel.tick);
        }
    }

    private void run(String name, Duel d, boolean left, int force, int through) {
        Duel.Fighter actor = left ? d.left : d.right, other = left ? d.right : d.left;
        Movement m = actor.motion;
        int tick = d.tick + 1, initial = actor.hp, enemyHp = other.hp, eu = actor.energy();
        if (force >= 0) DefenseChecks.control(actor, other, tick, force);
        if (force == HOLD) {
            if (m.pilot.defense == null) m.pilot.defense = new DefensePlan(actor, other);
            m.pilot.defense.holdThrough = tick + 3;
        }
        int eligible = -1, ready = -1, start = -1, fired = -1, landed = -1, hitLoss = -1, hitDealt = -1;
        int hurt = -1, firstLoss = -1, startLoss = -1, nextDodge = -1, strike = -1, reply = -1;
        int bound = 0, guard = 0, stun = 0, etch = -1, etchHit = -1;
        int defendedAgain = -1;
        DefensePlan.Move nextMove = null;
        double room = -1;
        String choice = null;
        do {
            DecisionAudit.next(d);
            DefensePlan defense = m.pilot.defense;
            if (defendedAgain < 0 && d.tick > tick && defense != null && defense.evaluated == d.tick) {
                DefensePlan.Path current = defense.paths[defense.selected];
                if (current.active()) {
                    defendedAgain = d.tick;
                    nextMove = current.move;
                }
            }
            if (d.tick == tick) {
                DefensePlan plan = m.pilot.defense;
                boolean assessed = plan != null && plan.evaluated == tick;
                if (routes) {
                    if (assessed && force == AUTO) options(name, actor, tick, plan);
                    return;
                }
                int i = assessed ? plan.selected : -1;
                if (force >= 0 && i != force) throw new AssertionError("Unavailable exit " + name);
                DefensePlan.Path p = assessed ? plan.paths[i] : null;
                Observation rival = m.pilot.rival;
                if (assessed) {
                    strike = p.strike;
                    reply = p.reply;
                    if (p.active()) nextDodge = tick + m.evadeIn;
                }
                choice = String.format(Locale.ROOT, "%s,%d,%s,%d,%d,%d,%d,%d,%s,%s,%d,%d,%d,%.2f",
                    name, tick, actor.kind.key, initial, eu, rival.energy, rival.casting, i,
                    assessed ? p.move : "-", m.pilot.order, assessed ? plan.count : 0,
                    assessed ? p.direct + p.follow : -1, assessed ? p.worst : -1, assessed ? p.counter : 0);
            }
            if (hurt < 0 && actor.hp < initial) {
                hurt = d.tick;
                firstLoss = initial - actor.hp;
            }
            if (start < 0 && (m.pilot.order == Pilot.Order.BASIC || m.pilot.order == Pilot.Order.FINISH)) {
                start = d.tick;
                startLoss = initial - actor.hp;
            }
            if (eligible < 0 && m.pilot.order != Pilot.Order.BUSY) eligible = d.tick;
            if (ready < 0 && m.dodge == 0 && m.guard == 0 && (actor.canStart() || start == d.tick)
                && (actor.energy() < Duel.MAX_EU || start == d.tick) && d.endedAt < 0) ready = d.tick;
            bound = Math.max(bound, actor.bound);
            guard = Math.max(guard, m.guard);
            stun = Math.max(stun, actor.stun);
            for (Projectile shot : actor.shots) {
                if (start < 0 || shot.part != 0 || shot.fired < start) continue;
                if (fired < 0) fired = shot.fired;
                if (shot.fired != fired || shot.finished != d.tick || !shot.hit) continue;
                landed = d.tick;
                hitLoss = initial - actor.hp;
                hitDealt = enemyHp - other.hp;
                room = m.limit - Math.hypot(m.x, m.z);
            }
            for (Projectile shot : other.shots) {
                if (shot.shape != AttackShape.ETCH || shot.finished != d.tick) continue;
                etch = d.tick;
                etchHit = shot.hit ? 1 : 0;
            }
        } while (d.tick < through && d.endedAt < 0);
        System.out.printf(Locale.ROOT, "%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.4f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%b,%d,%s,%d,%d,%d%n",
            choice, strike, reply, eligible, ready, start, fired, landed, hurt, firstLoss, startLoss,
            hitLoss, hitDealt, room, nextDodge, through, d.tick, initial - actor.hp, enemyHp - other.hp,
            bound, guard, stun, etch, etchHit, actor.hp > 0, defendedAgain, nextMove, actor.hp, other.hp, actor.result);
    }

    private void reserve(String name, Supplier<Duel> setup) {
        // The isolated energy boundary is valid only through the inserted
        // pulse. ReserveAudit replays actual later attacks and cooldowns.
        int through = 1403;
        run(name, setup.get(), true, AUTO, through);
        run(name + "-keep", setup.get(), true, HOLD, through);
        run(name + "-spend", setup.get(), true, 19, through);
    }

    private void suite() {
        int[] ages = { 4, 5, 4, 8, 4, 4 };
        double[] offsets = { 3.9, 3.9, 0, 0, 7, 9 };
        for (int i = 0; i < ages.length; i++) {
            run("H11-" + ages[i] + "-" + offsets[i], DefenseChecks.slamCase(ages[i], offsets[i]),
                false, AUTO, 108 - ages[i]);
        }
        for (int sign : new int[] { -1, 1 }) {
            // The reference reply is due at 1400 + 41. Count every earlier
            // impact, including attacks started after the opponent recovers.
            int last = 1440;
            run("H12-" + sign, DefenseChecks.pulse(sign, 6, 28, 0), true, AUTO, last);
            run("H12-selection-" + sign, DefenseChecks.counterControl(sign, true), true, AUTO, last);
            run("H12-wait-" + sign, DefenseChecks.counterControl(sign, false), true, AUTO, last);
            run("H12-far-" + sign, DefenseChecks.pulse(sign, 6, 28, 0), true, sign < 0 ? 26 : 24, last);
            if (!routes) {
                for (int option = 17; option <= 32; option++) {
                    run("H12-exit-" + sign + "-" + option, DefenseChecks.pulse(sign, 6, 28, 0), true, option, last);
                }
            }
            run("H13-late-" + sign, DefenseChecks.pulse(sign, 35, 28, 0), true, AUTO, last);
            run("H13-early-" + sign, DefenseChecks.pulse(sign, 6, 3, 0), true, AUTO, last);
            for (int mode = 1; mode <= 3; mode++) {
                boolean grid = (mode & 1) != 0, beam = (mode & 2) != 0;
                String name = "THR04-" + sign + "-" + mode;
                run(name, DefenseChecks.layered(sign, grid, beam), true, AUTO, 1419);
                run(name + "-force", DefenseChecks.layered(sign, grid, beam), true, sign < 0 ? 19 : 31, 1419);
            }
        }
        run("H13-clock", DefenseChecks.pulseAt(2990, -1, 6, 28, 0), true, AUTO, 3000);
        for (int energy : new int[] { 91, 92, 100 }) {
            reserve("H14-" + energy, () -> DefenseChecks.pulse(-1, 6, 28, energy));
        }
        reserve("H14-cues", DefenseChecks::overlappingCues);
        run("H15-low", DefenseChecks.critical(false), true, AUTO, 1403);
        run("H15-high", DefenseChecks.critical(true), true, AUTO, 1403);
        run("H15-high-keep", DefenseChecks.critical(true), true, HOLD, 1403);
        Duel exhausted = DefenseChecks.critical(true);
        exhausted.left.motion.evadeIn = 20;
        run("H15-spent", exhausted, true, AUTO, 1403);
        run("H15-finish", DefenseChecks.finisher(), false, AUTO, 113);
    }

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("timeline")) {
            if (args.length != 4) throw new IllegalArgumentException("timeline gold blue seed");
            Duel duel = DecisionAudit.prefix(Machine.byName(args[1]), Machine.byName(args[2]),
                Integer.parseInt(args[3]), -1);
            new DefenseAudit(true).timeline(duel);
            return;
        }
        DefenseAudit audit = new DefenseAudit(args.length > 0 && args[0].equals("routes"));
        if (args.length < 2) audit.suite();
        for (int i = 1; i < args.length; i++) {
            String[] parts = args[i].split("/");
            int seed = Integer.parseInt(parts[0]);
            boolean gold = Integer.parseInt(parts[1]) == 1;
            int tick = Integer.parseInt(parts[2]);
            boolean hammer = parts[3].equals("hammer");
            Duel duel = DecisionAudit.prefix(gold ? HAMMER : LASER, gold ? LASER : HAMMER, seed, tick - 1);
            int option = parts.length < 5 ? AUTO : Integer.parseInt(parts[4]);
            audit.run(args[i], duel, gold == hammer, option, tick + 90);
        }
    }
}
