package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

import java.util.List;
import java.util.Random;
import java.util.function.DoubleSupplier;

/** Run the server combat regressions without a Minecraft world. */
public final class DuelChecks {
    public static void main(String[] args) {
        trajectories();
        hammerInterrupts();
        simultaneousHits();
        replay();
        for (Machine left : ROSTER) {
            require(Machine.byController(left.controller) == left && Machine.byName(left.key) == left,
                "Ambiguous roster entry " + left);
            for (Machine right : ROSTER) {
                for (int seed = 0; seed < 32; seed++) {
                    duration(new Duel(left, right, seed));
                    duration(new Duel(left, right, seed, new MaxDamage(seed)));
                }
            }
        }
    }

    private static void trajectories() {
        require(Projectile.enter(-10, 0, 10, 0, 2, 1) == 0.4, "Fast crossing");
        require(Projectile.enter(2, 6, 2, -4, 2, 1) == 0.5, "Glancing contact");
        require(Projectile.enter(2.01, 6, 2.01, -4, 2, 1) < 0, "Parallel miss");
        require(Projectile.enter(0, 0, 0, 0, 2, 1) == 0, "Inside the footprint");
        Duel d = new Duel(CUTTER, HAMMER, 1491);
        until(d, 10);
        Projectile cutter = d.left.shots.get(0);
        Projectile hammer = d.right.shots.get(0);
        double x = cutter.atX(100), z = cutter.atZ(100);
        require(d.left.hp == CUTTER.health && d.right.hp == HAMMER.health, "Launch cannot deal damage");
        until(d, 21);
        require(!hammer.hit && d.left.hp == CUTTER.health, "No damage before arrival");
        until(d, 22);
        require(hammer.hit && d.left.hp < CUTTER.health && d.left.lastHit == 22, "First contact");
        until(d, 40);
        require(cutter.finished == 40 && !cutter.hit && d.right.hp == HAMMER.health, "Miss at rail");
        require(d.left.passiveProgress() == 0 && d.left.energy() == 51, "Miss gives no passive or hit EU");
        require(x == cutter.atX(100) && z == cutter.atZ(100)
            && Math.abs(Math.hypot(x, z) - d.radius) < 1e-6, "Locked trajectory");
        until(d, 206);
        require(d.right.lastSpecial < 0 && d.left.stun == 0 && d.slowFrame == -1, "Dodged slam");
        until(d, 275);
        require(d.left.lastSpecial == 275 && d.right.breach == 60, "Last blade connects after two dodges");
        List<Projectile> replay = Projectile.decode(Projectile.encode(d.left.shots));
        require(replay.size() == d.left.shots.size(), "Late spectator has all shots");
        for (int i = 0; i < replay.size(); i++) {
            Projectile a = replay.get(i), b = d.left.shots.get(i);
            require(a.hit == b.hit && a.finished == b.finished && a.part == b.part
                && Math.abs(a.atZ(99) - b.atZ(99)) < 0.0001, "Flight snapshot");
        }
    }

    private static void hammerInterrupts() {
        Duel early = new Duel(HAMMER, HAMMER, 1);
        until(early, 295);
        require(early.left.interrupted == 295 && early.left.released == 0, "Windup interruption");
        require(early.left.energy() == 60 && early.left.stun == 15, "Refund on a cancelled windup");

        Duel late = new Duel(CUTTER, HAMMER, 10);
        until(late, 235);
        require(late.left.lastSpecial == 232 && late.left.released == 2, "Two blades launched");
        require(late.left.interrupted == 235 && late.left.energy() == 0, "No refund after launch");
        until(late, 236);
        require(late.left.lastSpecial == 236 && late.right.breach == 60, "Second blade survives the stun");
        until(late, 250);
        require(late.left.released == 2 && late.left.lastSpecial == 236, "No third blade");
    }

    private static void simultaneousHits() {
        Duel duel = new Duel(CRYO, ARC, 296);
        until(duel, 2168);
        require(duel.left.damage == 120 && duel.right.damage == 58, "Simultaneous hits");
        require(duel.right.chill == 48 && duel.slowFrame == 0, "Shared slow motion on two ultimates");
        for (int i = 1; i <= 12; i++) {
            duel.step();
            require(duel.tick == 2168 + i / 3 && duel.right.chill == 48 - i / 3, "Status clock");
        }
        require(duel.slowFrame == -1, "Slow motion ends");
        until(duel, 2178);
        require(duel.left.lastHit == 2178 && duel.left.damage == 24, "Counter travels before dealing damage");

        Duel multi = new Duel(CUTTER, ARC, 0);
        until(multi, 244);
        require(multi.left.lastSpecial == 244 && multi.right.lastPassive == 240,
            "Only the first connecting blade activates feedback");
        until(multi, 254);
        require(multi.left.lastHit == 251 && multi.right.lastPassive == 240, "One counter per cast");

        Duel draw = new Duel(HAMMER, HAMMER, 142);
        until(draw, 2709);
        require(draw.left.hp == 0 && draw.right.hp == 0 && draw.left.result == Duel.DRAW
            && draw.right.result == Duel.DRAW, "Mutual destruction");
    }

    private static void replay() {
        Duel duel = new Duel(CUTTER, HAMMER, 1491);
        int elapsed = duration(duel);
        require(duel.endedAt == 2333 && elapsed == 2389, "Replay clock or peak count changed");
        require(duel.left.hp == 8 && duel.right.hp == 0 && duel.left.result == Duel.WIN, "Replay verdict");
        require(duel.left.shots.stream().noneMatch(s -> s.finished < 0), "No shots after a verdict");
    }

    private static int duration(Duel duel) {
        int elapsed = -Duel.COUNTDOWN;
        while (duel.endedAt < 0 && elapsed <= Duel.LIMIT * Duel.SLOW_RATE) {
            duel.step();
            elapsed++;
            Movement a = duel.left.motion, b = duel.right.motion;
            double gap = a.kind.bodyRadius + b.kind.bodyRadius + 0.55;
            require(Movement.square(a.x - b.x, a.z - b.z) + 1e-6 >= gap * gap, "Overlapping machines");
            require(Movement.square(a.x, a.z) <= a.limit * a.limit + 1e-6
                && Movement.square(b.x, b.z) <= b.limit * b.limit + 1e-6, "Outside the rail");
        }
        require(duel.endedAt > Duel.OVERCLOCK && duel.endedAt < Duel.LIMIT,
            duel.left.kind + " / " + duel.right.kind + " ended at " + duel.endedAt);
        return elapsed;
    }

    private static void until(Duel duel, int tick) {
        while (duel.tick < tick && duel.endedAt < 0) duel.step();
        require(duel.tick == tick, "Duel ended before tick " + tick);
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    /** Keep varied starting energy, then force the shortest recovery, highest roll and every crit. */
    private static final class MaxDamage implements DoubleSupplier {
        private final Random start;
        private int index;

        MaxDamage(int seed) {
            start = new Random(seed);
        }

        @Override
        public double getAsDouble() {
            int draw = index++ - 4;
            if (draw < 0) return start.nextDouble();
            return draw % 3 == 1 ? Math.nextDown(1.0) : 0;
        }
    }
}
