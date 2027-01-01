package cn.aivideo.machinearena;

import java.util.Locale;

/** Dimensions and controller metadata refer to GTNH 2.9.3. Combat stats are local to the arena. */
public enum Machine {
    HAMMER("hammer", "工业锻造锤", new StructureProfile(15555, 5, 9, 5, 60, 2, 7, 1, 'C', "ForgeCasing"),
        2300, 6, 27, 34, 23, 0.36, 1.40, 4, Tactic.PRESS, Passive.TEMPER, Skill.SLAM, Loadout.HAMMER, 0xFFB343),
    CRYO("cryo", "凛冰冷冻机", new StructureProfile(15565, 5, 4, 7, 87, 2, 2, 0, 'B', "AdvancedCryogenicCasing"),
        2100, 4, 16, 23, 27, 0.395, 1.22, 3, Tactic.KITE, Passive.DEEP_FREEZE, Skill.JET, Loadout.CRYO, 0x62E9FF),
    CUTTER("cutter", "工业切割机", new StructureProfile(15540, 9, 4, 3, 83, 2, 2, 0, 'D', "CuttingFactoryFrame"),
        1970, 5, 12, 16, 23, 0.47, 1.14, 2, Tactic.FLANK, Passive.FEED, Skill.SLASH, Loadout.CUTTER, 0x9EFF99),
    ARC("arc", "工业电弧炉", new StructureProfile(15548, 17, 11, 19, 612, 6, 7, 1, 'A', "SolidSteelMachineCasing"),
        2270, 12, 27, 36, 30, 0.29, 1.49, 4, Tactic.GUARD, Passive.FEEDBACK, Skill.ARC, Loadout.ARC, 0xCC9AFF),
    MIXER("mixer", "工业搅拌机", new StructureProfile(15566, 5, 7, 5, 120, 2, 5, 0, 'E', "MixerCasing"),
        2205, 6, 19, 25, 26, 0.398, 1.25, 3, Tactic.PRESS, Passive.MIX, Skill.VORTEX, Loadout.MIXER, 0x34EAC4),
    CENTRIFUGE("centrifuge", "工业离心机", new StructureProfile(15512, 5, 5, 5, 80, 2, 2, 1, 'C', "CentrifugeCasing"),
        2115, 6, 19, 26, 25, 0.398, 1.35, 3, Tactic.FLANK, Passive.SPIN, Skill.DISC, Loadout.CENTRIFUGE, 0xFFDF61),
    WIRE("wire", "工业线缆机", new StructureProfile(15511, 7, 3, 3, 59, 3, 2, 0, 'C', "WireFactoryCasing"),
        2110, 4, 13, 18, 24, 0.42, 1.24, 2, Tactic.FLANK, Passive.TENSION, Skill.SNARE, Loadout.WIRE, 0xFF995D),
    LASER("laser", "高强度激光蚀刻机", new StructureProfile(3004, 5, 5, 5, 77, 2, 4, 0, 'a', "LaserContainmentCasing", "s"),
        2035, 5, 25, 35, 28, 0.37, 2.11, 4, Tactic.KITE, Passive.FOCUS, Skill.ETCH, Loadout.LASER, 0xFF637E);

    public static final Machine[] CLASSICS = { HAMMER, CRYO, CUTTER, ARC };
    public static final Machine[] ROSTER = values();
    final MachineHull hull;

    static {
        for (Machine machine : ROSTER) {
            machine.hull.pairWith(ROSTER);
        }
    }

    public boolean occupied(int x, int y, int z) {
        return hull.occupied(x, y, z);
    }

    public final String key, title;
    public final StructureProfile structure;
    public final Weapon weapon;
    public final Loadout kit;
    public final int controller, width, height, depth, blocks;
    public final int health, armor, power, interval, energyPerHit, color;
    public final Tactic tactic;
    public final Passive passive;
    public final Skill skill;
    public final double reach, speed, shotSpeed, markerRadius, bodyRadius;

    Machine(String key, String title, StructureProfile structure,
            int health, int armor, int power, int interval, double reach, double speed, double shotSpeed,
            int energyPerHit, Tactic tactic, Passive passive, Skill skill, Loadout kit, int color) {
        this.key = key;
        this.title = title;
        this.structure = structure;
        this.weapon = skill.weapon;
        this.kit = kit;
        this.controller = structure.controller;
        this.width = structure.width;
        this.height = structure.height;
        this.depth = structure.depth;
        markerRadius = Math.max(width, depth) * 0.58;
        // Legacy replay radius, spawn spacing and weapon balance. Contact uses the occupied blocks.
        bodyRadius = Math.sqrt(width * width + depth * depth) * 0.5;
        this.blocks = structure.blocks;
        hull = new MachineHull(this);
        this.health = health;
        this.armor = armor;
        this.power = power;
        this.interval = interval;
        this.reach = reach;
        this.speed = speed;
        this.shotSpeed = shotSpeed;
        this.energyPerHit = energyPerHit;
        this.tactic = tactic;
        this.passive = passive;
        this.skill = skill;
        this.color = color;
    }

    public static Machine byName(String name) {
        for (Machine machine : ROSTER) {
            if (machine.key.equalsIgnoreCase(name) || machine.title.equals(name)) return machine;
        }
        return null;
    }

    public double lift(int casting, int windup) {
        if (weapon != Weapon.HAMMER || casting != Duel.SPECIAL) return 0;
        return 1.65 * Math.sin(Math.PI * windup / skill.windup);
    }

    public static Machine byController(int meta) {
        for (Machine machine : ROSTER) {
            if (machine.controller == meta) return machine;
        }
        throw new IllegalArgumentException("未知的对战主控 " + meta);
    }

    public enum Passive {
        TEMPER("回火重击", 8, "每损失 25%% 耐久，下次普攻命中 +%d"),
        DEEP_FREEZE("深冷增压", 2, "相距 6.5 格以上，普攻 +%d"),
        FEED("精密进给", 5, "普攻每命中三次，第三刀 +%d"),
        FEEDBACK("电弧反冲", 12, "扛住大招首击，回射 %d 点电火花"),
        MIX("充分混合", 3, "弹道不超过 10 格，普攻 +%d"),
        SPIN("转子惯性", 2, "普攻连中三次起 +%d，落空重置"),
        TENSION("线芯过载", 4, "每 4 次普攻命中，末次 +%d 并穿甲"),
        FOCUS("透镜预热", 4, "蓄能达到 75 EU，普攻 +%d");

        public final String title, description;
        public final int bonus;

        Passive(String title, int bonus, String description) {
            this.title = title;
            this.bonus = bonus;
            this.description = String.format(Locale.ROOT, description, bonus);
        }
    }

    /** One cast can produce several impacts. A visual beam count never determines the hit count. */
    public enum Skill {
        SLAM(Weapon.HAMMER, "电磁重锤", "落地 %d 点，打断并眩晕 %s 秒", 17, 45, 1, 0, 15, 0.40, 1.80, 4.9),
        JET(Weapon.FROST, "凛冰喷射", "%d 点，击退并减速 %s 秒", 12, 40, 1, 0, 48, 0.86, 1.50, 1.2),
        SLASH(Weapon.BLADE, "并行切割", "三刀各 %d 点，破甲 %s 秒", 9, 16, 3, 4, 60, 0, 1.48, 0.86),
        ARC(Weapon.ARC, "三相电弧", "三弧合击，%d 点真实伤害", 22, 60, 1, 0, 0, 0.32, 1.78, 0.95),
        VORTEX(Weapon.VORTEX, "回流涡旋", "%d 点，卷向搅拌机", 15, 38, 1, 0, 0, -1.12, 1.43, 1.30),
        DISC(Weapon.DISC, "离心双轮", "两轮各 %d 点，将对手向侧面甩开", 12, 23, 2, 7, 0, 0.35, 1.54, 1.05),
        SNARE(Weapon.WIRE, "束缚线网", "%d 点，封锁侧闪 %s 秒", 10, 36, 1, 0, 40, 0.15, 1.56, 0.95),
        ETCH(Weapon.LASER, "贯穿刻印", "%d 点真实伤害，削去 6 EU", 21, 45, 1, 0, 0, 0.25, 2.38, 0.63);

        public final Weapon weapon;
        public final String title, description;
        public final int windup, damage, hits, spacing, effectTicks;
        public final double recoil, shotSpeed, radius;

        Skill(Weapon weapon, String title, String description, int windup, int damage, int hits,
              int spacing, int effectTicks, double recoil, double shotSpeed, double radius) {
            this.weapon = weapon;
            this.title = title;
            String seconds = effectTicks % 20 == 0 ? Integer.toString(effectTicks / 20) : Float.toString(effectTicks / 20f);
            this.description = String.format(Locale.ROOT, description, damage, seconds);
            this.windup = windup;
            this.damage = damage;
            this.hits = hits;
            this.spacing = spacing;
            this.effectTicks = effectTicks;
            this.recoil = recoil;
            this.shotSpeed = shotSpeed;
            this.radius = radius;
        }
    }
}
