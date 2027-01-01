package cn.aivideo.machinearena;

import java.util.Arrays;
import java.util.Locale;

/** Local QA only. The start recipe is immutable so a seek always replays the same prefix. */
final class ArenaLab {
    final Machine gold, blue;
    final int seed;
    final TrialCourse.Mode mode;
    final Duel duel;
    private final double[] spawn;
    final LabTuning[] profiles;
    private int rate;
    private int target = Integer.MAX_VALUE;

    static ArenaLab open(String[] args) {
        require(args.length == 5 || args.length == 6, "new <金> <蓝> <种子> [b|d]");
        Machine gold = Machine.byName(args[2]);
        Machine blue = Machine.byName(args[3]);
        require(gold != null && blue != null, "未知机型");
        TrialCourse.Mode mode = null;
        if (args.length == 6) {
            require(TrialCourse.supports(gold, blue), "此配对未启用试验驾驶");
            if ("b".equals(args[5])) mode = TrialCourse.Mode.BOUNCE;
            else if ("d".equals(args[5])) mode = TrialCourse.Mode.EXCHANGE;
            else throw new IllegalArgumentException("模式用 b 或 d");
        }
        return new ArenaLab(gold, blue, Integer.parseInt(args[4]), mode, null, LabTuning.defaults());
    }

    private ArenaLab(Machine gold, Machine blue, int seed, TrialCourse.Mode mode, double[] spawn, LabTuning[] profiles) {
        this.gold = gold;
        this.blue = blue;
        this.seed = seed;
        this.mode = mode;
        this.spawn = spawn;
        duel = new Duel(gold, blue, seed, Rules.REWORK, mode);
        this.profiles = profiles;
        profiles[0].apply(duel.left);
        profiles[1].apply(duel.right);
        if (spawn != null) {
            double dx = spawn[2] - spawn[0], dz = spawn[3] - spawn[1];
            double d = Math.hypot(dx, dz);
            require(d >= MachineHull.contact(gold, blue, 0), "出生点重叠");
            place(duel.left.motion, spawn[0], spawn[1], dx/d, dz/d);
            place(duel.right.motion, spawn[2], spawn[3], -dx/d, -dz/d);
        }
    }

    private static void place(Movement m, double x, double z, double fx, double fz) {
        require(Math.hypot(x, z) <= m.limit, "出生点越界");
        m.x = x;
        m.z = z;
        m.faceX = fx;
        m.faceZ = fz;
        m.rememberPose();
    }

    static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }

    private static int bounded(String value, int lo, int hi) {
        int n = Integer.parseInt(value);
        require(n >= lo && n <= hi, "参数范围 " + lo + " 至 " + hi);
        return n;
    }

    String recipe() {
        return gold.key + " " + blue.key + " " + seed + " " + mode + " " + Arrays.toString(spawn);
    }

    ArenaLab command(String... args) {
        require(args.length >= 2, "new/restart/place/seek/pause/step/play/until/hp/charge/skill/cast/status");
        switch (args[1]) {
            case "reload":
                require(args.length == 3, "reload <参数组名>");
                LabTuning[] next = "default".equals(args[2]) ? LabTuning.defaults() : LabTuning.load(args[2], this);
                return new ArenaLab(gold, blue, seed, mode, spawn, next);
            case "restart":
                require(args.length == 2, "restart");
                return new ArenaLab(gold, blue, seed, mode, spawn, profiles);
            case "place":
                require(args.length == 6, "place <金X> <金Z> <蓝X> <蓝Z>");
                double[] xy = Arrays.stream(args, 2, 6).mapToDouble(Double::parseDouble).toArray();
                return new ArenaLab(gold, blue, seed, mode, xy, profiles);
            case "seek":
                require(args.length == 3, "seek <战斗刻>");
                int tick = bounded(args[2], -Duel.COUNTDOWN, Duel.LIMIT);
                ArenaLab fresh = new ArenaLab(gold, blue, seed, mode, spawn, profiles);
                while (fresh.duel.tick < tick && fresh.duel.endedAt < 0) fresh.duel.step();
                require(fresh.duel.tick == tick, "目标晚于击毁");
                return fresh;
            case "pause":
                require(args.length == 2, "pause");
                rate = 0;
                break;
            case "step":
                require(args.length == 2 && rate == 0, "先 pause 再 step");
                if (duel.endedAt < 0) duel.step();
                break;
            case "play":
                require(args.length == 2 || args.length == 3, "play [1～32]");
                rate = args.length == 3 ? bounded(args[2], 1, 32) : 1;
                target = Integer.MAX_VALUE;
                break;
            case "until":
                require(args.length == 3 || args.length == 4, "until <目标刻> [倍率]");
                int stop = bounded(args[2], duel.tick + 1, Duel.LIMIT);
                rate = args.length == 4 ? bounded(args[3], 1, 32) : 1;
                target = stop;
                break;
            case "status":
                require(args.length == 2, "status");
                break;
            default:
                modify(args);
        }
        return this;
    }

    private void modify(String[] args) {
        require(args.length >= 3 && ("g".equals(args[2]) || "b".equals(args[2])), "选 g 金或 b 蓝");
        require(duel.endedAt < 0, "请重开");
        Duel.Fighter f = "g".equals(args[2]) ? duel.left : duel.right;
        switch (args[1]) {
            case "hp":
                require(args.length == 4, "hp g|b <生命>");
                f.hp = bounded(args[3], 1, f.maxHp());
                break;
            case "charge":
                require(args.length == 4, "charge g|b <0～100>");
                f.kit.labEnergy(bounded(args[3], 0, 100));
                break;
            case "skill":
                require(args.length == 4 && ("on".equals(args[3]) || "off".equals(args[3])), "skill g|b on|off");
                f.labDisableSpecial = "off".equals(args[3]);
                break;
            case "cast":
                require(args.length == 3 && !f.labDisableSpecial && duel.tick >= 0
                    && f.casting != Duel.SPECIAL && !f.kit.maneuver.active(duel.tick), "需开战、启用大招且未在施法或机动中");
                f.stun = 0;
                f.kit.labEnergy(100);
                f.beginAttack(duel.tick, true);
                break;
            default:
                throw new IllegalArgumentException("未知沙盒操作");
        }
    }

    void advance() {
        int steps = rate;
        for (int i = 0; i < steps; i++) {
            duel.step();
            if (duel.endedAt >= 0) {
                rate = 1;
                return;
            }
            if (duel.tick >= target) {
                rate = 0;
                System.out.println("[ArenaLab] reached " + status());
                break;
            }
        }
    }

    String status() {
        return String.format(Locale.ROOT, "%s/%s seed=%d mode=%s tick=%d sub=%d speed=%d hp=%d/%d eu=%d/%d cast=%d/%d",
            gold.key, blue.key, seed, mode, duel.tick, duel.slowFrame, rate, duel.left.hp, duel.right.hp,
            duel.left.energy(), duel.right.energy(), duel.left.casting, duel.right.casting);
    }
}
