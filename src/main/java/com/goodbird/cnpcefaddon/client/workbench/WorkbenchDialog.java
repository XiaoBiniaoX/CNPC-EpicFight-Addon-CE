package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.function.Consumer;

final class WorkbenchDialog extends WorkbenchScreen {
    private final Screen parent;
    private final String initial, hint;
    private final Consumer<String> accept;
    private MultiLineEditBox text;
    private String error = "";
    private int panelX, panelY, panelWidth, panelHeight, textTop;
    WorkbenchDialog(Screen parent, String title, String hint, String initial, Consumer<String> accept) {
        super(Component.literal(title)); this.parent = parent; this.hint = hint; this.initial = initial; this.accept = accept;
    }
    @Override protected void init() {
        super.init();
        String value = text == null ? initial : text.getValue();
        clearWidgets();
        boolean document = initial.stripLeading().startsWith("{") || initial.stripLeading().startsWith("[") || initial.lines().count() > 8;
        panelWidth = document ? width - 48 : Math.min(620, width - 48);
        int textHeight = Math.min(96, Math.max(32, font.split(Component.literal(value), panelWidth - 48).size() * font.lineHeight + 16));
        textTop = Math.max(74, 42 + font.split(Component.literal(hint), panelWidth - 32).size() * 10);
        panelHeight = document ? height - 48 : Math.min(textHeight + textTop + 52, height - 48);
        panelX = (width - panelWidth) / 2; panelY = (height - panelHeight) / 2;
        text = addRenderableWidget(new MultiLineEditBox(font, panelX + 16, panelY + textTop, panelWidth - 32, panelHeight - textTop - 52, Component.empty(), title));
        text.setCharacterLimit(16 * 1024 * 1024); text.setValue(value);
        addRenderableWidget(WorkbenchStyle.button(panelX + panelWidth - 188, panelY + panelHeight - 34, 80, tr("cancel"), this::onClose));
        addRenderableWidget(WorkbenchStyle.button(panelX + panelWidth - 100, panelY + panelHeight - 34, 80, tr("confirm"), () -> {
            try { accept.accept(text.getValue()); if (minecraft.screen == this) minecraft.setScreen(parent); }
            catch (RuntimeException e) { error = e.getMessage(); }
        }));
        setInitialFocus(text);
    }
    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        renderModalBackground(g, parent, partial);
        g.fill(panelX - 1, panelY - 1, panelX + panelWidth + 1, panelY + panelHeight + 1, WorkbenchStyle.BORDER);
        g.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, WorkbenchStyle.BACKGROUND);
        g.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 32), panelX + 16, panelY + 14, WorkbenchStyle.ACCENT, false);
        int hintY = panelY + 34;
        for (var line : font.split(Component.literal(hint), panelWidth - 32)) {
            g.drawString(font, line, panelX + 16, hintY, WorkbenchStyle.MUTED, false); hintY += 10;
        }
        super.render(g, x, y, partial);
        if (!error.isEmpty()) g.drawString(font, font.plainSubstrByWidth(error, panelWidth - 32), panelX + 16, panelY + panelHeight - 49, WorkbenchStyle.ERROR, false);
        if (!error.isEmpty() && x >= panelX + 16 && x < panelX + panelWidth - 16 && y >= panelY + panelHeight - 51 && y < panelY + panelHeight - 36)
            setTooltipForNextRenderPass(font.split(Component.literal(error), panelWidth - 32));
    }
    @Override public void tick() { text.tick(); }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
