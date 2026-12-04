package com.goodbird.cnpcefaddon.client.workbench;

import com.goodbird.cnpcefaddon.workbench.WorkbenchProject;
import com.google.gson.JsonArray;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.math.BigDecimal;

/** Both handles edit the original two endpoints; the numeric inputs remain unrestricted. */
final class TimeWindowSlider extends AbstractWidget {
    private final WorkbenchProject project;
    private final JsonArray window;
    private final Runnable changed;
    private int handle;
    private double maximum;

    TimeWindowSlider(int x, int y, int width, WorkbenchProject project, JsonArray window, Runnable changed) {
        super(x, y, width, 18, Component.translatable("cnpcefaddon.workbench.time_window"));
        this.project = project; this.window = window; this.changed = changed;
    }
    private double maximum() { return Math.max(1, Math.max(window.get(0).getAsDouble(), window.get(1).getAsDouble())); }
    private int position(int index) { return getX() + 4 + (int)(Math.max(0, Math.min(1, window.get(index).getAsDouble() / (maximum > 0 ? maximum : maximum()))) * (width - 8)); }
    @Override protected void renderWidget(GuiGraphics g, int x, int y, float partial) {
        int a = position(0), b = position(1), middle = getY() + 9;
        g.fill(getX() + 4, middle - 1, getX() + width - 4, middle + 2, WorkbenchStyle.BORDER);
        g.fill(Math.min(a, b), middle - 1, Math.max(a, b), middle + 2, WorkbenchStyle.ACCENT);
        for (int i = 0; i < 2; i++) {
            int pos = position(i);
            g.fill(pos - 3, middle - 6, pos + 3, middle + 6, isFocused() && handle == i ? WorkbenchStyle.TEXT : WorkbenchStyle.ACCENT);
        }
    }
    @Override public void onClick(double x, double y) {
        handle = Math.abs(x - position(0)) < Math.abs(x - position(1)) ? 0 : 1;
        maximum = maximum(); project.checkpoint(); update((x - getX() - 4) / (width - 8) * maximum);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0) return false;
        update((x - getX() - 4) / (width - 8) * maximum); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) { maximum = 0; return super.mouseReleased(x, y, button); }
    private void update(double value) {
        double other = window.get(1 - handle).getAsDouble();
        value = Math.max(0, Math.min(maximum, value));
        value = handle == 0 ? Math.min(value, other) : Math.max(value, other);
        window.set(handle, new JsonPrimitive(BigDecimal.valueOf(Math.rint(value * 100) / 100).stripTrailingZeros()));
        project.changed(); changed.run();
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key != GLFW.GLFW_KEY_LEFT && key != GLFW.GLFW_KEY_RIGHT) return false;
        maximum = maximum(); project.checkpoint(); update(window.get(handle).getAsDouble() + (key == GLFW.GLFW_KEY_LEFT ? -0.01 : 0.01)); maximum = 0; return true;
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
