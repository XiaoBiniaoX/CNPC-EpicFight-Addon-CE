package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import java.util.function.*;

/** Compact choices with a draggable row scrollbar; scrolling never rebuilds the preview. */
final class WorkbenchGrid extends AbstractWidget {
    record Entry(String key, String label, Runnable action) {}
    private final Font font;
    private final List<Entry> entries;
    private final List<Button> buttons = new ArrayList<>();
    private final int columns, rows;
    private final IntConsumer onScroll;
    private final Supplier<String> selection;
    private int offset, focusedIndex = -1;
    private double scrollGrab;
    private boolean scrolling;

    WorkbenchGrid(Font font, int x, int y, int w, int h, int columns, List<Entry> entries,
                  int offset, IntConsumer onScroll, Supplier<String> selection) {
        super(x, y, w, h, Component.literal(tr("grid")));
        this.font = font; this.columns = columns; this.entries = entries;
        this.onScroll = onScroll; this.selection = selection;
        rows = Math.max(1, (h - 15) / 24);
        this.offset = Math.max(0, Math.min(offset / columns, maxRow())) * columns;
        rebuild();
    }
    private int totalRows() { return (entries.size() + columns - 1) / columns; }
    private int maxRow() { return Math.max(0, totalRows() - rows); }
    private int trackHeight() { return rows * 24 - 4; }
    private int thumbHeight() { return Math.max(18, trackHeight() * rows / Math.max(rows, totalRows())); }
    private int thumbTop() { return getY() + (maxRow() == 0 ? 0 : (trackHeight() - thumbHeight()) * (offset / columns) / maxRow()); }
    private void rebuild() {
        buttons.clear();
        int cellWidth = (width - 12) / columns;
        for (int i = offset; i < Math.min(entries.size(), offset + rows * columns); i++) {
            Entry entry = entries.get(i);
            Button button = WorkbenchStyle.button(getX() + (i - offset) % columns * cellWidth,
                    getY() + (i - offset) / columns * 24, cellWidth - 4,
                    font.plainSubstrByWidth(entry.label, cellWidth - 12), entry.action);
            button.setTooltip(Tooltip.create(Component.literal(entry.label + (entry.key.equals(entry.label) ? "" : "\n" + entry.key))));
            button.setFocused(isFocused() && i == focusedIndex); buttons.add(button);
        }
        onScroll.accept(offset);
    }
    private void scrollTo(int row) {
        int next = Math.max(0, Math.min(row, maxRow())) * columns;
        if (offset != next) { offset = next; rebuild(); }
    }
    private void dragScroll(double y) {
        scrollTo((int)Math.round((y - getY() - scrollGrab) * maxRow() / Math.max(1, trackHeight() - thumbHeight())));
    }
    @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        g.fill(getX(), getY(), getX() + width, getY() + height, WorkbenchStyle.PANEL);
        for (int i = 0; i < buttons.size(); i++) {
            Button button = buttons.get(i); button.render(g, mx, my, partial);
            if (entries.get(offset + i).key.equals(selection.get())) {
                g.renderOutline(button.getX(), button.getY(), button.getWidth(), button.getHeight(), WorkbenchStyle.ACCENT);
                g.fill(button.getX(), button.getY(), button.getX() + 3, button.getY() + button.getHeight(), WorkbenchStyle.ACCENT);
            }
        }
        if (maxRow() > 0) {
            int x = getX() + width - 8;
            g.fill(x, getY(), x + 6, getY() + trackHeight(), WorkbenchStyle.BORDER);
            g.fill(x, thumbTop(), x + 6, thumbTop() + thumbHeight(), scrolling || mx >= x && isMouseOver(mx, my) ? WorkbenchStyle.ACCENT : WorkbenchStyle.MUTED);
        }
        String info = entries.isEmpty() ? tr("grid.empty") : (offset + 1) + "–" + Math.min(entries.size(), offset + rows * columns) + " / " + entries.size();
        g.drawString(font, font.plainSubstrByWidth(info, width - 4), getX() + 2, getY() + height - 11, WorkbenchStyle.MUTED, false);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (!isMouseOver(x, y) || button != 0) return false;
        if (x >= getX() + width - 10 && y < getY() + trackHeight() && maxRow() > 0) {
            scrolling = true;
            scrollGrab = y >= thumbTop() && y < thumbTop() + thumbHeight() ? y - thumbTop() : thumbHeight() / 2.0;
            dragScroll(y); return true;
        }
        for (int i = 0; i < buttons.size(); i++) if (buttons.get(i).isMouseOver(x, y)) {
            focusedIndex = offset + i;
            buttons.forEach(b -> b.setFocused(false)); buttons.get(i).setFocused(true);
            return buttons.get(i).mouseClicked(x, y, button);
        }
        return true;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!scrolling) return false;
        dragScroll(y); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) { boolean wasScrolling = scrolling; scrolling = false; return wasScrolling; }
    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (!isMouseOver(x, y)) return false;
        scrollTo(offset / columns - (int)Math.signum(delta) * 2); return true;
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (entries.isEmpty()) return false;
        int step = switch (key) { case GLFW.GLFW_KEY_DOWN -> columns; case GLFW.GLFW_KEY_UP -> -columns;
            case GLFW.GLFW_KEY_RIGHT -> 1; case GLFW.GLFW_KEY_LEFT -> -1; default -> 0; };
        if (step != 0) {
            focusedIndex = Math.max(0, Math.min(entries.size() - 1, (focusedIndex < 0 ? offset : focusedIndex) + step));
            if (focusedIndex < offset) scrollTo(focusedIndex / columns);
            if (focusedIndex >= offset + rows * columns) scrollTo(focusedIndex / columns - rows + 1);
            for (int i = 0; i < buttons.size(); i++) buttons.get(i).setFocused(offset + i == focusedIndex);
            return true;
        }
        return focusedIndex >= offset && focusedIndex < offset + buttons.size() && buttons.get(focusedIndex - offset).keyPressed(key, scan, mods);
    }
    @Override public void setFocused(boolean focused) {
        super.setFocused(focused);
        for (int i = 0; i < buttons.size(); i++) buttons.get(i).setFocused(focused && offset + i == focusedIndex);
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
