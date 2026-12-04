package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.goodbird.cnpcefaddon.workbench.*;
import com.google.gson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.function.Supplier;

/** Structured editing shared by native event arrays and CE phase modifiers. */
final class WorkbenchArrayScreen extends WorkbenchScreen {
    private final Screen parent;
    private final WorkbenchProject project;
    private final JsonArray array;
    private final Supplier<JsonObject> template;
    private int selected;
    private String error = "";
    private PropertyInspector inspector;
    private int panelX, panelY, panelWidth, panelHeight;
    WorkbenchArrayScreen(Screen parent, String title, WorkbenchProject project, JsonArray array, Supplier<JsonObject> template) {
        super(Component.literal(title)); this.parent = parent; this.project = project; this.array = array; this.template = template;
    }
    @Override protected void init() {
        super.init();
        clearWidgets(); inspector = null; selected = Math.max(0, Math.min(selected, array.size() - 1));
        panelWidth = Math.min(520, width - 48);
        int fields = array.isEmpty() ? 0 : JsonPath.leaves(array.get(selected).getAsJsonObject()).size();
        panelHeight = Math.min(height - 60, Math.max(200, fields * 28 + 132));
        panelX = (width - panelWidth) / 2; panelY = (height - panelHeight) / 2;
        int x = panelX + 16, y = panelY + 40;
        addRenderableWidget(WorkbenchStyle.button(x, y, 54, tr("previous"), () -> { if (!flush()) return; selected--; init(); }));
        addRenderableWidget(WorkbenchStyle.button(x + 58, y, 54, tr("next"), () -> { if (!flush()) return; if (selected + 1 < array.size()) selected++; init(); }));
        addRenderableWidget(WorkbenchStyle.button(x + 116, y, 54, tr("add"), () -> { if (!flush()) return; project.edit(() -> array.add(template.get())); selected = array.size() - 1; init(); }));
        addRenderableWidget(WorkbenchStyle.button(x + 174, y, 54, tr("copy"), () -> { if (!flush()) return; if (!array.isEmpty()) { project.edit(() -> array.add(array.get(selected).deepCopy())); selected = array.size() - 1; init(); } }));
        addRenderableWidget(WorkbenchStyle.button(x + 232, y, 54, tr("delete"), () -> { if (!array.isEmpty()) { project.edit(() -> array.remove(selected)); init(); } }));
        if (!array.isEmpty()) inspector = addRenderableWidget(new PropertyInspector(font, x, y + 29, panelWidth - 32, panelHeight - 116, project, () -> array.get(selected).getAsJsonObject(), text -> error = text));
        addRenderableWidget(WorkbenchStyle.button(panelX + panelWidth - 116, panelY + panelHeight - 34, 100, tr("done"), this::onClose));
    }
    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        renderModalBackground(g, parent, partial);
        g.fill(panelX - 1, panelY - 1, panelX + panelWidth + 1, panelY + panelHeight + 1, WorkbenchStyle.BORDER);
        g.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, WorkbenchStyle.BACKGROUND);
        g.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 32), panelX + 16, panelY + 12, WorkbenchStyle.ACCENT, false);
        g.drawString(font, array.isEmpty() ? tr("array.empty") : (selected + 1) + " / " + array.size(), panelX + 16, panelY + 26, WorkbenchStyle.MUTED, false);
        if (array.isEmpty()) g.drawWordWrap(font, Component.literal(tr("array.hint")), panelX + 16, panelY + 86, panelWidth - 32, WorkbenchStyle.MUTED);
        super.render(g, x, y, partial);
        g.drawString(font, font.plainSubstrByWidth(error, panelWidth - 144), panelX + 16, panelY + panelHeight - 27, WorkbenchStyle.ERROR, false);
        if (!error.isEmpty() && x >= panelX + 16 && x < panelX + panelWidth - 128 && y >= panelY + panelHeight - 30 && y < panelY + panelHeight - 16)
            setTooltipForNextRenderPass(font.split(Component.literal(error), panelWidth - 32));
        if (x >= panelX + 16 && x < panelX + panelWidth - 16 && y >= panelY + 10 && y < panelY + 24)
            setTooltipForNextRenderPass(font.split(title, panelWidth - 32));
    }
    private boolean flush() { return inspector == null || inspector.flush(); }
    @Override public void onClose() { if (flush()) minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
