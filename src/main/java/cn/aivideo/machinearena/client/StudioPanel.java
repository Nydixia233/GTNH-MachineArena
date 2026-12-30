package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.ArenaUi.*;

import cn.aivideo.machinearena.FilmPlan;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.Rules;
import cn.aivideo.machinearena.Tournament;

/** One cancellable search per open panel. No world or renderer is accessed by its worker. */
final class StudioPanel {
    static final int PAGE = 128;
    final Machine gold, blue;
    final Rules rules;
    private final int first, count;
    private Thread worker;
    private volatile FilmPlan pick;
    private volatile boolean failed;

    StudioPanel(Machine gold, Machine blue, Rules rules, int first, int count) {
        this.gold = gold;
        this.blue = blue;
        this.rules = rules;
        this.first = first;
        this.count = count;
    }

    void start() {
        if (worker != null) return;
        worker = new Thread(() -> {
            try {
                pick = FilmPlan.best(gold, blue, rules, first, count);
            } catch (RuntimeException error) {
                failed = true;
                throw error;
            }
        }, "MachineArena-Scout");
        worker.setDaemon(true);
        worker.start();
    }

    void cancel() {
        if (worker != null) worker.interrupt();
    }

    StudioPanel more() {
        cancel();
        return new StudioPanel(gold, blue, rules, first + count, count);
    }

    boolean ready() { return pick != null; }

    String command(boolean record) {
        return "/dq " + rules.prefix + (record ? "film " : "") + gold.key + " " + blue.key + " " + pick.seed;
    }

    void draw(int x, int mid, int top, int bottom) {
        int w = (mid - x) * 2;
        int h = bottom - top;
        int y = top + h * 2 / 3;
        title("赛事与录制", mid, top - 16, 1.32f, WHITE);
        bezel(x, top, w, y - top, 6, STEEL, 0xFF1F3346, 0xFF091420);
        fill(x + 8, top + 1, w / 2 - 10, 1, GOLD);
        fill(mid + 2, top + 1, w / 2 - 10, 1, BLUE);
        centered(gold.title, mid - w / 4, top + 8, GOLD);
        centered("VS", mid, top + 8, MUTED);
        centered(blue.title, mid + w / 4, top + 8, BLUE);

        int band = (y - top - 46) / 4;
        int line = top + 18 + band / 2;
        FilmPlan result = pick;
        if (result == null) {
            centered(failed ? "筛选中断，请换一组" : "正在模拟 " + count + " 局", mid, line + band, MUTED);
        } else {
            String range = first + " ～ " + (first + count - 1);
            centered(rules.title + "   " + range + "    入选种子  " + result.seed, mid, line, WHITE);
            int bar = line + band;
            plate(x + 7, bar - 3, w - 14, 14, 2, 0x8C0A1520, 0xA30A1520);
            String highlights = "极限闪避 " + result.grazes + "    打断 " + result.interrupts
                + "    同刻命中 " + result.clashes + "    评分 " + result.score();
            centered(highlights, mid, bar, MUTED);
            String budget = "原速 " + FilmPlan.seconds(result.natural) + "s    预计录制 " + FilmPlan.seconds(result.frames) + "s";
            centered(budget, mid, line + band * 2, result.frames > FilmPlan.CEILING ? 0xFFFF8364 : BLUE);
            centered("大招和最后 8.5 秒原速    需另开录屏", mid, line + band * 3, MUTED);
        }
        bezel(x, y + 4, w, bottom - y - 4, 6, STEEL, 0xFF1C2B3B, 0xFF0D1824);
        Glyph.TROPHY.draw(x + 11, y + 12, GOLD);
        label("淘汰赛", x + 28, y + 14, WHITE);
        right(rules == Rules.CLASSIC ? "经典四机  ·  平局换边加赛" : "随机抽签  ·  平局换边加赛",
            x + w - 11, y + 14, MUTED);
        if (h > 219) centered("每场按录制时长播放，赛后从赛程进入下一场", mid, y + 35, MUTED);
    }

    static void bracket(Tournament cup, int x, int mid, int top, int bottom) {
        int w = (mid - x) * 2, h = bottom - top;
        int columns = cup.size == 8 ? 3 : 2;
        int colWidth = (w - 12) / columns;
        int start = top + 41, span = h - 63;
        title(cup.size + " 机淘汰赛", mid, top - 16, 1.36f, WHITE);
        bezel(x, top, w, h, 7, STEEL, 0xFF1C2F42, 0xFF0A131E);
        label(cup.rules.title, x + 10, top + 8, MUTED);
        right("赛事种子  " + cup.seed, x + w - 10, top + 8, MUTED);
        fill(x + 8, top + 22, w - 16, 1, STEEL);
        int col = 0;
        for (int round = cup.size; round >= 2; round /= 2, col++) {
            int bx = x + 10 + col * colWidth;
            int bw = colWidth - 8;
            int games = round / 2;
            int step = span / games;
            int bh = Math.min(38, step - 2);
            centered(Tournament.name(round), bx + bw / 2, top + 28, round == cup.round() ? GOLD : WHITE);
            for (int row = 0; row < games; row++) {
                int index = round + row * 2;
                int cy = start + (2 * row + 1) * span / (2 * games);
                int by = cy - bh / 2;
                boolean current = round == cup.round() && row == cup.bout();
                Machine first = current ? cup.gold() : cup.slot(index);
                Machine second = current ? cup.blue() : cup.slot(index + 1);
                Machine through = cup.slot(index / 2);
                int line = through == null ? STEEL : GOLD;
                if (games > 1) {
                    int parent = start + (2 * (row / 2) + 1) * span / games;
                    fill(bx + bw, cy, 4, 1, line);
                    fill(bx + bw + 3, Math.min(cy, parent), 1, Math.abs(cy - parent) + 1, line);
                    fill(bx + bw + 3, parent, 5, 1, line);
                }
                bezel(bx, by, bw, bh, 3, current ? GOLD : STEEL, current ? 0xFF3E3540 : 0xFF1B2936, INK);
                entrant(first, through, bx, bw, cy - bh / 4 - 4, GOLD);
                entrant(second, through, bx, bw, cy + bh / 4 - 4, BLUE);
            }
        }
        String summary = cup.label();
        if (cup.winner() == null) summary += "     对局种子 " + cup.matchSeed();
        centered(summary, mid, bottom - 15, GOLD);
    }

    private static void entrant(Machine machine, Machine winner, int x, int width, int y, int side) {
        int color = machine == null ? STEEL : winner == null ? side : machine == winner ? GOLD : MUTED;
        fill(x + 4, y + 1, 2, 6, color);
        fitLabel(machine == null ? "待定" : machine.title, x + 9, y, width - 12, color);
    }
}
