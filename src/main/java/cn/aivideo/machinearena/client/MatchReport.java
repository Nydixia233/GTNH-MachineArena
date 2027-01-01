package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.ArenaUi.*;

import cn.aivideo.machinearena.BattleStats;
import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.FilmPlan;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Rules;

/** Detached snapshot. It survives entity cleanup, but never keeps the world alive. */
final class MatchReport {
    final Machine gold, blue;
    final Rules rules;
    final boolean film;
    final String trial;
    final boolean spectator;
    private final int budget;
    private final int seed, result, ticks;
    private final String[] names = { "有效伤害", "普攻命中", "暴击次数", "大招起手", "大招命中段",
        "侧闪避开", "被动触发", "打断大招", "单刻最高伤害", "剩余耐久" };
    private final String[] first, second;

    MatchReport(MachineEntity a, MachineEntity b, boolean spectator) {
        this.spectator = spectator;
        gold = a.kind();
        rules = a.rules();
        if (rules == Rules.REWORK) {
            names[0] = "总伤 / 大招伤害";
            names[1] = "普攻命中段";
            names[5] = "闪避 / 格挡量";
        }
        blue = b.kind();
        result = a.value(RESULT);
        seed = a.value(SEED);
        ticks = a.value(FINISH);
        trial = a.trialPrefix();
        budget = a.filmLength();
        film = budget > 0;
        first = column(a, b);
        second = column(b, a);
    }

    String command(boolean swap, boolean replay, boolean switchSpeed) {
        Machine left = swap ? blue : gold;
        Machine right = swap ? gold : blue;
        String speed = film != switchSpeed ? "film " : "";
        String prefix = trial.isEmpty() ? speed : trial;
        return "/dq " + rules.prefix + prefix + left.key + " " + right.key + (replay ? " " + seed : "");
    }

    private static String accuracy(int hits, int total) {
        if (total == 0) return "—";
        return hits + "/" + total + "  " + Math.round(100f * hits / total) + "%";
    }

    private static String[] column(MachineEntity self, MachineEntity enemy) {
        BattleStats s = self.report();
        String damage = String.valueOf(enemy.kind().health - enemy.value(HP));
        if (self.rules() == Rules.REWORK) damage += " / " + s.skillDamage;
        String defense = String.valueOf(s.dodges);
        if (self.rules() == Rules.REWORK) defense += " / " + s.absorbed;
        if (self.ricochet()) defense = "— / " + s.absorbed;
        return new String[] {
            damage, accuracy(s.basicHits, s.basics),
            String.valueOf(s.criticals), String.valueOf(s.casts), accuracy(s.partHits, s.parts),
            defense, String.valueOf(s.passives), String.valueOf(s.interrupts),
            String.valueOf(s.biggestHit), self.value(HP) + " / " + self.kind().health
        };
    }

    void draw(int mid, int top, int half, int bottom) {
        int w = half * 2;
        int x = mid - half;
        int step = (bottom - top - 51) / names.length;
        int offset = (half + 33) / 2;
        int color = result == Duel.DRAW ? WHITE : result == Duel.WIN ? GOLD : BLUE;
        String verdict = result == Duel.DRAW ? "平局" : result == Duel.WIN ? "金方获胜" : "蓝方获胜";
        bezel(x, top, w, bottom - top, 7, color, 0xFF1D3041, 0xFF0C1621);
        title(verdict, mid, top + 14, 1.35f, color);
        centered(gold.title, mid - offset, top + 10, GOLD);
        centered(blue.title, mid + offset, top + 10, BLUE);
        fill(x + 8, top + 24, half - 10, 1, GOLD);
        fill(mid + 2, top + 24, half - 10, 1, BLUE);
        for (int row = 0; row < names.length; row++) {
            int y = top + 28 + row * step;
            if ((row & 1) == 0) fill(x + 7, y, w - 14, step, 0x80051018);
            int baseline = y + (step - 8) / 2;
            centered(names[row], mid, baseline, MUTED);
            centered(first[row], mid - offset, baseline, row == 9 ? GOLD : WHITE);
            centered(second[row], mid + offset, baseline, row == 9 ? BLUE : WHITE);
        }
        String time = ticks / 1200 + ":" + (ticks / 20 % 60 < 10 ? "0" : "") + ticks / 20 % 60;
        String recording = film ? "   录制 " + FilmPlan.seconds(budget) + "s" : "";
        centered(rules.title + "   战斗 " + time + recording + "   种子 " + seed, mid, bottom - 15, MUTED);
    }
}
