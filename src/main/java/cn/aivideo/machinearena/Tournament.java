package cn.aivideo.machinearena;

import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

/** Seeded single elimination. Only the owner server advances the bracket. */
public final class Tournament {
    public final Rules rules;
    public final int size, seed;
    private final Machine[] slots;
    private int round, bout, draws, played;
    private boolean playing;

    public Tournament(Rules rules, int size, int seed) {
        if ((size != 4 && size != 8) || size > rules.roster().length) {
            throw new IllegalArgumentException("当前规则不支持该参赛数");
        }
        this.rules = rules;
        this.size = size;
        this.seed = seed;
        round = size;
        slots = new Machine[2 * size];
        Machine[] entrants = rules.roster().clone();
        Collections.shuffle(Arrays.asList(entrants), new Random(seed));
        System.arraycopy(entrants, 0, slots, size, size);
    }

    // The leaves at size..2*size-1 are the initial draw. Winners occupy their parent.
    public Machine slot(int index) { return slots[index]; }
    public Machine winner() { return slots[1]; }
    public int round() { return round; }
    public int bout() { return bout; }
    public int draws() { return draws; }
    public int played() { return played; }
    public boolean playing() { return playing; }
    public int matchSeed() { return seed + played; }
    public Machine gold() { return slots[round + bout * 2 + draws % 2]; }
    public Machine blue() { return slots[round + bout * 2 + 1 - draws % 2]; }

    public static String name(int round) {
        if (round == 8) return "八进四";
        if (round == 4) return "半决赛";
        return "决赛";
    }

    public String label() {
        if (winner() != null) return "冠军  " + winner().title;
        return name(round) + (round > 2 ? "  " + (bout + 1) + "/" + (round / 2) : "")
            + (draws == 0 ? "" : "  加赛 " + draws);
    }

    void start() {
        if (playing || winner() != null) throw new IllegalStateException("当前场次无法开赛");
        playing = true;
    }

    void finish(int result) {
        if (!playing || result < Duel.WIN || result > Duel.DRAW) throw new IllegalStateException("无效赛果");
        playing = false;
        played++;
        if (result == Duel.DRAW) {
            draws++;
            return;
        }
        slots[round / 2 + bout] = result == Duel.WIN ? gold() : blue();
        draws = 0;
        if (++bout == round / 2) {
            bout = 0;
            round /= 2;
        }
    }

    /** Fixed-size state for the owner's menu, including a draw pending a rematch. */
    int[] snapshot() {
        int[] data = new int[7 + slots.length];
        data[0] = rules == Rules.REWORK ? 2 : rules == Rules.CLASSIC ? 1 : 0;
        data[1] = seed;
        data[2] = round;
        data[3] = bout;
        data[4] = draws;
        data[5] = played;
        data[6] = playing ? 1 : 0;
        for (int i = 1; i < slots.length; i++) data[7 + i] = slots[i] == null ? 0 : slots[i].controller;
        return data;
    }

    static Tournament restore(int[] data) {
        Rules rules = data[0] == 2 ? Rules.REWORK : data[0] == 1 ? Rules.CLASSIC : Rules.TACTICAL;
        Tournament cup = new Tournament(rules, (data.length - 7) / 2, data[1]);
        cup.round = data[2];
        cup.bout = data[3];
        cup.draws = data[4];
        cup.played = data[5];
        cup.playing = data[6] == 1;
        for (int i = 1; i < cup.slots.length; i++) {
            cup.slots[i] = data[7 + i] == 0 ? null : Machine.byController(data[7 + i]);
        }
        return cup;
    }
}
