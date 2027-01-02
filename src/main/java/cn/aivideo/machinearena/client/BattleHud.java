package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.MachineEntity.*;
import static cn.aivideo.machinearena.client.ArenaUi.*;

import net.minecraft.client.gui.ScaledResolution;

import org.lwjgl.opengl.GL11;

import cn.aivideo.machinearena.Clash;
import cn.aivideo.machinearena.CombatEvent;
import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.FilmPlan;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Ricochet;
import cn.aivideo.machinearena.Rules;
import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.Loadout;

final class BattleHud {
    private static final String[] CUTS = { "", "第一刀", "第二刀", "第三刀" };
    private static final int INTERRUPT_TICKS = 18;
    private static final int HOT = 0xFFFF8943;
    private static final int BROKEN = 0xFFFF7261;
    private static final int FILM_CLOCK_Y = 50;
    private static final int FILM_CLOCK_HEIGHT = 15;

    private static int scale(ScaledResolution screen) {
        return Math.max(1, Math.min(screen.getScaledWidth() / 470, screen.getScaledHeight() / 286));
    }

    static double headerFraction(ScaledResolution screen) {
        return (FILM_CLOCK_Y + FILM_CLOCK_HEIGHT) * scale(screen) / screen.getScaledHeight_double();
    }

    static void draw(ScaledResolution screen, MachineEntity a, MachineEntity b, float partialTick, boolean focused) {
        beginUi();
        try {
            int width = screen.getScaledWidth();
            int height = screen.getScaledHeight();
            int zoom = scale(screen);
            GL11.glScalef(zoom, zoom, 1);
            width /= zoom;
            height /= zoom;
            int tick = a.value(TIME);
            int result = a.value(RESULT);
            int end = a.value(FINISH);
            float now = tick + a.combatPartial(partialTick);
            float other = b.value(TIME) + b.combatPartial(partialTick);
            float leftBanner = bannerProgress(a, now);
            float rightBanner = bannerProgress(b, other);
            if (leftBanner > 0 || rightBanner > 0) {
                float strength = Math.max(leftBanner, rightBanner);
                int border = Math.round(strength * Math.min(7, height * 0.02f));
                fill(0, 0, width, border, 0xE1080D17);
                fill(0, height - border, width, border, 0xE1080D17);
                float size = Math.min(1.1f, Math.min(width / 710f, height / 390f));
                int y = height - (focused ? Math.round(68 * size) : 52 + Math.round(50 * size));
                banner(a, 0, y, size, leftBanner, true);
                banner(b, width, y, size, rightBanner, false);
            }
            int left = 7, right = width - 7;
            if (!focused) {
                // GTNH's info panel follows GUI scale, while the minimap follows the shorter screen side.
                int gui = screen.getScaleFactor();
                int pixels = (int) Math.round(screen.getScaledWidth_double() * gui);
                int rows = (int) Math.round(screen.getScaledHeight_double() * gui);
                int info = 130 * gui;
                int map = Math.round(Math.min(pixels, rows) * 0.30f) + 24;
                int free = Math.max(1, pixels - info - map);
                // Keep glyphs on integer pixels where possible. Move the clock above the bars before
                // shrinking the text below two physical pixels per GUI unit.
                float unit = Math.min(gui * zoom, Math.max(2, free / 276));
                unit = Math.max(1, Math.min(unit, free / 168f));
                float scale = unit / (gui * zoom);
                GL11.glScalef(scale, scale, 1);
                width = (int) (pixels / unit);
                height = (int) (rows / unit);
                left = (int) Math.ceil(info / unit);
                right = (int) ((pixels - map) / unit);
            }
            int space = Math.max(168, right - left);
            boolean compact = space < 246;
            int gap = compact ? 1 : 30;
            int wing = Math.min(focused ? 218 : 194, space / 2 - gap);
            int half = wing + gap;
            int center = Math.max(left + half, Math.min(width / 2, right - half));
            int top = compact ? 20 : 8;
            bar(a, b, center - half, top, wing, true, now);
            bar(b, a, center + gap, top, wing, false, other);
            clock(center, end < 0 ? tick : end, compact, a);
            if (a.filmLength() > 0 && result == 0) filmClock(a, center, compact);
            if (result != 0) {
                if (compact) GL11.glTranslatef(0, 12, 0);
                verdict(center, a, b, now - end);
            } else if (tick < 14) {
                countdown(center, Math.max(top + 77, height * 27 / 100), tick, partialTick);
            }
        } finally {
            endUi();
        }
    }

    private static void filmClock(MachineEntity a, int center, boolean compact) {
        int frames = a.filmLength();
        int y = compact ? 74 : FILM_CLOCK_Y;
        int color = frames > FilmPlan.CEILING ? BROKEN : BLUE;
        int width = (int) Math.round(58.0 * a.filmElapsed() / frames);
        plate(center - 31, y, 62, FILM_CLOCK_HEIGHT, 3, 0xEF152637, INK);
        centered("录制 " + FilmPlan.seconds(frames) + "s", center, y + 2, color);
        fill(center - 29, y + 12, width, 1, color);
    }

    private static void clock(int center, int tick, boolean compact, MachineEntity actor) {
        int seconds = Math.max(0, tick) / 20;
        boolean hot = tick > Duel.OVERCLOCK;
        int remaining = Math.max(1, (Duel.OVERCLOCK - Math.max(0, tick) + 19) / 20);
        boolean warning = hot || remaining <= 10;
        int rim = warning ? HOT : 0xFF8499AB;
        String time = seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
        String phase = hot ? "超频 ×2" : "距超频 " + remaining + "s";
        if (hot && actor.rules() == Rules.REWORK) {
            int tenths = actor.ricochet() ? (int) Math.floor(10 * Ricochet.multiplier(tick) + 1e-8)
                : 10 + Math.min(17, (tick - Duel.OVERCLOCK) / 40);
            phase = "普攻 ×" + tenths / 10 + "." + tenths % 10;
        }
        if (compact) {
            tab(center - 52, 5, 104, time + "   " + phase, warning ? 0xFFFFBD80 : WHITE, warning);
            return;
        }
        bezel(center - 31, 6, 62, 42, 9, rim, hot ? 0xFF56291A : 0xFF24374A, INK);
        fill(center - 20, 8, 19, 1, GOLD);
        fill(center + 1, 8, 19, 1, BLUE);
        title(time, center, 20, 1.5f, WHITE);
        centered(phase, center, 33, warning ? 0xFFFFBD80 : MUTED);
    }

    private static void bar(MachineEntity actor, MachineEntity rival, int x, int y, int w, boolean left, float now) {
        Machine type = actor.kind();
        int hp = actor.value(HP);
        int color = left ? GOLD : BLUE;
        int accent = type.color | 0xFF000000;
        float age = now - actor.value(HIT);
        boolean defeated = actor.destroyed();
        if (defeated) color = 0xFF8595A0;
        int edge = blend(0xFF576573, color, 48);
        bezel(x, y, w, 39, 6, edge, 0xF41F2E3D, 0xEE0B141F);
        if (age < 7) plate(x + 2, y + 2, w - 4, 35, 4, alpha(0xFFFF693F, (int) (90 * (1 - age / 7))), 0);
        fill(left ? x + 1 : x + w - 3, y + 7, 2, 25, color);
        boolean emblem = w >= 162;
        if (emblem) {
            int badge = left ? x + 6 : x + w - 33;
            boolean charged = actor.value(ENERGY) == Duel.MAX_EU || actor.value(CAST) == Duel.SPECIAL;
            bezel(badge, y + 6, 27, 27, 6, charged ? accent : edge, blend(INK, accent, charged ? 39 : 17), INK);
            Glyph.forMachine(type).draw(badge + 7, y + 13, defeated ? MUTED : accent);
        }
        int lo = x + (left && emblem ? 38 : 7);
        int hi = x + w - (!left && emblem ? 38 : 7);
        int healthColor = !defeated && hp * 5 <= type.health ? BROKEN : color;
        heading(type, hp, lo, hi, y + 4, left, defeated, healthColor);
        healthBar(actor, lo, hi, y + 15, left, age, healthColor);
        if (actor.value(RESULT) == 0 && now >= 0) attackGauge(actor, lo, hi, y + 23, left, color);
        skill(actor, lo, hi, y + 26, left, now, defeated ? MUTED : accent);
        if (now >= 0 && actor.value(RESULT) == 0) {
            indicators(actor, rival, x + 5, y + 40, w - 10, left, now, accent);
        }
    }

    private static void heading(Machine type, int hp, int lo, int hi, int y, boolean left, boolean defeated, int color) {
        // Reserve the largest possible value so a digit dropping off never moves the other labels.
        int nameWidth = font().getStringWidth(type.title);
        int space = hi - lo - nameWidth - font().getStringWidth(String.valueOf(type.health));
        boolean percent = space >= font().getStringWidth("100%") + 16;
        boolean maximum = space >= font().getStringWidth("100%/" + type.health) + 16;
        String points = maximum ? hp + "/" + type.health : String.valueOf(hp);
        int titleInk = defeated ? MUTED : WHITE;
        int pointWidth = font().getStringWidth(points);
        int available = hi - lo - pointWidth - 5;
        fitLabel(type.title, left ? lo : hi - Math.min(available, nameWidth), y, available, titleInk);
        label(points, left ? hi - pointWidth : lo, y, color);
        if (percent) {
            int value = hp * 100 / type.health;
            String text = hp > 0 && value == 0 ? "<1%" : value + "%";
            int divider = left ? lo + nameWidth + 4 : hi - nameWidth - 5;
            fill(divider, y + 1, 1, 7, STEEL);
            int start = left ? divider + 5 : divider - 4 - font().getStringWidth(text);
            label(text, start, y, color == BROKEN ? color : MUTED);
        }
    }

    private static void healthBar(MachineEntity actor, int lo, int hi, int y, boolean left, float age, int color) {
        int hp = actor.value(HP);
        int max = actor.kind().health;
        int length = hi - lo;
        int width = hp == 0 ? 0 : Math.max(1, Math.round(length * hp / (float) max));
        fill(lo - 1, y - 1, length + 2, 9, INK);
        fill(lo, y, length, 7, 0xFF303A45);
        if (age < 14) {
            float trail = Math.min(1, (14 - age) / 10);
            int previous = Math.round(length * (hp + actor.displayedDamage() * trail) / max);
            fill(left ? hi - previous : lo, y, previous, 7, age < 3 ? WHITE : 0xFFEE7854);
        }
        int start = left ? hi - width : lo;
        plate(start, y, width, 7, 0, blend(color, WHITE, 28), blend(color, INK, 24));
        fill(start, y, width, 1, blend(color, WHITE, 60));
        for (int i = 1; i < 10; i++) {
            fill(lo + length * i / 10, y, 1, 7, i == 5 ? 0xAE0A1522 : 0x530A1522);
        }
    }

    private static String seconds(int ticks) {
        int tenths = (ticks + 1) / 2;
        return tenths / 10 + "." + tenths % 10 + "s";
    }

    private static void attackGauge(MachineEntity actor, int lo, int hi, int y, boolean left, int color) {
        if (actor.value(CAST) == Duel.SPECIAL) return;
        boolean aiming = actor.value(CAST) == Duel.NORMAL;
        int preparation = actor.rules() == Rules.REWORK ? actor.kind().kit.preparation(actor.boost(), actor.passiveProgress())
            : Math.min(8, actor.kind().interval / 4);
        int total = Math.max(1, actor.recoveryStart() + preparation);
        int remaining = aiming ? actor.value(WINDUP) : actor.recovery() + preparation;
        int pixels = Math.round((hi - lo) * (1 - remaining / (float) total));
        int tint = actor.value(STUN) > 0 ? STEEL : aiming ? WHITE : color;
        fill(lo, y, hi - lo, 1, 0xFF354554);
        fill(left ? hi - pixels : lo, y, pixels, 1, tint);
    }

    private static String waiting(MachineEntity actor) {
        if (actor.value(STUN) > 0) return "眩晕中";
        if (actor.value(CAST) == Duel.NORMAL) return "普攻中";
        if (actor.recovery() > 0) {
            int remaining = actor.rules().recoveryTime(actor.value(TIME), actor.value(CHILL), actor.recovery());
            return "恢复 " + seconds(remaining);
        }
        if (actor.beyondReach()) return "射程外";
        return actor.waiting() ? "等时机" : "就绪";
    }

    private static String skillPhase(MachineEntity actor, float now) {
        Machine.Skill skill = actor.kind().skill;
        int released = actor.released();
        if (actor.value(CAST) == Duel.SPECIAL) {
            if (actor.rules() == Rules.REWORK) {
                if (skill == Machine.Skill.ARC && released > 0) return "落雷 " + released + "/3";
                if (skill == Machine.Skill.ETCH && actor.value(WINDUP) <= Loadout.ETCH_LOCK) return "锁向 " + seconds(actor.value(WINDUP));
            }
            if (released == 0) return "蓄力 " + seconds(actor.value(WINDUP));
            return skill == Machine.Skill.SLASH ? CUTS[released] : released + "/" + skill.hits;
        }
        if (now - actor.value(INTERRUPT) < INTERRUPT_TICKS) {
            return released == 0 ? "返还 " + Duel.INTERRUPT_REFUND + " EU" : "被打断";
        }
        if (actor.boost() > 0) return "超载 " + seconds(actor.boost());
        Projectile shot = latestSkill(actor);
        if (shot == null) return null;
        if (actor.rules() == Rules.REWORK) return reworkPhase(actor, shot, now);
        if (shot.finished < 0) return skill == Machine.Skill.SLASH ? CUTS[shot.part] : "飞行中";
        if (skill.hits == 1) {
            if (now - shot.finished >= 16) return null;
            return shot.hit ? "命中" : "落空";
        }

        // Blades can arrive out of order. An interrupted cast only counts the shots that left the machine.
        int hits = 0, resolved = 0, last = shot.finished;
        int start = actor.value(CAST_START);
        for (Projectile part : actor.shots()) {
            if (part.part <= 0 || part.fired < start) continue;
            if (part.finished < 0) return "飞行中";
            last = Math.max(last, part.finished);
            resolved++;
            if (part.hit) hits++;
        }
        // Keep a full second to read the tally even if both hits resolved under the interruption notice.
        last = Math.max(last, actor.value(INTERRUPT) + INTERRUPT_TICKS);
        if (resolved != released || now - last >= 20) return null;
        return "命中 " + hits + "/" + released;
    }

    private static String reworkPhase(MachineEntity actor, Projectile shot, float now) {
        int remaining = shot.fired + (int) shot.duration - actor.value(TIME);
        if (shot.holding()) return "通电中";
        if (shot.shape == AttackShape.GRID && shot.finished >= 0) return null;
        if (shot.shape.field()) {
            if (remaining <= 0) return null;
            String name;
            switch (shot.shape) {
                case ELECTRIC: name = "电场"; break;
                case GRID: name = "线网"; break;
                case ICE: name = "冰面"; break;
                default: name = "吸附";
            }
            return name + " " + seconds(remaining);
        }
        if (shot.shape.disc()) {
            boolean outbound = false;
            for (Projectile part : actor.shots()) {
                if (part.part <= 0 || part.fired + part.duration < now) continue;
                if (part.shape == AttackShape.DISC_BACK) return "回收中";
                outbound = true;
            }
            return outbound ? "散射中" : null;
        }
        if (shot.shape == AttackShape.CROSS && shot.finished < 0) return "交叉斩";
        if (shot.finished < 0 || now - shot.finished >= 14) return null;
        return shot.hit ? "命中" : "落空";
    }

    private static void skill(MachineEntity actor, int lo, int hi, int y, boolean left, float now, int accent) {
        String skillName = actor.rules().skillName(actor.kind());
        int nameWidth = font().getStringWidth(skillName);
        int nameX = left ? lo : hi - nameWidth;
        if (actor.value(RESULT) != 0) {
            label(skillName, nameX, y, MUTED);
            return;
        }
        int energy = actor.value(ENERGY);
        boolean casting = actor.value(CAST) == Duel.SPECIAL;
        boolean ready = energy == Duel.MAX_EU;
        float progress = energy / (float) Duel.MAX_EU;
        if (casting) {
            int parts = actor.rules() == Rules.REWORK ? 3 : actor.kind().skill.hits;
            progress = actor.released() > 0 ? actor.released() / (float) parts
                : Math.min(1, (now - actor.value(CAST_START)) / actor.rules().windup(actor.kind()));
        }
        String phase = skillPhase(actor, now);
        if (phase == null && ready) phase = waiting(actor);
        int ink = phase != null || ready ? accent : WHITE;
        if (now - actor.value(INTERRUPT) < INTERRUPT_TICKS) ink = BROKEN;
        if (phase != null && hi - lo < nameWidth + font().getStringWidth(phase) + 4) {
            centered(phase, (lo + hi) / 2, y, ink);
            return;
        }
        if (phase == null) phase = energy + " EU";
        label(skillName, nameX, y, casting || ready || actor.boost() > 0 ? accent : MUTED);
        int valueWidth = font().getStringWidth(phase);
        int room = hi - lo - nameWidth - 4;
        fitLabel(phase, left ? hi - Math.min(valueWidth, room) : lo, y, room, ink);
        int slot = Math.max(font().getStringWidth("蓄力 0.0s"), valueWidth);
        int from = lo + (left ? nameWidth : slot) + 6;
        int to = hi - (left ? slot : nameWidth) - 6;
        int length = to - from;
        if (length < 16) return;
        int charge = Math.round(length * progress);
        fill(from - 1, y + 1, length + 2, 6, INK);
        fill(from, y + 2, length, 4, 0xFF344250);
        fill(left ? to - charge : from, y + 2, charge, 4, casting || ready ? WHITE : accent);
        for (int i = 1; i < 4; i++) fill(from + length * i / 4, y + 2, 1, 4, 0xA3060C13);
    }

    private static void indicators(MachineEntity actor, MachineEntity rival, int x, int y, int w, boolean left, float now, int accent) {
        int stun = actor.value(STUN);
        int chill = actor.value(CHILL);
        int breach = actor.value(BREACH);
        String status = (stun > 0 ? "眩晕 " + seconds(stun) + " " : "")
            + (chill > 0 ? "减速 " + seconds(chill) + " " : "")
            + (breach > 0 ? "破甲 " + seconds(breach) : "")
            + (actor.bound() > 0 ? "束缚 " + seconds(actor.bound()) : "");
        if (actor.bound() > 0) {
            for (Projectile grid : rival.shots()) {
                if (!grid.holding()) continue;
                String escape = "挣脱  攻击 " + grid.struggles + "/" + Projectile.BREAK_ATTACKS
                    + " 或 承伤 " + grid.loss + "/" + Projectile.BREAK_LOSS;
                tab(x, y, w, escape, 0xFFFFCB60, true);
                return;
            }
        }
        int statusWidth = 0;
        if (!status.isEmpty()) {
            status = status.trim();
            int ink = stun > 0 ? BROKEN : chill > 0 ? 0xFF86EEFF : 0xFFFFBD80;
            if (w < 98) {
                tab(x, y, w, status, ink, true);
                return;
            }
            statusWidth = Math.min(w - 46, font().getStringWidth(status) + 12);
            tab(left ? x + w - statusWidth : x, y, statusWidth, status, ink, true);
        }
        int dashWidth = Math.min(w < 140 ? 54 : 68, w - statusWidth - 2);
        int dashX = left ? x : x + w - dashWidth;
        dodge(actor, dashX, y, dashWidth, left);
        int room = w - dashWidth - statusWidth - 4;
        if (room >= 44) {
            passive(actor, left ? dashX + dashWidth + 2 : dashX - 2, y, room, left, now, accent);
        }
    }

    private static void dodge(MachineEntity actor, int x, int y, int width, boolean left) {
        CombatEvent event = actor.latestEvent(15);
        if (event != null && (event.type != CombatEvent.Type.BRACE || actor.reaction() != Clash.Cue.RIPOSTE)) {
            tab(x, y, width, event.label(), 0xFF000000 | event.type.color, true);
            return;
        }
        int technique = actor.techniqueCooldown();
        if (technique >= 0 && actor.hydraulicPhase() == 0 && actor.guard() == 0
                && actor.reaction() == Clash.Cue.NONE && actor.dodge() == 0) {
            String name = actor.kind().kit.technique();
            String text = technique == 0 ? name : name + " " + seconds(technique);
            tab(x, y, width, text, technique == 0 ? 0xFF91F8D1 : MUTED, technique == 0);
            return;
        }
        if (actor.ricochet() || actor.hydraulicPhase() > 0) {
            Clash.Cue cue = actor.reaction();
            if (cue != Clash.Cue.NONE) {
                int tint = actor.kind() == Machine.HAMMER ? 0xFFFFCF65 : 0xFF92F0FF;
                if (cue == Clash.Cue.AIM || cue == Clash.Cue.SNIPE) tint = 0xFFFF8495;
                tab(x, y, width, cue.label, cue == Clash.Cue.MISS ? MUTED : tint, true);
                return;
            }
            int phase = actor.hydraulicPhase();
            String label = phase == 0 ? "惯性巡航" : phase == 7 ? "液压短冲" : "蓄压中";
            tab(x, y, width, label, phase == 0 ? MUTED : 0xFFFFD485, phase != 0);
            return;
        }
        if (actor.guard() > 0) {
            tab(x, y, width, actor.kind().kit.defense() + " " + seconds(actor.guard()), 0xFF8BE6FF, true);
            return;
        }
        if (actor.lastGraze() >= 0 && actor.value(TIME) - actor.lastGraze() < 18) {
            tab(x, y, width, "极限闪避", 0xFF86FFDF, true);
            return;
        }
        int cooldown = actor.dodgeCooldown();
        boolean moving = actor.dodge() > 0;
        boolean locked = actor.value(STUN) > 0 || actor.bound() > 0 || actor.value(CAST) == Duel.SPECIAL;
        String action = "侧闪";
        if (actor.rules() == Rules.REWORK) {
            Loadout kit = actor.kind().kit;
            if (kit == Loadout.ARC) action = "开盾";
            if (kit == Loadout.HAMMER || kit == Loadout.MIXER) action = "防御";
        }
        String text = "可" + action;
        if (moving) text = "侧闪中";
        else if (cooldown > 0) text = action + " " + seconds(cooldown);
        else if (locked) text = "无法" + action;
        int ink = cooldown > 0 || locked ? MUTED : 0xFF91F8D1;
        if (moving) ink = WHITE;
        if (width < 64) {
            tab(x, y, width, text, ink, moving);
            return;
        }
        int dir = left ? 1 : -1;
        int edge = left ? x : x + width;
        int tint = moving ? (left ? GOLD : BLUE) : ink;
        plate(x, y, width, 14, 3, blend(INK, tint, moving ? 34 : 11), 0xED0B141F);
        int arrow = edge + dir * 8;
        chevron(arrow, y + 7, dir, blend(INK, tint, 42));
        chevron(arrow + dir * 5, y + 7, dir, tint);
        centered(text, edge + dir * 42, y + 3, ink);
    }

    private static void passive(MachineEntity actor, int edge, int y, int room, boolean left, float now, int accent) {
        Machine.Passive ability = actor.kind().passive;
        int progress = actor.passiveProgress();
        boolean triggered = now - actor.value(PASSIVE) < 18 && progress == 0;
        if (actor.rules() == Rules.REWORK) {
            Loadout kit = actor.kind().kit;
            String state = kit.passive;
            if (triggered) {
                if (kit == Loadout.CRYO) state = "碎冰";
                if (kit == Loadout.LASER) state = "刻印引爆";
            } else {
                switch (kit) {
                    case HAMMER: state = progress > 0 ? "蓄势 ×" + progress : "液压待命"; break;
                    case CRYO: state = "寒冷 " + progress + "/8"; break;
                    case CUTTER: state = "进给 " + progress + "/3"; break;
                    case ARC: state = progress == 0 ? "反冲待命" : "储电 +" + progress; break;
                    case CENTRIFUGE: state = "转速 " + progress + "/3"; break;
                    case MIXER: state = progress == 4 ? "满速穿甲" : "混合 " + progress + "/4"; break;
                    case WIRE: state = "导电 " + progress + "/3"; break;
                    case LASER: state = "刻印 " + progress + "/3"; break;
                }
            }
            boolean lit = triggered || progress > 0;
            int width = Math.min(room, font().getStringWidth(state) + 12);
            tab(left ? edge : edge - width, y, width, state, lit ? accent : MUTED, lit);
            return;
        }
        boolean feeding = ability == Machine.Passive.FEED || ability == Machine.Passive.TENSION;
        if (!triggered && progress == 0 && !feeding) return;
        String text = ability.title;
        if (feeding) {
            int period = ability == Machine.Passive.TENSION ? 4 : 3;
            String count = (triggered ? period : progress) + "/" + period;
            String shortName = ability == Machine.Passive.TENSION ? "过载" : "进给";
            text = room >= 74 ? text + "  " + count : shortName + " " + count;
        } else if (ability == Machine.Passive.SPIN) {
            text = progress == 3 ? "满转速" : "转速  " + progress + "/3";
        } else if (!triggered) text += "  就绪";
        int width = Math.min(room, font().getStringWidth(text) + 12);
        tab(left ? edge : edge - width, y, width, text, triggered ? accent : MUTED, triggered);
    }

    private static void tab(int x, int y, int w, String text, int ink, boolean active) {
        plate(x, y, w, 14, 3, active ? blend(INK, ink, 26) : 0xE811202B, 0xF40C1119);
        fill(x + 4, y, w - 8, 1, active ? ink : STEEL);
        int length = Math.min(w - 8, font().getStringWidth(text));
        fitLabel(text, x + (w - length) / 2, y + 3, length, ink);
    }

    private static boolean wasInterrupted(MachineEntity actor) {
        return actor.value(INTERRUPT) >= actor.value(CAST_START);
    }

    private static Projectile latestSkill(MachineEntity actor) {
        Projectile latest = null;
        for (Projectile shot : actor.shots()) {
            if (shot.part > 0 && shot.fired >= actor.value(CAST_START)) latest = shot;
        }
        return latest;
    }

    private static float bannerProgress(MachineEntity actor, float now) {
        int start = actor.value(CAST_START);
        if (start < 0) return 0;
        Projectile shot = latestSkill(actor);
        int end = start;
        if (wasInterrupted(actor)) end = actor.value(INTERRUPT);
        else if (actor.rules() == Rules.REWORK) {
            end = start + actor.kind().kit.windup + 4;
            if (actor.kind().kit == Loadout.ARC) end += Loadout.STORM_GAP * 2;
            if (actor.value(FINISH) >= 0) end = Math.min(end, actor.value(FINISH));
        }
        else if (actor.value(CAST) == Duel.SPECIAL || (shot != null && shot.finished < 0)) end = actor.value(TIME);
        else if (shot != null) end = shot.finished;
        else if (actor.value(FINISH) >= 0 && actor.value(FINISH) - start <= actor.kind().skill.windup) {
            end = actor.value(FINISH);
        }
        float ramp = Math.min(now - start, end + 13 - now);
        if (ramp <= 0) return 0;
        return 1 - (float) Math.pow(Math.max(0, 1 - ramp / 5), 3);
    }

    /** Mirror the machined plate but leave the sprite and the lettering facing the viewer. */
    private static void banner(MachineEntity actor, int edge, int y, float scale, float progress, boolean left) {
        if (progress <= 0) return;
        Machine type = actor.kind();
        boolean interrupted = wasInterrupted(actor);
        int ink = interrupted ? BROKEN : type.color | 0xFF000000;
        int dir = left ? 1 : -1;
        GL11.glPushMatrix();
        GL11.glTranslatef(edge - dir * (1 - progress) * 248 * scale, y, 0);
        GL11.glScalef(scale * dir, scale, 1);
        glow(90, 24, 175, 47, alpha(ink, 75));
        slash(-24, -2, 231, 52, 20, INK, INK);
        slash(-24, 0, 229, 48, 19, alpha(ink, 250), blend(ink, INK, 24));
        slash(-24, 1, 227, 46, 18, blend(INK, ink, 12), 0xFB060C15);
        slash(-24, 3, 74, 42, 17, blend(INK, ink, 28), blend(INK, ink, 12));
        slash(51, 3, 1, 42, 17, alpha(WHITE, 185), alpha(ink, 119));
        slash(193, 3, 7, 42, 17, blend(ink, WHITE, 52), ink);
        stripes(209, 0, 48, 1, ink);
        fill(0, 3, 147, 1, alpha(WHITE, 128));
        fill(45, 44, 142, 1, alpha(ink, 118));
        glow(106, 42, 106, 12, alpha(ink, 86));
        GL11.glScalef(dir, 1, 1);
        if (interrupted) {
            title("§l打断", dir * 32, 24, 2.0f, 0xFFFFEDE9);
        } else {
            GL11.glPushMatrix();
            GL11.glTranslatef(dir * 32 - 13, 11, 0);
            GL11.glScalef(2, 2, 1);
            Glyph.forMachine(type).draw(0, 0, ink);
            GL11.glPopMatrix();
        }
        String name = "§o§l" + actor.rules().skillName(type);
        int width = font().getStringWidth(name);
        float size = Math.min(3.2f, 122f / width);
        GL11.glPushMatrix();
        GL11.glTranslatef(dir * 128 - width * size / 2, 24 - 4 * size, 0);
        GL11.glScalef(size, size, 1);
        font().drawString(name, 0, 1, INK);
        GL11.glTranslatef(0, 0.56f, 0);
        font().drawString(name, 0, 0, interrupted ? STEEL : blend(ink, WHITE, 14));
        GL11.glTranslatef(0, -0.56f, 0);
        font().drawString(name, 0, 0, interrupted ? MUTED : WHITE);
        GL11.glPopMatrix();
        if (interrupted) {
            fill(dir * 128 - 62, 24, 124, 2, BROKEN);
        }
        GL11.glPopMatrix();
    }

    private static void countdown(int x, int y, int tick, float partialTick) {
        if (tick < 0) {
            int count = (19 - tick) / 20;
            double remaining = (-tick - partialTick) / 20 - count + 1;
            glow(x, y, 34, 34, 0xA0000812);
            plate(x - 16, y - 16, 32, 32, 9, 0xED263343, 0xED0C141E);
            arc(x, y, 20, 20, 2, 0, TAU, 0x90243340);
            arc(x, y, 20, 20, 2, -Math.PI / 2, remaining * Math.PI, BLUE);
            arc(x, y, 20, 20, 2, -Math.PI / 2 - remaining * Math.PI, remaining * Math.PI, GOLD);
            title(Integer.toString(count), x, y, 2.2f + (float) Math.pow(remaining, 6) * 0.4f, WHITE);
        } else {
            int distance = 33 + tick / 2;
            stripes(x - distance, y - 6, 12, -1, GOLD);
            stripes(x + distance, y - 6, 12, 1, BLUE);
            plate(x - 31, y - 13, 62, 26, 7, 0xE6233142, 0xEC0A111C);
            title("开战", x, y, 1.75f, WHITE);
        }
    }

    private static void verdict(int x, MachineEntity a, MachineEntity b, float age) {
        int result = a.value(RESULT);
        int color = result == Duel.WIN ? GOLD : result == Duel.LOSS ? BLUE : WHITE;
        String winner = result == Duel.DRAW ? "平局" : result == Duel.WIN
            ? "金方获胜    " + a.kind().title : "蓝方获胜    " + b.kind().title;
        int y = 57 - (int) (7 * Math.pow(Math.max(0, 1 - age / 7), 2));
        int half = Math.max(54, font().getStringWidth(winner) / 2 + 25);
        stripes(x - half - 3, y + 6, 11, -1, color);
        stripes(x + half + 3, y + 6, 11, 1, color);
        bezel(x - half, y, half * 2, 23, 6, color, blend(0xFF182431, color, 17), 0xFF0A111A);
        int first = x - (font().getStringWidth(winner) + 19) / 2;
        Glyph.TROPHY.draw(first, y + 5, color);
        label(winner, first + 19, y + 8, WHITE);
        String seed = "对局种子  " + a.value(SEED);
        int tab = font().getStringWidth(seed) / 2 + 8;
        plate(x - tab, y + 23, tab * 2, 14, 3, 0xF41B2B3A, 0xDF0F1924);
        centered(seed, x, y + 26, 0xFFE0EDF3);
    }
}
