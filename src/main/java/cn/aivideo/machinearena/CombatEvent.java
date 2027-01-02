package cn.aivideo.machinearena;

import java.util.Arrays;

/** Short-lived, confirmed spectator events. In particular a cast is not a hit. */
public final class CombatEvent {
    public enum Type {
        BRACE("冲锋格挡", 0xFFE697), REFRACT("折光卸力", 0x73ECFF),
        SIDECUT("横切脱离", 0x9BFF7C), CAPACITOR("电容储能", 0xCCADFF),
        RETURN_FIRE("反放电", 0xE6B7FF), INSULATE("首雷抗扰", 0xB7BCFF),
        RESIST("抵抗打断", 0xEFE4FF), LOCK("强化稳轴", 0x42E7C1),
        ABSORB("锁轴卸力", 0x9CFFE0), ARMOR("凝结冰甲", 0x80EDFF),
        SHATTER("冰甲破裂", 0xCCF7FF), REEL("断网收索", 0xFFC07A),
        RECALL("提前收盘", 0xFDCD7C), INTERCEPT("回盘拦截", 0xFFE170),
        FRAY("钢索磨损", 0xACF5FF), SEVER("飞盘断索", 0xFF7040),
        SNARE("电网锁定", 0xFFBD37), ESCAPE("挣脱电网", 0x8DEEFF),
        CALIBRATE("横移校准", 0x8DEEFF), GLIDE("滑步切割", 0xBAFF90),
        SHIELD("电磁护盾", 0xBD98FF), VENT("低温退喷", 0x8DEEFF),
        DISCHARGE("储电引爆", 0xCA93FF), BRITTLE("冻结", 0x9DEFFF),
        FRACTURE("碎冰", 0xDEFFFF), RUSH("液压冲锋", 0xFFCA82);

        public final String label;
        public final int color;

        Type(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    private static final Type[] TYPES = Type.values();
    public static final CombatEvent[] EMPTY = new CombatEvent[0];
    public static final int KEEP = 16;
    public final Type type;
    public final int tick, saved;
    public final double x, z;

    CombatEvent(Type type, int tick, int saved, double x, double z) {
        this.type = type;
        this.tick = tick;
        this.saved = saved;
        this.x = x;
        this.z = z;
    }

    public String label() {
        return saved > 0 ? type.label + " " + saved : type.label;
    }

    // The same immutable list can be reused by successive frames until its next change.
    static CombatEvent[] append(CombatEvent[] events, CombatEvent event) {
        int start = Math.max(0, events.length - 5);
        while (start < events.length && events[start].tick + KEEP <= event.tick) start++;
        CombatEvent[] next = Arrays.copyOfRange(events, start, events.length + 1);
        next[next.length - 1] = event;
        return next;
    }

    void write(StringBuilder out) {
        out.append('~').append(type.ordinal()).append(',').append(tick).append(',').append(saved)
            .append(',').append((float) x).append(',').append((float) z);
    }

    static CombatEvent[] read(String text) {
        String[] records = text.split("~");
        CombatEvent[] result = new CombatEvent[records.length];
        for (int i = 0; i < records.length; i++) {
            String[] fields = records[i].split(",");
            result[i] = new CombatEvent(TYPES[Integer.parseInt(fields[0])], Integer.parseInt(fields[1]),
                Integer.parseInt(fields[2]), Double.parseDouble(fields[3]), Double.parseDouble(fields[4]));
        }
        return result;
    }
}
