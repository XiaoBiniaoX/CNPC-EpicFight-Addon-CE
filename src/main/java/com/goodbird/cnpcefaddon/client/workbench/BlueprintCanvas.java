package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.goodbird.cnpcefaddon.workbench.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.*;

final class BlueprintCanvas extends AbstractWidget {
    static final int NODE_WIDTH = 150, NODE_HEIGHT = 52;
    static final class View { double x = 15, y = 15, zoom = 0.8; }
    final Set<String> selected;
    private final WorkbenchProject project;
    private final Font font;
    private final Consumer<String> select, error;
    final View view;
    private boolean panning, moving, boxing, moved;
    private double anchorX, anchorY, mouseX, mouseY;
    private String connection = "";
    String playing = "";

    BlueprintCanvas(Font font, int x, int y, int width, int height, WorkbenchProject project, View view,
                    Set<String> selected, Consumer<String> select, Consumer<String> error) {
        super(x, y, width, height, Component.literal(tr("canvas")));
        this.font = font; this.project = project; this.view = view; this.selected = selected; this.select = select; this.error = error;
    }

    double worldX(double x) { return (x - getX() - view.x) / view.zoom; }
    double worldY(double y) { return (y - getY() - view.y) / view.zoom; }
    private double screenX(double x) { return getX() + view.x + x * view.zoom; }
    private double screenY(double y) { return getY() + view.y + y * view.zoom; }

    CombatGraph.Node hit(double mx, double my) {
        double x = worldX(mx), y = worldY(my);
        List<CombatGraph.Node> nodes = new ArrayList<>(project.graph.nodes.values());
        for (int i = nodes.size() - 1; i >= 0; i--) {
            CombatGraph.Node n = nodes.get(i);
            if (x >= n.x - 8 && x <= n.x + NODE_WIDTH + 8 && y >= n.y && y <= n.y + NODE_HEIGHT) return n;
        }
        return null;
    }

    @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        mouseX = mx; mouseY = my;
        g.fill(getX(), getY(), getX() + width, getY() + height, WorkbenchStyle.BACKGROUND);
        g.enableScissor(getX(), getY(), getX() + width, getY() + height);
        int spacing = Math.max(8, (int)(25 * view.zoom));
        for (int x = getX() + (int)(view.x % spacing); x < getX() + width; x += spacing)
            for (int y = getY() + (int)(view.y % spacing); y < getY() + height; y += spacing) g.fill(x, y, x + 1, y + 1, WorkbenchStyle.BORDER);
        for (CombatGraph.Edge edge : project.graph.edges) {
            CombatGraph.Node a = project.graph.nodes.get(edge.from()), b = project.graph.nodes.get(edge.to());
            if (a == null || b == null) continue;
            double ax = screenX(a.x + NODE_WIDTH), ay = screenY(a.y + NODE_HEIGHT / 2.0), bx = screenX(b.x), by = screenY(b.y + NODE_HEIGHT / 2.0);
            if (Math.max(ax, bx) < getX() || Math.min(ax, bx) > getX() + width || Math.max(ay, by) < getY() || Math.min(ay, by) > getY() + height) continue;
            int color = edge.from().equals(playing) || edge.to().equals(playing) ? WorkbenchStyle.TEXT : WorkbenchStyle.ACCENT;
            double mid = (ax + bx) / 2;
            WorkbenchStyle.line(g, ax, ay, mid, ay, color); WorkbenchStyle.line(g, mid, ay, mid, by, color); WorkbenchStyle.line(g, mid, by, bx, by, color);
        }
        g.pose().pushPose(); g.pose().translate(getX() + view.x, getY() + view.y, 0); g.pose().scale((float)view.zoom, (float)view.zoom, 1);
        for (CombatGraph.Node n : project.graph.nodes.values()) {
            if (screenX(n.x + NODE_WIDTH) < getX() || screenX(n.x) > getX() + width || screenY(n.y + NODE_HEIGHT) < getY() || screenY(n.y) > getY() + height) continue;
            int x = (int)n.x, y = (int)n.y;
            int border = selected.contains(n.id) || n.id.equals(playing) ? WorkbenchStyle.ACCENT : WorkbenchStyle.BORDER;
            g.fill(x - 1, y - 1, x + NODE_WIDTH + 1, y + NODE_HEIGHT + 1, border);
            g.fill(x, y, x + NODE_WIDTH, y + NODE_HEIGHT, WorkbenchStyle.PANEL);
            g.fill(x, y, x + 3, y + NODE_HEIGHT, border);
            String category = n.kind == CombatGraph.Kind.ROUTE ? tr("canvas.entry", n.group) : tr(n.kind == CombatGraph.Kind.CONDITION ? "template.condition" : "template.action");
            g.drawString(font, font.plainSubstrByWidth(category, NODE_WIDTH - 16), x + 8, y + 7, WorkbenchStyle.MUTED, false);
            g.drawString(font, font.plainSubstrByWidth(WorkbenchLabels.node(n), NODE_WIDTH - 16), x + 8, y + 22, WorkbenchStyle.TEXT, false);
            String info = n.kind == CombatGraph.Kind.ROUTE ? WorkbenchLabels.group(project, n.slot) : n.kind == CombatGraph.Kind.ACTION ? tr("canvas.speed", JsonPath.text(n.data, "play_speed", JsonPath.text(JsonPath.object(n.data, "animationParams"), "playSpeed", "1"))) : JsonPath.text(n.data, "predicate", JsonPath.text(n.data, "type", ""));
            g.drawString(font, font.plainSubstrByWidth(info, NODE_WIDTH - 16), x + 8, y + 37, WorkbenchStyle.MUTED, false);
            g.fill(x - 4, y + 22, x + 4, y + 30, border); g.fill(x + NODE_WIDTH - 4, y + 22, x + NODE_WIDTH + 4, y + 30, WorkbenchStyle.ACCENT);
        }
        g.pose().popPose();
        if (!connection.isEmpty()) {
            CombatGraph.Node n = project.graph.nodes.get(connection);
            if (n != null) WorkbenchStyle.line(g, screenX(n.x + NODE_WIDTH), screenY(n.y + NODE_HEIGHT / 2.0), mouseX, mouseY, WorkbenchStyle.ACCENT);
        }
        if (boxing) g.fill((int)Math.min(anchorX, mx), (int)Math.min(anchorY, my), (int)Math.max(anchorX, mx), (int)Math.max(anchorY, my), 0x33C88FFE);
        g.disableScissor();
        CombatGraph.Node hovered = isMouseOver(mx, my) ? hit(mx, my) : null;
        if (hovered != null && !moving && !boxing && connection.isEmpty())
            net.minecraft.client.Minecraft.getInstance().screen.setTooltipForNextRenderPass(font.split(Component.literal(WorkbenchLabels.node(hovered) + "\n" + JsonPath.text(hovered.data, "animation", tr("canvas.hint"))), 320));
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (!isMouseOver(mx, my)) return false;
        anchorX = mx; anchorY = my; moved = false;
        if (button == 1 || button == 2) { panning = true; return true; }
        CombatGraph.Node n = hit(mx, my);
        if (n != null && worldX(mx) >= n.x + NODE_WIDTH - 9) { connection = n.id; return true; }
        if (n == null) { if (!Screen.hasShiftDown() && !Screen.hasControlDown()) selected.clear(); boxing = true; return true; }
        if (Screen.hasControlDown() && selected.contains(n.id)) selected.remove(n.id);
        else { if (!selected.contains(n.id) && !Screen.hasShiftDown() && !Screen.hasControlDown()) selected.clear(); selected.add(n.id); }
        moving = true; select.accept(n.id); return true;
    }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (panning) { view.x += dx; view.y += dy; moved = true; return true; }
        if (moving) {
            if (!moved) project.checkpoint(); moved = true;
            for (String id : selected) { CombatGraph.Node n = project.graph.nodes.get(id); if (n != null) { n.x += dx / view.zoom; n.y += dy / view.zoom; } }
            project.changed();
            return true;
        }
        return boxing || !connection.isEmpty();
    }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (!connection.isEmpty()) {
            CombatGraph.Node n = hit(mx, my); String from = connection;
            if (n != null) try { project.edit(() -> project.graph.connect(from, n.id)); } catch (IllegalArgumentException e) { error.accept(e.getMessage()); }
        }
        if (boxing) for (CombatGraph.Node n : project.graph.nodes.values()) {
            if (screenX(n.x) >= Math.min(anchorX, mx) && screenX(n.x + NODE_WIDTH) <= Math.max(anchorX, mx)
                    && screenY(n.y) >= Math.min(anchorY, my) && screenY(n.y + NODE_HEIGHT) <= Math.max(anchorY, my)) selected.add(n.id);
        }
        if (panning && !moved && button == 1) {
            CombatGraph.Node n = hit(mx, my);
            if (n != null) project.edit(() -> project.graph.edges.removeIf(e -> e.to().equals(n.id)));
        }
        if (!selected.isEmpty()) select.accept(selected.iterator().next());
        boolean handled = moving || panning || boxing || !connection.isEmpty();
        moving = panning = boxing = false; connection = ""; return handled;
    }

    @Override public boolean mouseScrolled(double mx, double my, double delta) {
        if (!isMouseOver(mx, my)) return false;
        double x = worldX(mx), y = worldY(my);
        view.zoom = Math.max(0.2, Math.min(2, view.zoom * Math.pow(1.1, delta)));
        view.x = mx - getX() - x * view.zoom; view.y = my - getY() - y * view.zoom;
        return true;
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
