package cn.aivideo.machinearena;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** One immutable set per fighter. Only integrated-server lab entities share visual overrides. */
public final class LabTuning {
    private static final Map<Integer, LabTuning> visuals = new ConcurrentHashMap<>();
    private static final LabTuning DEFAULT = new LabTuning(new HashMap<>());
    final int hp, interval, windup, evade, reaction;
    final double damage, speed, turn, charge, knockback;
    public final float volume, pitch;
    public final double size, lifetime;
    public final int tint;

    private LabTuning(Map<String, String> values) {
        hp = integer(values, "hp", 1, 20000);
        interval = integer(values, "interval", 2, 220);
        windup = integer(values, "windup", 1, 120);
        evade = integer(values, "evade", 0, 127);
        reaction = integer(values, "reaction", 0, 100);
        damage = factor(values, "damage", 0, 8);
        speed = factor(values, "speed", 0.1, 2);
        turn = factor(values, "turn", 0.1, 3);
        charge = factor(values, "charge", 0, 10);
        knockback = factor(values, "knockback", 0, 4);
        volume = (float) factor(values, "volume", 0, 2);
        pitch = (float) factor(values, "pitch", 0.5, 2);
        size = factor(values, "size", 0.25, 4);
        lifetime = factor(values, "lifetime", 0.25, 3);
        String color = values.remove("color");
        ArenaLab.require(color == null || color.matches("[0-9a-fA-F]{6}"), "color 需六位 RGB");
        tint = color == null ? -1 : Integer.parseInt(color, 16);
        ArenaLab.require(values.isEmpty(), "未知参数 " + values.keySet());
    }

    private static int integer(Map<String, String> values, String name, int min, int max) {
        String value = values.remove(name);
        if (value == null) return -1;
        int n = Integer.parseInt(value);
        ArenaLab.require(n >= min && n <= max, name + " 越界");
        return n;
    }

    private static double factor(Map<String, String> values, String name, double min, double max) {
        String value = values.remove(name);
        if (value == null) return 1;
        double n = Double.parseDouble(value);
        ArenaLab.require(n >= min && n <= max, name + " 越界");
        return n;
    }

    static LabTuning[] defaults() { return new LabTuning[] { DEFAULT, DEFAULT }; }

    static LabTuning[] parse(List<String> lines) {
        Map<String, String> left = new TreeMap<>(), right = new TreeMap<>();
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] fields = line.split("=", 2);
            ArenaLab.require(fields.length == 2 && fields[0].matches("[gb]\\.[a-z]+"), "参数格式 g.hp=2000");
            String key = fields[0].substring(2);
            Map<String, String> side = line.startsWith("g.") ? left : right;
            ArenaLab.require(side.put(key, fields[1].trim()) == null, "参数重复 " + key);
        }
        return new LabTuning[] { new LabTuning(left), new LabTuning(right) };
    }

    static LabTuning[] load(String name, ArenaLab previous) {
        ArenaLab.require(name.matches("[a-zA-Z0-9_-]{1,48}"), "参数组名无效");
        Path directory = Paths.get("config", "machinearena-lab");
        try {
            List<String> lines = Files.readAllLines(directory.resolve(name + ".properties"), StandardCharsets.UTF_8);
            LabTuning[] next = parse(lines);
            Path history = Files.createDirectories(directory.resolve("history"));
            String record = name + "-" + UUID.randomUUID() + ".properties";
            lines.add(0, "# " + previous.recipe());
            Files.write(history.resolve(record), lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            System.out.println("[ArenaLab] profile " + record);
            return next;
        } catch (IOException ex) {
            throw new IllegalArgumentException("参数文件读写失败 " + name, ex);
        }
    }

    void apply(Duel.Fighter fighter) {
        fighter.motion.tuning = this;
        fighter.hp = fighter.maxHp();
        if (evade >= 0) fighter.motion.evadeIn = evade;
        if (fighter.motion.ricochet || fighter.motion.course != null) {
            fighter.motion.vx *= speed;
            fighter.motion.vz *= speed;
            if (fighter.motion.course != null) fighter.motion.course.tune(speed);
        }
    }

    static void bind(int id, LabTuning tuning) { visuals.put(id, tuning); }
    static void remove(int id) { visuals.remove(id); }
    public static LabTuning visual(int id) { return visuals.getOrDefault(id, DEFAULT); }
    public int maximum(int base) { return hp < 0 ? base : hp; }
    static LabTuning normal() { return DEFAULT; }
}
