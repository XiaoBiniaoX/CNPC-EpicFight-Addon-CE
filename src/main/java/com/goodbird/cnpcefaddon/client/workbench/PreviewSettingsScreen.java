package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.goodbird.cnpcefaddon.workbench.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class PreviewSettingsScreen extends WorkbenchScreen {
    private final Screen parent;
    private final WorkbenchProject project;
    private EditBox speed, distance, targetModel, targetArmature;
    private String error = "";
    private int panelX, panelY, panelWidth, panelHeight;
    PreviewSettingsScreen(Screen parent, WorkbenchProject project) {
        super(Component.translatable("cnpcefaddon.workbench.preview.settings")); this.parent = parent; this.project = project;
    }
    @Override protected void init() {
        super.init();
        clearWidgets();
        panelWidth = Math.min(520, width - 48); panelHeight = 270;
        panelX = (width - panelWidth) / 2; panelY = (height - panelHeight) / 2;
        String[] keys = {"showWeapon", "trails", "skeleton", "loop"};
        String[] names = {tr("weapon"), tr("trails"), tr("skeleton"), tr("loop")};
        int cell = (panelWidth - 32) / 4;
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i], name = names[i];
            boolean enabled = Boolean.parseBoolean(JsonPath.text(project.preview, key, key.equals("showWeapon") || key.equals("trails") ? "true" : "false"));
            addRenderableWidget(WorkbenchStyle.button(panelX + 16 + i * cell, panelY + 47, cell - 6, tr("toggle", name, tr(enabled ? "on" : "off")), b -> {
                boolean value = !Boolean.parseBoolean(JsonPath.text(project.preview, key, key.equals("showWeapon") || key.equals("trails") ? "true" : "false"));
                project.edit(() -> project.preview.addProperty(key, value));
                b.setMessage(Component.literal(tr("toggle", name, tr(value ? "on" : "off"))));
                b.setTooltip(Tooltip.create(b.getMessage()));
            }));
        }
        speed = addRenderableWidget(new EditBox(font, panelX + 126, panelY + 84, 66, 18, Component.literal(tr("preview.speed"))));
        distance = addRenderableWidget(new EditBox(font, panelX + 366, panelY + 84, 66, 18, Component.literal(tr("preview.distance"))));
        targetModel = addRenderableWidget(new EditBox(font, panelX + 126, panelY + 135, panelWidth - 144, 18, Component.literal(tr("preview.target_model"))));
        targetArmature = addRenderableWidget(new EditBox(font, panelX + 126, panelY + 163, panelWidth - 144, 18, Component.literal(tr("preview.target_armature"))));
        targetModel.setMaxLength(512); targetArmature.setMaxLength(512);
        speed.setValue(JsonPath.text(project.preview, "speed", "1")); distance.setValue(JsonPath.text(project.preview, "targetDistance", "2"));
        targetModel.setValue(JsonPath.text(project.preview, "targetModel", "")); targetArmature.setValue(JsonPath.text(project.preview, "targetArmature", "epicfight:entity/biped"));
        addRenderableWidget(WorkbenchStyle.button(panelX + panelWidth - 128, panelY + panelHeight - 34, 112, tr("done"), this::onClose));
    }
    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        renderModalBackground(g, parent, partial);
        g.fill(panelX - 1, panelY - 1, panelX + panelWidth + 1, panelY + panelHeight + 1, WorkbenchStyle.BORDER);
        g.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, WorkbenchStyle.BACKGROUND);
        g.drawString(font, title, panelX + 16, panelY + 16, WorkbenchStyle.TEXT, false);
        g.drawString(font, tr("preview.speed"), panelX + 16, panelY + 89, WorkbenchStyle.TEXT, false);
        g.drawString(font, tr("unit.multiplier"), panelX + 198, panelY + 89, WorkbenchStyle.MUTED, false);
        g.drawString(font, tr("preview.distance"), panelX + 254, panelY + 89, WorkbenchStyle.TEXT, false);
        g.drawString(font, tr("unit.blocks"), panelX + 438, panelY + 89, WorkbenchStyle.MUTED, false);
        g.drawString(font, tr("preview.target"), panelX + 16, panelY + 114, WorkbenchStyle.MUTED, false);
        g.drawString(font, tr("model"), panelX + 16, panelY + 140, WorkbenchStyle.TEXT, false);
        g.drawString(font, tr("armature"), panelX + 16, panelY + 168, WorkbenchStyle.TEXT, false);
        g.drawWordWrap(font, Component.literal(tr("preview.target_hint")), panelX + 16, panelY + 197, panelWidth - 32, WorkbenchStyle.MUTED);
        super.render(g, x, y, partial);
        g.drawString(font, font.plainSubstrByWidth(error, panelWidth - 160), panelX + 16, panelY + panelHeight - 27, WorkbenchStyle.ERROR, false);
        if (!error.isEmpty() && x >= panelX + 16 && x < panelX + panelWidth - 144 && y >= panelY + panelHeight - 30 && y < panelY + panelHeight - 16)
            setTooltipForNextRenderPass(font.split(Component.literal(error), panelWidth - 32));
    }
    @Override public void onClose() {
        double rate, range;
        try { rate = Double.parseDouble(speed.getValue()); range = Double.parseDouble(distance.getValue()); }
        catch (NumberFormatException e) { error = tr("preview.settings_numeric"); return; }
        if (!Double.isFinite(rate) || rate <= 0 || !Double.isFinite(range)) { error = tr("preview.settings_range"); return; }
        project.edit(() -> {
            project.preview.addProperty("speed", rate); project.preview.addProperty("targetDistance", range);
            project.preview.addProperty("targetModel", targetModel.getValue()); project.preview.addProperty("targetArmature", targetArmature.getValue());
        });
        minecraft.setScreen(parent);
    }
}
