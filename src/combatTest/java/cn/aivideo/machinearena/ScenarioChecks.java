package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.*;

import java.util.Locale;

/** QA scenarios for occupied geometry and live AI. Individual ids can run in isolation. */
public final class ScenarioChecks {
    private static void require(boolean valid, String detail) {
        if (!valid) throw new AssertionError(detail);
    }

    private static void oblique() {
        for (int angle = 1; angle < 8; angle++) {
            double c = Math.cos(angle * Math.PI / 8), s = Math.sin(angle * Math.PI / 8);
            Duel duel = new Duel(CUTTER, ARC, 15, Rules.REWORK);
            Movement a = duel.left.motion, b = duel.right.motion;
            double distance = MachineHull.contact(a, b) + 0.4;
            a.x = -distance * c / 2;
            a.z = -distance * s / 2;
            b.x = -a.x;
            b.z = -a.z;
            a.vx = 0.6*c - 0.2*s;
            a.vz = 0.6*s + 0.2*c;
            b.vx = -0.5*c;
            b.vz = -0.5*s;
            BodyContact.advance(a, b, 0, 0, true);
            int k = a.path.touch;
            require(k > 0 && k == b.path.touch, "oblique missing touch");
            double x = a.path.x(k) - b.path.x(k), z = a.path.z(k) - b.path.z(k);
            require(Math.abs(Math.hypot(x, z) - MachineHull.contact(a,b)) < 1e-6, "early turn");
            require((a.vx-b.vx)*x + (a.vz-b.vz)*z > 0, "failed to separate");
        }
        HullChecks.rotatingEdge();
    }

    private static void repeated() {
        int contacts = 0;
        for (TrialCourse.Mode mode : TrialCourse.Mode.values()) {
            Duel d = new Duel(CUTTER, ARC, 15, Rules.REWORK, mode);
            Movement a = d.left.motion, b = d.right.motion;
            for (int tick = 0; tick < 240; tick++) {
                double gap = MachineHull.contact(a, b);
                if (tick == 0) {
                    a.x = -gap/2;
                    b.x = gap/2;
                    a.z = b.z = 0;
                }
                // Drive together repeatedly, then release to test for persistent jitter.
                if (tick < 200) {
                    a.vx = 0.45;
                    b.vx = -0.45;
                    a.vz = b.vz = 0;
                }
                BodyContact.advance(a,b,0,0,true);
                ContactPath path = a.path;
                require(path.count < 16 && path.count == b.path.count, "contact churn");
                for (int i=1; i<path.count; i++) {
                    require(path.time(i) > path.time(i-1), "zero time oscillation");
                }
                if (path.touch >= 0) contacts++;
                require(Math.hypot(a.x-b.x,a.z-b.z) >= gap - 1e-6, "penetration");
                require(ArenaRail.excess(a) < 1e-6 && ArenaRail.excess(b) < 1e-6, "rail");
                if (tick == 208) require(Math.hypot(a.x-b.x,a.z-b.z) > gap + 1, "stuck on release");
            }
        }
        require(contacts >= 180, "contact stress not exercised");
        System.out.println("repeated contacts=" + contacts);
    }

    private static void chase() {
        for (boolean swapped : new boolean[]{false,true}) {
            Duel d = new Duel(swapped ? ARC : CUTTER, swapped ? CUTTER : ARC, 15, Rules.REWORK);
            Duel.Fighter attacker = swapped ? d.right : d.left;
            Duel.Fighter target = swapped ? d.left : d.right;
            int windows = 0, close = 0;
            boolean prior = false;
            while (d.endedAt < 0) {
                int old = d.tick;
                d.step();
                if (d.tick < 0 || old == d.tick) continue;
                Movement a = attacker.motion, b = target.motion;
                double gap = Math.hypot(a.x-b.x,a.z-b.z) - a.kind.bodyRadius - b.kind.bodyRadius - 0.55;
                boolean near = gap <= attacker.kit.basicReach(0,false);
                if (near) close++;
                if (near && !prior) windows++;
                prior = near;
            }
            System.out.printf(Locale.ROOT,"chase swap=%s windows=%d ticks=%d hits=%d%n",
                swapped,windows,close,attacker.stats.basicHits);
            require(windows >= 2 && close >= 60 && attacker.stats.basicHits > 0, "lost all repeated openings");
        }
    }

    private static void escape() {
        for (int side : new int[]{1,-1}) {
            Duel d = new Duel(side==1 ? LASER : CUTTER, side==1 ? CUTTER : LASER, 467, Rules.REWORK);
            Movement ranged = (side==1 ? d.left : d.right).motion;
            Movement melee = (side==1 ? d.right : d.left).motion;
            double baseline = MachineHull.contact(ranged,melee);
            ranged.x = -side * ranged.limit;
            melee.x = ranged.x + side * (baseline + 0.1);
            ranged.z = melee.z = 0;
            ranged.faceX = side;
            melee.faceX = -side;
            double largest = 0, inward = 0;
            while (d.tick < 160) {
                d.step();
                largest = Math.max(largest, Math.hypot(ranged.x-melee.x,ranged.z-melee.z)-baseline);
                inward = Math.max(inward, ranged.limit - Math.hypot(ranged.x, ranged.z));
                require(ArenaRail.excess(ranged) < 1e-6, "escaped through rail");
            }
            System.out.printf(Locale.ROOT,"escape side=%d gap=%.3f inward=%.3f%n",side,largest,inward);
            require(largest > 1 && inward > 0.5, "no separation or exit");
        }
    }

    private static void extreme() {
        int shortest = Integer.MAX_VALUE;
        for (Machine a : ROSTER) for (Machine b : ROSTER) for (int seed = 0; seed < 4; seed++) {
            Duel d = new Duel(a, b, seed, Rules.REWORK, new DuelChecks.MaxDamage(seed));
            DuelChecks.duration(d);
            shortest = Math.min(shortest, d.endedAt);
        }
        System.out.println("extreme samples=" + ROSTER.length*ROSTER.length*4 + " minTicks=" + shortest);
    }

    private static void cleanup() {
        Duel d = new Duel(LASER,HAMMER,467,Rules.REWORK);
        while (d.endedAt < 0) d.step();
        int gold = d.left.hp, blue = d.right.hp, end = d.endedAt;
        require(Math.min(gold,blue) == 0, "expected KO");
        while (d.tick < end + Duel.AFTERMATH) {
            d.step();
            require(d.left.hp == gold && d.right.hp == blue && d.endedAt == end, "post-KO change");
        }
        require(d.left.motion.height < 1e-6 && d.right.motion.height < 1e-6, "airborne at cleanup");
    }

    static void run(int id) {
        switch (id) {
            case 1:
                for (Machine a : ROSTER) for (Machine b : ROSTER) HullChecks.headOn(a,b);
                break;
            case 2: oblique(); break;
            case 3: HullChecks.railPin(false); HullChecks.railPin(true); break;
            case 4: repeated(); break;
            case 5:
                for (Machine m : ROSTER) HullChecks.elevated(m);
                HullChecks.stackedHammers(false);
                HullChecks.stackedHammers(true);
                break;
            case 6: chase(); break;
            case 7: escape(); break;
            case 8: ClashChecks.run(); ReactionChecks.run(); DuelChecks.hammerInterrupts(); break;
            case 9: extreme(); break;
            case 10: cleanup(); break;
            default: throw new IllegalArgumentException("Expected 1..10");
        }
        System.out.println("scenario " + id + " passed");
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            for (int id=1; id<=10; id++) run(id);
        } else {
            for (String arg : args) run(Integer.parseInt(arg));
        }
    }
}
