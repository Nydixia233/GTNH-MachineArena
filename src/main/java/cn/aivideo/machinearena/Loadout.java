package cn.aivideo.machinearena;

/** Machine duel rework. Reach is measured from the two safe turning circles at contact. */
public enum Loadout {
    HAMMER("重型砸击", 28, 34, 3.6, 12, 17, 1.55, 0, 204,
        1.93, 9, 64, 20, 0.30,
        "电磁重锤", "锁点跃击，正中延长眩晕，追击命中即解控",
        "液压蓄势", "每损失 1/8 耐久，下一锤更远更重", "受击蓄能"),
    CUTTER("左右挥斩", 14, 17, 3.9, 8, 10, 1.8, 2.9, 0,
        2.12, 9, 39, 0, 0,
        "并行超载", "6 秒内攻速 +70%，移速 +35%，刀距 +2.2 格",
        "精密进给", "每三次挥斩或滑切命中，第三刀穿甲", "命中蓄能"),
    CENTRIFUGE("回旋飞盘", 12, 27, 21, 22, 12, 3.8, 0, 0,
        2.12, 10, 53, 0, 0,
        "极限离心", "五盘齐射，回收每盘返还 2～4 EU",
        "转子惯性", "回程命中提速，至多积累三层", "回收蓄能"),
    ARC("脉冲放电", 26, 36, 24, 26, 22, 2.55, 0, 96,
        0, 0, 83, 21, 0.43,
        "三相雷暴", "前两雷封路，第三雷引爆护盾储电",
        "电容反冲", "每损失 1/6 耐久，反击一次", "自然＋受击"),
    CRYO("扇形喷流", 4, 22, 12, 17, 12, 5.2, 0.9, 0,
        2, 10, 55, 0, 0,
        "极寒泄放", "冰场持续 3 秒，降低移速和攻速，加快积寒",
        "脆性断裂", "满八层冻结，下一击碎冰", "喷流蓄能"),
    MIXER("环形搅拌", 8, 12, 4.4, 10, 14, 3.5, 1.2, 0,
        1.87, 9, 70, 16, 0.27,
        "失控涡旋", "持续 4 秒，将对手吸向转子",
        "充分混合", "贴身每层穿甲 2 点，最多四层", "贴身蓄能"),
    WIRE("线缆抽击", 15, 18, 12, 18, 12, 2.55, 1.25, 0,
        2.08, 9, 58, 0, 0,
        "高压输电网", "入网锁定，每半秒放电；出手3次或承伤240挣脱",
        "导电线芯", "抽击叠加导电，电网消耗印记增伤", "抽击蓄能"),
    LASER("脉冲激光", 26, 34, 24, 30, 36, 1.75, 1.1, 0,
        2.38, 10, 60, 0, 0,
        "终极蚀刻", "蓄力 1.8 秒，最后 0.3 秒锁向贯穿",
        "焦点校准", "刻印引爆，远距普攻衰减、大招变宽", "刻印蓄能");

    public static final int ETCH_LOCK = 6;
    public static final int OVERDRIVE = 120;
    public static final int STORM_GAP = 14;
    public final String basic, skill, skillText, passive, passiveText, source;
    public final int power, interval, windup;
    public final double reach, specialReach;
    final int natural, onHit, onLoss;
    final int dashTicks, defenseDelay, guardTicks;
    final double dashSpeed;
    public final double absorption;

    Loadout(String basic, int power, int interval, double reach, double specialReach, int windup,
            double natural, double onHit, int onLoss,
            double dashSpeed, int dashTicks, int defenseDelay, int guardTicks, double absorption,
            String skill, String skillText,
            String passive, String passiveText, String source) {
        this.basic = basic;
        this.power = power;
        this.interval = interval;
        this.reach = reach;
        this.specialReach = specialReach;
        this.windup = windup;
        // Fixed point: 400 units per EU. Accumulate loss fractions before rounding.
        this.natural = (int) Math.round(natural * 20);
        this.onHit = (int) Math.round(onHit * 400);
        this.onLoss = onLoss;
        this.dashSpeed = dashSpeed;
        this.dashTicks = dashTicks;
        this.defenseDelay = defenseDelay;
        this.guardTicks = guardTicks;
        this.absorption = absorption;
        this.skill = skill;
        this.skillText = skillText;
        this.passive = passive;
        this.passiveText = passiveText;
        this.source = source;
    }

    public String technique() {
        switch (this) {
            case HAMMER: return "液压冲锋";
            case LASER: return "横移校准";
            case CUTTER: return "滑步切割";
            case ARC: return "电磁护盾";
            case MIXER: return "强制稳轴";
            case CRYO: return "低温退喷";
            case WIRE: return "锚点回卷";
            case CENTRIFUGE: return "提前收盘";
            default: throw new AssertionError(this);
        }
    }

    public String defense() {
        switch (this) {
            case ARC: return "电磁盾";
            case HAMMER: return "架锤";
            case MIXER: return "稳轴";
            default: return "侧闪";
        }
    }

    public int interval(int boost, int stacks) {
        if (this == CUTTER && boost > 0) return (int) Math.round(interval / 1.7);
        if (this == CENTRIFUGE) return interval - stacks;
        return interval;
    }

    int startBonus() {
        switch (this) {
            case CUTTER: return 12;
            case CENTRIFUGE: return 11;
            case HAMMER: return 7;
            case MIXER: return 5;
            case CRYO: return 6;
            default: return 0;
        }
    }

    public int preparation(int boost, int stacks) {
        return Math.min(8, interval(boost, stacks) / 4);
    }

    public boolean melee() {
        return this == HAMMER || this == CUTTER || this == MIXER;
    }

    public double reach(int boost) {
        return this == CUTTER && boost > 0 ? reach + 2.2 : reach;
    }
}
