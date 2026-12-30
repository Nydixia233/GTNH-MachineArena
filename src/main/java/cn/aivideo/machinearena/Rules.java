package cn.aivideo.machinearena;

/** The rules travel with the seed. The four original profiles keep their 0.4.1 replay semantics. */
public enum Rules {
    CLASSIC("经典规则", "classic "),
    TACTICAL("战术对战", ""),
    REWORK("机斗 2.1", "rework ");

    public final String title, prefix;

    Rules(String title, String prefix) {
        this.title = title;
        this.prefix = prefix;
    }

    public Machine[] roster() {
        return this == CLASSIC ? Machine.CLASSICS : Machine.ROSTER;
    }

    public boolean accepts(Machine machine) {
        if (machine == null) return false;
        if (this != CLASSIC) return true;
        for (Machine entry : Machine.CLASSICS) if (entry == machine) return true;
        return false;
    }

    public boolean recovers(int tick, int chill) {
        if (chill <= 0) return true;
        return this == REWORK ? tick % 3 != 0 : tick % 2 == 0;
    }

    public int recoveryTime(int tick, int chill, int remaining) {
        int elapsed = 0;
        while (remaining > 0 && chill - elapsed > 1) {
            elapsed++;
            if (recovers(tick + elapsed, chill - elapsed)) remaining--;
        }
        return elapsed + remaining;
    }

    public int power(Machine machine) {
        if (this == REWORK) return machine.kit.power;
        if (this == TACTICAL && machine == Machine.CRYO) return 17;
        return machine.power;
    }

    public double freezeRange() {
        return this == CLASSIC ? 6.5 : 12.0;
    }

    public String passiveText(Machine machine) {
        if (this == REWORK) return machine.kit.passiveText;
        if (this == TACTICAL && machine.passive == Machine.Passive.DEEP_FREEZE) {
            return "弹道满 12 格，普攻 +" + machine.passive.bonus;
        }
        return machine.passive.description;
    }

    public String skillName(Machine machine) {
        return this == REWORK ? machine.kit.skill : machine.skill.title;
    }

    public int windup(Machine machine) {
        return this == REWORK ? machine.kit.windup : machine.skill.windup;
    }

    public static Rules fromPrefix(String word) {
        if ("rework".equalsIgnoreCase(word)) return REWORK;
        if ("classic".equalsIgnoreCase(word)) return CLASSIC;
        return TACTICAL;
    }
}
