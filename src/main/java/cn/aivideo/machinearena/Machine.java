package cn.aivideo.machinearena;

import java.util.Locale;

/** Dimensions and controller metadata refer to GTNH 2.9.3. Combat stats are local to the arena. */
public enum Machine {
    HAMMER("hammer", "工业锻造锤", 15555, 5, 9, 5, 60,
        2300, 6, 27, 34, 23, 0.36, 1.40, 4, Passive.TEMPER, Skill.SLAM, 0xFFB343),
    CRYO("cryo", "凛冰冷冻机", 15565, 5, 4, 7, 87,
        2100, 4, 16, 23, 27, 0.395, 1.22, 3, Passive.DEEP_FREEZE, Skill.JET, 0x62E9FF),
    CUTTER("cutter", "工业切割机", 15540, 9, 4, 3, 83,
        1970, 5, 12, 16, 23, 0.47, 1.14, 2, Passive.FEED, Skill.SLASH, 0x9EFF99),
    ARC("arc", "工业电弧炉", 15548, 17, 11, 19, 612,
        2270, 12, 27, 36, 30, 0.29, 1.49, 4, Passive.FEEDBACK, Skill.ARC, 0xCC9AFF);

    public static final Machine[] ROSTER = values();
    public final String key, title;
    public final int controller, width, height, depth, blocks;
    public final int health, armor, power, interval, energyPerHit, color;
    public final Passive passive;
    public final Skill skill;
    public final double reach, speed, shotSpeed, markerRadius, bodyRadius;

    Machine(String key, String title, int controller, int width, int height, int depth, int blocks,
            int health, int armor, int power, int interval, double reach, double speed, double shotSpeed,
            int energyPerHit, Passive passive, Skill skill, int color) {
        this.key = key;
        this.title = title;
        this.controller = controller;
        this.width = width;
        this.height = height;
        this.depth = depth;
        markerRadius = Math.max(width, depth) * 0.58;
        // Turning a full-size structure must never sweep its corners through the rail or its rival.
        bodyRadius = Math.sqrt(width * width + depth * depth) * 0.5;
        this.blocks = blocks;
        this.health = health;
        this.armor = armor;
        this.power = power;
        this.interval = interval;
        this.reach = reach;
        this.speed = speed;
        this.shotSpeed = shotSpeed;
        this.energyPerHit = energyPerHit;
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
        if (skill != Skill.SLAM || casting != Duel.SPECIAL) return 0;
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
        FEEDBACK("电弧反冲", 12, "扛住大招首击，回射 %d 点电火花");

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
        SLAM("电磁重锤", "落地 %d 点，打断并眩晕 %s 秒", 17, 45, 1, 0, 15, 0.40, 1.80, 4.9),
        JET("凛冰喷射", "%d 点，击退并减速 %s 秒", 12, 40, 1, 0, 48, 0.86, 1.50, 1.2),
        SLASH("并行切割", "三刀各 %d 点，破甲 %s 秒", 9, 16, 3, 4, 60, 0, 1.48, 0.86),
        ARC("三相电弧", "三弧合击，%d 点真实伤害", 22, 60, 1, 0, 0, 0.32, 1.78, 0.95);

        public final String title, description;
        public final int windup, damage, hits, spacing, effectTicks;
        public final double recoil, shotSpeed, radius;

        Skill(String title, String description, int windup, int damage, int hits,
              int spacing, int effectTicks, double recoil, double shotSpeed, double radius) {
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
