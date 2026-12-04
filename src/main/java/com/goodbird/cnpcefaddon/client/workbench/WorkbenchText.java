package com.goodbird.cnpcefaddon.client.workbench;

import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.Supplier;

final class WorkbenchText extends AbstractWidget {
    private final Font font;
    private final Supplier<String> text;
    private String previous = "";
    private List<net.minecraft.util.FormattedCharSequence> lines = List.of();
    private int scroll;
    WorkbenchText(Font font, int x, int y, int w, int h, Supplier<String> text) {
        super(x, y, w, h, Component.translatable("cnpcefaddon.workbench.text")); this.font = font; this.text = text;
    }
    @Override public void renderWidget(GuiGraphics g, int x, int y, float partial) {
        String current = text.get();
        if (!current.equals(previous)) { previous = current; lines = font.split(Component.literal(current), Math.max(1, width - 8)); }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, lines.size() - height / 11)));
        g.fill(getX(), getY(), getX() + width, getY() + height, WorkbenchStyle.PANEL);
        g.enableScissor(getX(), getY(), getX() + width, getY() + height);
        for (int i = scroll; i < Math.min(lines.size(), scroll + height / 11); i++) g.drawString(font, lines.get(i), getX() + 4, getY() + 4 + (i - scroll) * 11, WorkbenchStyle.TEXT, false);
        g.disableScissor();
    }
    @Override public boolean mouseScrolled(double x, double y, double amount) { if (!isMouseOver(x, y)) return false; scroll -= (int)amount * 3; return true; }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
