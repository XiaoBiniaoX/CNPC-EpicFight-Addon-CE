package com.goodbird.cnpcefaddon.client.workbench;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.opengl.GL11;

/** Temporary editor scale shared by the workspace and its property dialogs. */
abstract class WorkbenchScreen extends Screen {
    private double previousScale = -1;
    WorkbenchScreen(Component title) { super(title); }
    protected void renderModalBackground(GuiGraphics g, Screen parent, float partial) {
        parent.render(g, -1, -1, partial);
        g.flush();
        // Parent text shadows write nearer depth; start a fresh GUI depth layer without moving the preview or tooltips.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        g.fill(0, 0, width, height, 0xA0000000);
    }
    @Override protected void init() {
        var window = minecraft.getWindow();
        if (previousScale < 0) previousScale = window.getGuiScale();
        double scale = Math.min(previousScale, Math.min(window.getWidth() / 800.0, window.getHeight() / 480.0));
        window.setGuiScale(scale);
        width = window.getGuiScaledWidth(); height = window.getGuiScaledHeight();
    }
    @Override public void resize(net.minecraft.client.Minecraft client, int width, int height) {
        previousScale = client.getWindow().getGuiScale();
        super.resize(client, width, height);
    }
    @Override public void removed() {
        if (previousScale >= 0) { minecraft.getWindow().setGuiScale(previousScale); previousScale = -1; }
    }
    @Override public boolean isPauseScreen() { return false; }
}
