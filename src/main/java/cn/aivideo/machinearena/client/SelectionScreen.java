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

    SelectionScreen(ArenaClient client, MachineEntity left, MachineEntity right) {
        this.client = client;
        if (client.fighting()) {
            choices[0] = left.kind();
            choices[1] = right.kind();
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
        for (int side = 0; side < 2; side++) {
            int x = bayX(side);
            buttonList.add(new Key(side * 2, x + 5, top + 5, 23, 18, ""));
            buttonList.add(new Key(side * 2 + 1, x + bayWidth - 28, top + 5, 23, 18, ""));
        }
        int y = bottom + 7;
        int sideWidth = Math.round(bayWidth * 0.53f);
        buttonList.add(new Key(4, bayX(0), y, sideWidth, 24, "随机配对"));
        int half = bayWidth - sideWidth + 2;
        start = new Key(5, center - half, y, half * 2, 24, "开始对战");
        buttonList.add(start);
        back = new Key(6, bayX(1) + bayWidth - sideWidth, y, sideWidth, 24, "返回");
        buttonList.add(back);
        buttonList.add(new Key(7, bayX(1) + bayWidth - 76, top - 26, 76, 19, "精简观战"));
        buttonList.add(new Key(8, bayX(0), top - 26, 76, 19, client.view.title));
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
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
            if (bayWidth > 150) {
                stripes(center - 51, y - 4, 9, -1, GOLD);
                stripes(center + 51, y - 4, 9, 1, BLUE);
            }
            title("多方块斗蛐蛐", center, y, 1.5f, WHITE);
            boolean loadedLeft = bay(0, mouseX, mouseY, partialTick);
            boolean loadedRight = bay(1, mouseX, mouseY, partialTick);
            versus((top + 28 + viewBottom) / 2);
            boolean fighting = client.fighting();
            start.enabled = fighting || (loadedLeft && loadedRight);
            start.displayString = fighting ? "继续观战" : "开始对战";
            back.displayString = fighting ? "结束本场" : "返回";
            for (Object item : buttonList) {
                GuiButton button = (GuiButton) item;
                if (button.id < 5) button.enabled = !fighting;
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
        title(type.title, mid, top + 14, bayWidth < 160 ? 1.1f : 1.32f, WHITE);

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
        centered(hover ? size : speed, mid, viewBottom + 3, hover ? ink : MUTED);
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
        stat(x + bayWidth / 2, y, Glyph.SWORD, 0xFFFFCA6C, "攻击", type.power);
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
        label(type.skill.title, x + 37, y + 3, tint);
        String cost = Duel.MAX_EU + " EU";
        if (bayWidth >= 188) cost += "   蓄力 " + type.skill.windup / 20f + " 秒";
        right(cost, x + bayWidth - 10, y + 3, MUTED);
        fitLabel(type.skill.description, x + 37, y + 17, bayWidth - 44, WHITE);
        int passiveY = y + 37;
        label(type.passive.title, x + 10, passiveY, tint);
        boolean wrap = bayWidth < 188;
        int indent = wrap ? 10 : 49;
        fitLabel(type.passive.description, x + indent, passiveY + (wrap ? 11 : 0), bayWidth - indent - 8, MUTED);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        x /= zoom;
        y /= zoom;
        if (button == 0 && y >= top + 27 && y < viewBottom) {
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
        choices[side] = Machine.ROSTER[Math.floorMod(index, Machine.ROSTER.length)];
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
                int count = Machine.ROSTER.length;
                int first = random.nextInt(count);
                select(0, first);
                select(1, first + 1 + random.nextInt(count - 1));
                break;
            case 5:
                mc.displayGuiScreen(null);
                if (!client.fighting()) {
                    mc.thePlayer.sendChatMessage("/dq " + choices[0].key + " " + choices[1].key);
                }
                break;
            case 6:
                mc.displayGuiScreen(null);
                if (client.fighting()) mc.thePlayer.sendChatMessage("/dq stop");
                break;
            case 7:
                client.focusedView = !client.focusedView;
                break;
            case 8:
                client.view = client.view.next();
                button.displayString = client.view.title;
                break;
            default: break;
        }
    }

    @Override
    protected void keyTyped(char character, int code) {
        if (code == Keyboard.KEY_RETURN || code == Keyboard.KEY_NUMPADENTER) actionPerformed(start);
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
            if (id == 8) {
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
                stripes(x + 23, y + 6, 12, -1, 0xFFAE631E);
                stripes(x + width - 23, y + 6, 12, 1, 0xFFAE631E);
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
