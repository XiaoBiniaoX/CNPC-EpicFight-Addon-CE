package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

final class WorkbenchStyle {
    static final int BACKGROUND = 0xFF0A0C0F, PANEL = 0xFF14171D, BORDER = 0xFF30333D;
    static final int ACCENT = 0xFFC88FFE, TEXT = 0xFFF2EFF6, MUTED = 0xFFA6A1B0, ERROR = 0xFFFF9A91;
    private WorkbenchStyle() {}

    static Button button(int x, int y, int width, String text, Runnable action) {
        return button(x, y, width, text, b -> action.run());
    }
    static Button button(int x, int y, int width, String text, Button.OnPress action) {
        boolean primary = text.equals(tr("apply"));
        Button button = new Button(x, y, width, 20, Component.literal(text), action, narration -> narration.get()) {
            @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
                boolean hover = active && isHoveredOrFocused();
                g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), !active ? BORDER : hover ? ACCENT : primary ? ACCENT : 0xFF616575);
                g.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1,
                        !active ? PANEL : primary ? (hover ? 0xFFDEC3F6 : ACCENT) : hover ? 0xFF434958 : 0xFF2C303A);
                renderScrollingString(g, Minecraft.getInstance().font, 4, !active ? MUTED : primary ? BACKGROUND : TEXT);
            }
        };
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(text)));
        return button;
    }

    static void line(GuiGraphics g, double ax, double ay, double bx, double by, int color) {
        int steps = Math.max(1, (int)Math.max(Math.abs(bx - ax), Math.abs(by - ay)));
        for (int i = 0; i <= steps; i++) {
            int x = (int)(ax + (bx - ax) * i / steps), y = (int)(ay + (by - ay) * i / steps);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }
}
