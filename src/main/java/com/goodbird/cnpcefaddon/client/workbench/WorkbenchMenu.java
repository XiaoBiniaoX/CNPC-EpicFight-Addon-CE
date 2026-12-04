package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;

final class WorkbenchMenu extends WorkbenchScreen {
    record Choice(String label, Runnable action) {}
    private final Screen parent;
    private final List<Choice> choices;
    private int offset;
    private int panelX, panelY, panelWidth, panelHeight;
    WorkbenchMenu(Screen parent, String title, List<Choice> choices) {
        super(Component.literal(title)); this.parent = parent; this.choices = choices;
    }
    @Override protected void init() {
        super.init();
        clearWidgets();
        int columns = choices.size() > 4 ? 2 : 1;
        int cellWidth = Math.max(220, Math.min(290, choices.stream().mapToInt(c -> font.width(c.label) + 28).max().orElse(220)));
        panelWidth = Math.min(width - 48, cellWidth * columns + 32);
        int listHeight = Math.min(height - 144, Math.max(24, (choices.size() + columns - 1) / columns * 24) + 15);
        panelHeight = listHeight + 84; panelX = (width - panelWidth) / 2; panelY = (height - panelHeight) / 2;
        addRenderableWidget(new WorkbenchGrid(font, panelX + 16, panelY + 34, panelWidth - 32, listHeight, columns,
                choices.stream().map(choice -> new WorkbenchGrid.Entry(choice.label, choice.label, () -> {
                    minecraft.setScreen(parent); choice.action.run();
                })).toList(), offset, value -> offset = value, () -> ""));
        addRenderableWidget(WorkbenchStyle.button(panelX + panelWidth - 116, panelY + panelHeight - 34, 100, tr("back"), this::onClose));
    }
    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        renderModalBackground(g, parent, partial);
        g.fill(panelX - 1, panelY - 1, panelX + panelWidth + 1, panelY + panelHeight + 1, WorkbenchStyle.BORDER);
        g.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, WorkbenchStyle.BACKGROUND);
        g.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 32), panelX + 16, panelY + 13, WorkbenchStyle.ACCENT, false); super.render(g, x, y, partial);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
