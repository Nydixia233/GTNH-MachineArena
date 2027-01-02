package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Machine.HAMMER;
import static cn.aivideo.machinearena.Machine.LASER;
import static cn.aivideo.machinearena.AttackShape.BEAM;
import static cn.aivideo.machinearena.AttackShape.SLAM;

/** Timing and packet regressions for the two-sided ricochet trial. */
public final class ClashChecks {
    public static void main(String[] args) {
        run();
        System.out.println("Clash checks passed");
    }

    static void run() {
        for (Rules rules : Rules.values()) {
            for (Machine first : rules.roster()) {
                for (Machine second : rules.roster()) {
                    Duel duel = new Duel(first, second, 467, rules);
                    boolean enabled = rules == Rules.REWORK
                        && (first == HAMMER && second == LASER || first == LASER && second == HAMMER);
                    check(active(duel.left) == enabled && active(duel.right) == enabled, "Matchup leak");
                }
            }
        }
        for (boolean goldHammer : new boolean[] { true, false }) {
            simultaneousHits(goldHammer, 2);
            simultaneousHits(goldHammer, 3);
        }
        shieldWindow();
        counterWindow(28);
        counterWindow(29);
        interruptedSight(3);
        interruptedSight(4);
    }

    private static boolean active(Duel.Fighter fighter) {
        return fighter.kit != null && fighter.kit.clash != null;
    }

    private static void place(Duel.Fighter fighter, double x, int facing) {
        Movement body = fighter.motion;
        body.x = body.prevX = x;
        body.z = body.prevZ = 0;
        body.faceX = facing;
        body.faceZ = 0;
        body.vx = Ricochet.speed(fighter.kind) * facing;
        body.vz = 0;
        body.path.begin(body);
        fighter.recover(20);
        fighter.kit.start();
    }

    // Both attacks land on the step that first touches. Only marks from the previous tick may pay.
    private static void simultaneousHits(boolean goldHammer, int marks) {
        Duel duel = new Duel(goldHammer ? HAMMER : LASER, goldHammer ? LASER : HAMMER, 467, Rules.REWORK);
        Duel.Fighter hammer = goldHammer ? duel.left : duel.right;
        Duel.Fighter laser = goldHammer ? duel.right : duel.left;
        duel.tick = 50;
        place(duel.left, -2.7, 1);
        place(duel.right, 2.7, -1);
        // Isolate simultaneous impacts from the new pre-contact calibration slide.
        laser.kit.technique.spend(50, 115);
        laser.kit.stacks = marks;
        new AttackFactory(hammer, duel.radius).mallet(laser.motion, 49, Loadout.HAMMER.reach, false);
        new AttackFactory(laser, duel.radius).ray(BEAM, hammer.motion, 46, 0, 5, 0.34, 0);
        duel.step();
        check(laser.motion.path.touch >= 0 && laser.lastStrike == 51 && hammer.lastStrike == 51, "No cross hit");
        check(laser.kit.stacks == (marks == 3 ? 1 : 3), "Marks paid twice or too early");
        check((laser.stats.absorbed > 0) == (marks == 3), "Shield depends on slot order");
    }

    private static void shieldWindow() {
        Duel duel = new Duel(HAMMER, LASER, 467, Rules.REWORK);
        Duel.Fighter hammer = duel.left, laser = duel.right;
        place(hammer, -2.5, 1);
        place(laser, 2.5, -1);
        laser.motion.path.touch = 0;
        laser.kit.stacks = 3;
        laser.casting = Duel.NORMAL;
        laser.windup = Clash.LEAD;
        laser.kit.fire(10, hammer);
        Clash shield = laser.kit.clash;
        check(laser.shots.isEmpty() && laser.kit.stacks == 0, "One contact used marks twice");
        AttackFactory attacks = new AttackFactory(hammer, duel.radius);
        Projectile slam = attacks.site(SLAM, laser.motion, 10, 1, 8, 5.2, 0);
        Projectile mallet = attacks.mallet(laser.motion, 19, Loadout.HAMMER.reach, false);
        check(shield.defend(slam, 100, 18) == 100, "Slam must pass through");
        check(shield.defend(mallet, 100, 21) == 65 && shield.defend(mallet, 100, 21) == 100, "Single use");
        laser.kit.stacks = 3;
        laser.kit.fire(40, hammer);
        check(shield.defend(mallet, 100, 52) == 100 && laser.kit.stacks == 0, "Expired shield");
    }

    private static void counterWindow(int delay) {
        Duel duel = new Duel(HAMMER, LASER, 467, Rules.REWORK);
        Duel.Fighter hammer = duel.left, laser = duel.right;
        place(hammer, -10, 1);
        place(laser, 10, -1);
        Clash guard = hammer.kit.clash;
        AttackFactory emitter = new AttackFactory(laser, duel.radius);
        Projectile pulse = emitter.ray(BEAM, hammer.motion, 1, 0, 5, 0.34, 0);
        Projectile focus = emitter.ray(BEAM, hammer.motion, 1, 0, 9, 0.34, 0);
        focus.variant = Projectile.FOCUSED;
        hammer.motion.hydraulicPhase = 6;
        check(guard.defend(pulse, 100, 6) == 100, "Warning is not a guard");
        hammer.motion.hydraulicPhase = 7;
        check(guard.defend(focus, 100, 10) == 100, "Focused shot must pass through");
        check(guard.defend(pulse, 100, 10) == 50 && guard.defend(pulse, 100, 11) == 100, "One guard per dash");
        hammer.motion.hydraulicPhase = 0;
        hammer.casting = Duel.NORMAL;
        int release = 10 + delay;
        check(hammer.kit.fire(release, laser), "Missing swing");
        Projectile shot = hammer.shots.get(0);
        check(shot.counter() == (delay == 28), "Wrong counter deadline");
        check(hammer.kit.resolve(release + 2, laser) == 0, "Expected a miss");
        check(guard.counterPower(100, release) == 100, "Miss left the counter charged");
    }

    // A slam one step before release cancels the telegraph. On the release step the beam survives.
    private static void interruptedSight(int afterLock) {
        Duel duel = new Duel(HAMMER, LASER, 467, Rules.REWORK);
        Duel.Fighter hammer = duel.left, laser = duel.right;
        place(hammer, -4, 1);
        place(laser, 4, -1);
        laser.kit.fire(19, hammer);
        place(hammer, -10, 1);
        place(laser, 10, -1);
        laser.kit.stacks = 3;
        laser.casting = Duel.NORMAL;
        laser.windup = Clash.LEAD;
        check(!laser.kit.fire(20, hammer) && laser.kit.stacks == 0, "Early release");
        FighterFrame frame = new FighterFrame();
        duel.tick = 20;
        frame.capture(duel, laser, 0, 0);
        check(Projectile.decode(frame.shots).get(0).focused(), "Missing focus in packet");
        check(Clash.Cue.decode(frame.values[MachineEntity.BREACH] >>> 24) == Clash.Cue.AIM, "Missing cue");
        int impact = 20 + afterLock;
        laser.windup -= afterLock;
        boolean released = afterLock == Clash.LEAD;
        check(laser.kit.fire(impact, hammer) == released, "Release timing");
        new AttackFactory(hammer, duel.radius).site(SLAM, laser.motion, impact - 8, 1, 8, 5.2, 0);
        int hit = hammer.kit.resolve(impact, laser);
        check(hit > 0, "Slam missed");
        laser.kit.receive(impact, hammer, 0, hit);
        duel.tick = impact;
        frame.capture(duel, laser, 0, 0);
        check(Projectile.decode(frame.shots).size() == (released ? 1 : 0), "Stale or duplicate sight");
        check(laser.kit.resolve(28, hammer) == 0, "Early hit");
        check((laser.kit.resolve(29, hammer) > 0) == released, "Phantom or missing beam");
        check(laser.kit.stacks == 0 && laser.stats.basics == (released ? 1 : 0), "Focus generated marks");
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
