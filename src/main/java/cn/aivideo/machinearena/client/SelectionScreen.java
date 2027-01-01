package cn.aivideo.machinearena.client;

import static cn.aivideo.machinearena.client.ArenaUi.*;

import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.Machine;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Ricochet;
import cn.aivideo.machinearena.Rules;
import cn.aivideo.machinearena.Tournament;

final class SelectionScreen extends GuiScreen {
    private static final Machine[] choices = { Machine.HAMMER, Machine.CRYO };
    private static final float TILT = 17;
    private static final float PREVIEW_YAW = 32;
    private static final double COS = Math.cos(Math.toRadians(TILT));
    private static final double SIN = Math.sin(Math.toRadians(TILT));
    private static final int GAP = 7;

    private final ArenaClient client;
    private final Random random = new Random();
    private final float[] angles = { PREVIEW_YAW, -PREVIEW_YAW };
    private final long[] switched = new long[2];
    private int zoom, center, top, bottom, bayWidth, viewBottom;
    private int dragging = -1, lastX;
    private GuiButton start, back;
    private boolean showingReport;
    private GuiButton reportButton;
    private GuiButton ruleButton;
    private StudioPanel studio;
    private Tournament bracket;

    SelectionScreen(ArenaClient client, MachineEntity left, MachineEntity right, boolean showReport) {
        this.client = client;
        studio = client.scout;
        client.scout = null;
        if (studio != null) {
            choices[0] = studio.gold;
            choices[1] = studio.blue;
            client.rules = studio.rules;
        }
        showingReport = showReport && client.report != null && studio == null;
        if (!showingReport && studio == null && !client.fighting()) bracket = client.cup;
        if (client.fighting()) {
            client.rules = left.rules();
            choices[0] = left.kind();
            choices[1] = right.kind();
        }
        for (int i = 0; i < choices.length; i++) {
            if (!client.rules.accepts(choices[i])) choices[i] = client.rules.roster()[i];
        }
    }

    private int bayX(int side) {
        return side == 0 ? center - bayWidth - GAP : center + GAP;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        zoom = Math.max(1, Math.min(width / 470, height / 286));
        int w = width / zoom, h = height / zoom;
        center = w / 2;
        bayWidth = Math.min(224, (w - 38) / 2);
        int panelHeight = Math.min(267, h - 76);
        top = (h - panelHeight - 5) / 2;
        bottom = top + panelHeight;
        viewBottom = bottom - (bayWidth < 188 ? 101 : 91);
        if (bracket != null) {
            boolean finished = bracket.winner() != null;
            String next = finished ? "原签重开" : bracket.draws() > 0 ? "换边加赛" : "下一场";
            int bw = (2 * (bayWidth + GAP) - 12) / 4;
            int x = bayX(0);
            buttonList.add(new Key(finished ? 24 : 22, x, bottom + 7, bw, 24, next));
            GuiButton results = new Key(9, x + bw + 4, bottom + 7, bw, 24, "上局战报");
            results.enabled = client.report != null;
            buttonList.add(results);
            buttonList.add(new Key(23, x + 2 * (bw + 4), bottom + 7, bw, 24, "退出赛事"));
            buttonList.add(new Key(finished ? 21 : 27, x + 3 * (bw + 4), bottom + 7, bw, 24,
                finished ? "返回选机" : "关闭"));
            return;
        }
        if (studio != null) {
            studio.start();
            int x = bayX(0), panelWidth = (bayWidth + GAP) * 2;
            int split = top + (bottom - top) * 2 / 3;
            int bw = (panelWidth - 26) / 3;
            for (int i = 0; i < 3; i++) {
                String label = i == 0 ? "下一组" : i == 1 ? "原速开赛" : "录制开赛";
                buttonList.add(new Key(16 + i, x + 9 + (bw + 4) * i, split - 26, bw, 19, label));
            }
            int half = (panelWidth - 22) / 2;
            buttonList.add(new Key(19, x + 9, bottom - 26, half, 19, "四机赛"));
            GuiButton eight = new Key(20, x + 13 + half, bottom - 26, half, 19, "八机赛");
            eight.enabled = client.rules != Rules.CLASSIC;
            buttonList.add(eight);
            buttonList.add(new Key(21, center - 59, bottom + 7, 118, 24, "返回选机"));
            return;
        }
        if (showingReport) {
            if (client.report.spectator) {
                buttonList.add(new Key(13, center - 58, bottom + 7, 116, 24, "返回选机"));
                return;
            }
            Tournament cup = client.cup;
            if (cup != null && cup.winner() == null) {
                buttonList.add(new Key(25, center - 58, bottom + 7, 116, 24, "返回赛程"));
                return;
            }
            int buttonWidth = (2 * (bayWidth + GAP) - 16) / 5;
            String[] labels = { "重放本局", "换边对战", "再来一局", "返回选机", !client.report.trial.isEmpty() ? "原速重放" : client.report.film ? "原速重放" : "录制本局" };
            for (int i = 0; i < labels.length; i++) {
                buttonList.add(new Key(i == 4 ? 26 : 10 + i, bayX(0) + i * (buttonWidth + 4), bottom + 7,
                    buttonWidth, 24, labels[i]));
            }
            return;
        }
        ruleButton = new Key(14, center - 32, top - 26, 64, 19, client.rules.title);
        buttonList.add(ruleButton);
        reportButton = new Key(9, center + 3, top - 26, 64, 19, "上局战报");
        reportButton.visible = client.report != null && !client.fighting();
        buttonList.add(reportButton);
        for (int side = 0; side < 2; side++) {
            int x = bayX(side);
            buttonList.add(new Key(side * 2, x + 5, top + 5, 23, 18, ""));
            buttonList.add(new Key(side * 2 + 1, x + bayWidth - 28, top + 5, 23, 18, ""));
        }
        int y = bottom + 7;
        int sideWidth = Math.round(bayWidth * 0.46f);
        buttonList.add(new Key(4, bayX(0), y, sideWidth, 24, "随机配对"));
        int middle = bayWidth - sideWidth - 2;
        start = new Key(5, center - middle - 3, y, middle, 24, "开始对战");
        buttonList.add(start);
        buttonList.add(new Key(15, center + 3, y, middle, 24, "赛事录制"));
        back = new Key(6, bayX(1) + bayWidth - sideWidth, y, sideWidth, 24, "返回");
        buttonList.add(back);
        buttonList.add(new Key(7, bayX(1) + bayWidth - 76, top - 26, 76, 19, "精简观战"));
        buttonList.add(new Key(8, bayX(0), top - 26, 76, 19, client.mode().title));
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void onGuiClosed() {
        if (studio != null) studio.cancel();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTick) {
        drawGradientRect(0, 0, width, height, 0xD408101B, 0xEE060B12);
        beginUi();
        try {
            GL11.glScalef(zoom, zoom, 1);
            mouseX /= zoom;
            mouseY /= zoom;
            int y = top - 17;
            Tournament current = client.cup;
            if (bracket != null && bracket != current) {
                bracket = client.fighting() ? null : current;
                initGui();
            }
            if (bracket != null) {
                StudioPanel.bracket(bracket, bayX(0), center, top, bottom);
                super.drawScreen(mouseX, mouseY, partialTick);
                return;
            }
            if (studio != null) {
                studio.draw(bayX(0), center, top, bottom);
                for (Object item : buttonList) {
                    GuiButton button = (GuiButton) item;
                    if (button.id == 17 || button.id == 18) button.enabled = studio.ready();
                }
                super.drawScreen(mouseX, mouseY, partialTick);
                return;
            }
            if (showingReport) {
                title(client.report.spectator ? "旁观战报" : "对战报告", center, y, 1.5f, WHITE);
                client.report.draw(center, top, bayWidth + GAP, bottom);
                super.drawScreen(mouseX, mouseY, partialTick);
                return;
            }
            reportButton.visible = client.report != null && !client.fighting();
            ruleButton.enabled = !client.fighting();
            ruleButton.xPosition = center - (reportButton.visible ? 67 : 32);
            if (bayWidth > 150 && !reportButton.visible) {
                stripes(center - 51, y - 4, 9, -1, GOLD);
                stripes(center + 51, y - 4, 9, 1, BLUE);
            }
            boolean loadedLeft = bay(0, mouseX, mouseY, partialTick);
            boolean loadedRight = bay(1, mouseX, mouseY, partialTick);
            versus((top + 28 + viewBottom) / 2);
            boolean fighting = client.fighting();
            start.enabled = fighting || (loadedLeft && loadedRight);
            start.displayString = fighting ? "继续观战" : "开始对战";
            if (client.watching()) back.displayString = "退出旁观";
            else if (client.canWatch()) back.displayString = "旁观";
            else back.displayString = fighting ? "结束本场" : "返回";
            for (Object item : buttonList) {
                GuiButton button = (GuiButton) item;
                if (button.id < 5 || button.id == 15) button.enabled = !fighting;
            }
            super.drawScreen(mouseX, mouseY, partialTick);
        } finally {
            endUi();
        }
    }

    private void versus(int y) {
        glow(center, y, 23, 23, 0x99000000);
        bezel(center - 15, y - 15, 30, 30, 9, 0xFF92A2AD, 0xFF303F50, 0xFF0A111C);
        fill(center - 15, y - 5, 2, 10, GOLD);
        fill(center + 13, y - 5, 2, 10, BLUE);
        title("VS", center, y, 1.35f, WHITE);
    }

    private boolean ricochet() {
        return Ricochet.applies(choices[0], choices[1], client.rules);
    }

    private boolean bay(int side, int mouseX, int mouseY, float partialTick) {
        Machine type = choices[side];
        int x = bayX(side);
        int mid = x + bayWidth / 2;
        int ink = side == 0 ? GOLD : BLUE;
        int viewTop = top + 27, viewHeight = viewBottom - viewTop;
        int viewY = viewTop + viewHeight / 2;
        bezel(x, top, bayWidth, bottom - top, 7, blend(STEEL, ink, 50), 0xFF233344, 0xFF0E1721);
        plate(x + 3, top + 3, bayWidth - 6, 23, 4, blend(0xFF162430, ink, 21), 0xFF15202D);
        fill(x + 32, top + 2, bayWidth - 64, 1, ink);
        float titleScale = Math.min(1.32f, (bayWidth - 60f) / font().getStringWidth(type.title));
        title(type.title, mid, top + 14, titleScale, WHITE);

        plate(x + 3, viewTop, bayWidth - 6, viewHeight, 0, 0xFF09111A, 0xFF1E2C39);
        glow(mid, viewY, bayWidth * 0.48, viewHeight * 0.62, alpha(ink, 54));
        grid(x + 4, viewTop, bayWidth - 8, viewHeight, ink);
        MachineModel model = MachineModel.get(type);
        if (model == null) {
            centered("结构加载失败", mid, viewY - 4, 0xFFFF9571);
        } else {
            preview(side, type, model, mid, viewY, viewHeight, partialTick, ink);
        }

        boolean hover = mouseX >= x + 7 && mouseX < x + bayWidth - 7
            && mouseY >= viewTop && mouseY < viewBottom;
        String size = type.width + "×" + type.height + "×" + type.depth + "   " + type.blocks + " 格";
        String speed = "普攻 " + type.interval / 20f + " 秒   射程 " + type.reach + " 格";
        if (bayWidth >= 188) {
            size += "     按住左键拖动旋转";
            speed += "   命中 +" + type.energyPerHit + " EU";
        } else {
            size += "   拖动旋转";
            speed = type.interval / 20f + " 秒/次    " + type.reach + " 格";
        }
        if (client.rules == Rules.TACTICAL) speed = type.tactic.title + "   " + speed;
        if (client.rules == Rules.REWORK) {
            boolean bouncing = ricochet();
            int interval = bouncing ? Ricochet.BASIC_INTERVAL : type.kit.interval;
            speed = type.kit.basic + "  " + interval / 20f + " 秒/次   " + type.kit.source;
            if (bouncing) {
                speed += type == Machine.HAMMER ? "   短冲格挡后反锤" : "   满印近挡远狙";
            } else if (type.kit.absorption > 0) {
                speed += "   " + type.kit.defense() + "减伤" + Math.round(type.kit.absorption * 100) + "%";
            }
        }
        String info = hover ? size : speed;
        int room = bayWidth - 10;
        fitLabel(info, mid - Math.min(room, font().getStringWidth(info)) / 2,
            viewBottom + 3, room, hover ? ink : MUTED);
        stats(type, x);
        skill(type, x);
        return model != null;
    }

    private void preview(int side, Machine type, MachineModel model, int cx, int cy, int h,
                         float partialTick, int ink) {
        double angle = Math.toRadians(angles[side]);
        double cos = Math.abs(Math.cos(angle)), sin = Math.abs(Math.sin(angle));
        double span = type.width * cos + type.depth * sin;
        double depth = type.depth * cos + type.width * sin;
        double fit = Math.min((bayWidth - 40) / span, (h - 12) / (type.height * COS + depth * SIN));
        double progress = Math.min(1, (Minecraft.getSystemTime() - switched[side]) / 190.0);
        double scale = fit * (1 - 0.12 * Math.pow(1 - progress, 3));
        double floor = cy + type.height * COS * scale / 2;
        double rx = Math.min(bayWidth * 0.43, Math.max(scale * span * 0.58, bayWidth * 0.22));
        double ry = Math.max(4, depth * SIN * scale * 0.5 + 2);
        glow(cx, floor, rx * 1.15, ry * 1.25, alpha(ink, 145));
        arc(cx, floor, rx, ry, 0.75, 0, TAU, alpha(ink, 140));
        for (int i = 0; i < 6; i++) {
            arc(cx, floor, rx + 2, ry + 2, 1.2, i * TAU / 6 + progress * 0.7, 0.39, ink);
        }

        GL11.glPushMatrix();
        try {
            GL11.glTranslated(cx, cy, 140);
            GL11.glScaled(scale, -scale, scale);
            GL11.glRotatef(TILT, 1, 0, 0);
            GL11.glRotatef(angles[side], 0, 1, 0);
            GL11.glTranslatef(0, -type.height / 2f, 0);
            model.draw(false, partialTick);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void stats(Machine type, int x) {
        int y = viewBottom + 18;
        fill(x + 5, y - 3, bayWidth - 10, 16, 0x8A050E17);
        int cell = (bayWidth - 10) / 3;
        stat(x + 5 + cell / 2, y, Glyph.HEART, 0xFFFF7871, "耐久", type.health);
        int power = client.rules.power(type);
        if (ricochet()) power = (int) Math.round(power * Ricochet.scale(type.kit, true));
        stat(x + bayWidth / 2, y, Glyph.SWORD, 0xFFFFCA6C, "攻击", power);
        stat(x + bayWidth - 5 - cell / 2, y, Glyph.SHIELD, 0xFF79C6FF, "护甲", type.armor);
        fill(x + 5 + cell, y, 1, 9, STEEL);
        fill(x + bayWidth - 5 - cell, y, 1, 9, STEEL);
    }

    private void stat(int mid, int y, Glyph glyph, int color, String name, int number) {
        String value = Integer.toString(number);
        int x = mid - (font().getStringWidth(value) + 12) / 2;
        if (bayWidth >= 188) {
            x -= 10;
            glyph.draw(x, y, color);
            label(name, x + 12, y + 1, MUTED);
            x += 20;
        } else {
            glyph.draw(x, y, color);
        }
        label(value, x + 12, y + 1, WHITE);
    }

    private void skill(Machine type, int x) {
        int y = viewBottom + 36;
        int tint = type.color | 0xFF000000;
        plate(x + 5, y - 2, bayWidth - 10, 33, 3, blend(0xFF0B151F, tint, 11), 0xFF101A26);
        bezel(x + 8, y + 2, 24, 24, 5, tint, blend(INK, tint, 30), 0xFF101925);
        Glyph.forMachine(type).draw(x + 14, y + 7, tint);
        boolean rework = client.rules == Rules.REWORK;
        label(client.rules.skillName(type), x + 37, y + 3, tint);
        String cost = Duel.MAX_EU + " EU";
        String details = cost + "   蓄力 " + client.rules.windup(type) / 20f + " 秒";
        if (font().getStringWidth(details) + font().getStringWidth(client.rules.skillName(type)) + 52 < bayWidth) {
            cost = details;
        }
        right(cost, x + bayWidth - 10, y + 3, MUTED);
        String description = rework ? type.kit.skillText : type.skill.description;
        if (ricochet() && type == Machine.HAMMER) description = "锁点跃击，中心重砸，眩晕打断";
        fitLabel(description, x + 37, y + 17, bayWidth - 44, WHITE);
        int passiveY = y + 37;
        label(rework ? type.kit.passive : type.passive.title, x + 10, passiveY, tint);
        boolean wrap = bayWidth < 188;
        int indent = wrap ? 10 : 49;
        fitLabel(client.rules.passiveText(type), x + indent, passiveY + (wrap ? 11 : 0), bayWidth - indent - 8, MUTED);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        x /= zoom;
        y /= zoom;
        if (!showingReport && bracket == null && studio == null && button == 0 && y >= top + 27 && y < viewBottom) {
            for (int i = 0; i < 2; i++) {
                if (x >= bayX(i) + 7 && x < bayX(i) + bayWidth - 7) {
                    dragging = i;
                    lastX = x;
                    return;
                }
            }
        }
        super.mouseClicked(x, y, button);
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (dragging < 0) return;
        int mouse = x / zoom;
        angles[dragging] += (mouse - lastX) * 1.25f;
        lastX = mouse;
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int state) {
        dragging = -1;
        super.mouseMovedOrUp(x / zoom, y / zoom, state);
    }

    private void select(int side, int index) {
        Machine[] roster = client.rules.roster();
        choices[side] = roster[Math.floorMod(index, roster.length)];
        angles[side] = side == 0 ? PREVIEW_YAW : -PREVIEW_YAW;
        switched[side] = Minecraft.getSystemTime();
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        switch (button.id) {
            case 0:
            case 1:
            case 2:
            case 3:
                int side = button.id / 2;
                select(side, choices[side].ordinal() + (button.id % 2 == 0 ? -1 : 1));
                break;
            case 4:
                int count = client.rules.roster().length;
                int first = random.nextInt(count);
                select(0, first);
                select(1, first + 1 + random.nextInt(count - 1));
                break;
            case 5:
                mc.displayGuiScreen(null);
                if (!client.fighting()) {
                    mc.thePlayer.sendChatMessage("/dq " + client.rules.prefix + choices[0].key + " " + choices[1].key);
                }
                break;
            case 6:
                mc.displayGuiScreen(null);
                if (client.watching()) client.leaveWatch();
                else if (client.canWatch()) client.watchNearest();
                else if (client.fighting()) mc.thePlayer.sendChatMessage("/dq stop");
                break;
            case 7:
                client.focusedView = !client.focusedView;
                break;
            case 8:
                client.nextMode();
                button.displayString = client.mode().title;
                break;
            case 9:
            case 13:
                bracket = null;
                showingReport = button.id == 9;
                if (!showingReport && client.report != null) {
                    client.rules = client.report.rules;
                    choices[0] = client.report.gold;
                    choices[1] = client.report.blue;
                }
                initGui();
                break;
            case 14:
                switch (client.rules) {
                    case REWORK: client.rules = Rules.TACTICAL; break;
                    case TACTICAL: client.rules = Rules.CLASSIC; break;
                    case CLASSIC: client.rules = Rules.REWORK; break;
                }
                for (int i = 0; i < choices.length; i++) {
                    if (!client.rules.accepts(choices[i])) select(i, i);
                }
                button.displayString = client.rules.title;
                break;
            case 10:
            case 11:
            case 12:
            case 26:
                if (!client.fighting() && client.report != null) {
                    mc.displayGuiScreen(null);
                    mc.thePlayer.sendChatMessage(client.report.command(button.id == 11, button.id != 12, button.id == 26));
                }
                break;
            case 15:
                studio = new StudioPanel(choices[0], choices[1], client.rules, 0, StudioPanel.PAGE);
                initGui();
                break;
            case 16:
                studio = studio.more();
                initGui();
                break;
            case 17:
            case 18:
                if (studio.ready()) send(studio.command(button.id == 18));
                break;
            case 19:
            case 20:
                send("/dq " + client.rules.prefix + "cup " + (button.id == 19 ? 4 : 8));
                break;
            case 21:
                selectScreen();
                break;
            case 22:
                send("/dq next");
                break;
            case 23:
                send("/dq stop");
                break;
            case 24:
                send("/dq " + bracket.rules.prefix + "cup " + bracket.size + " " + bracket.seed);
                break;
            case 25:
                showingReport = false;
                bracket = client.cup;
                initGui();
                break;
            case 27:
                mc.displayGuiScreen(null);
                break;
            default: break;
        }
    }

    private void selectScreen() {
        if (studio != null) studio.cancel();
        studio = null;
        bracket = null;
        showingReport = false;
        initGui();
    }

    private void send(String command) {
        mc.displayGuiScreen(null);
        mc.thePlayer.sendChatMessage(command);
    }

    @Override
    protected void keyTyped(char character, int code) {
        if (studio != null && code == Keyboard.KEY_ESCAPE) {
            selectScreen();
        } else if (showingReport && code == Keyboard.KEY_ESCAPE) {
            showingReport = false;
            bracket = client.cup;
            initGui();
        } else if (code == Keyboard.KEY_RETURN || code == Keyboard.KEY_NUMPADENTER) {
            if (!showingReport && studio == null && bracket == null) actionPerformed(start);
        }
        else super.keyTyped(character, code);
    }

    private final class Key extends GuiButton {
        Key(int id, int x, int y, int width, int height, String text) {
            super(id, x, y, width, height, text);
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            if (!visible) return;
            int x = xPosition, y = yPosition, mid = x + width / 2, cy = y + height / 2;
            boolean over = enabled && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
            int ink = enabled ? WHITE : 0xFF81909A;
            if (id >= 9) {
                boolean primary = id == 10 || id == 18 || id == 22;
                int tint = primary || id == 14 && client.rules == Rules.REWORK ? GOLD : id == 9 || id == 15 ? BLUE : STEEL;
                bezel(x, y, width, height, 4, over ? WHITE : tint,
                    over ? blend(INK, tint, 69) : blend(INK, tint, 34), 0xFF142334);
                centered(displayString, mid, cy - 4, primary && !over && enabled ? GOLD : ink);
            } else if (id == 8) {
                plate(x, y, width, height, 5, over ? 0xFF355068 : 0xE51A2C3E, 0xF40B1520);
                chevron(x + 10, y + 9, -1, GOLD);
                chevron(x + width - 10, y + 9, 1, BLUE);
                centered(displayString, x + width / 2, y + 6, over ? WHITE : 0xFFE0EDF3);
            } else if (id == 7) {
                int tint = client.focusedView ? BLUE : MUTED;
                label(displayString, x + 6, y + 6, over ? WHITE : MUTED);
                bezel(x + 49, y + 3, 25, 13, 4, over ? WHITE : tint, 0xFF1D2D3C, INK);
                plate(x + (client.focusedView ? 62 : 52), y + 6, 9, 7, 1, tint, blend(INK, tint, 75));
            } else if (id <= 3) {
                int tint = id < 2 ? GOLD : BLUE;
                plate(x, y, width, height, 3, over ? tint : 0xFF293947, over ? blend(INK, tint, 78) : 0xFF0C1722);
                chevron(mid, cy, id % 2 == 0 ? -1 : 1, !enabled ? STEEL : over ? INK : tint);
            } else if (id == 5 && enabled) {
                bezel(x, y, width, height, 5, 0xFFFFDD94,
                    over ? 0xFFFFE6A4 : 0xFFFFD469, over ? 0xFFFFBD44 : 0xFFFB9730);
                if (width >= 94) {
                    stripes(x + 18, y + 6, 12, -1, 0xFFAE631E);
                    stripes(x + width - 18, y + 6, 12, 1, 0xFFAE631E);
                }
                mc.fontRenderer.drawString(displayString, mid - mc.fontRenderer.getStringWidth(displayString) / 2,
                    cy - 4, 0xFF291B10, false);
            } else {
                bezel(x, y, width, height, 5, over ? WHITE : 0xFF607586,
                    over ? 0xFF4A6376 : 0xFF334655, 0xFF172331);
                int startX = mid - (mc.fontRenderer.getStringWidth(displayString) + 15) / 2;
                (id == 4 ? Glyph.SHUFFLE : Glyph.BACK).draw(startX, cy - 5, over ? WHITE : ink);
                label(displayString, startX + 15, cy - 4, ink);
            }
        }
    }
}
