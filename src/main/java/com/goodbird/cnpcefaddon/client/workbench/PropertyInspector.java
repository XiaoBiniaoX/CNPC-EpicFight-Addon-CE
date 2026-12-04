package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.goodbird.cnpcefaddon.workbench.*;
import com.google.gson.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.*;

final class PropertyInspector extends AbstractWidget {
    private final Font font;
    private final WorkbenchProject project;
    private final Supplier<JsonObject> data;
    private final Consumer<String> error;
    private final int maximumHeight;
    private final List<AbstractWidget> controls = new ArrayList<>();
    private final List<BooleanSupplier> commits = new ArrayList<>();
    private List<String> fields;
    private AbstractWidget focused;
    private int offset;
    private String filter = "";
    private String editingPath = "";
    private Set<String> allowedFields;

    PropertyInspector(Font font, int x, int y, int w, int h, WorkbenchProject project, Supplier<JsonObject> data, Consumer<String> error) {
        super(x, y, w, h, Component.literal(tr("inspector")));
        this.font = font; this.project = project;
        JsonObject target = data.get(); this.data = () -> target;
        this.error = error; maximumHeight = h; rebuild();
    }

    void filter(String text) { if (!flush()) return; filter = text.toLowerCase(Locale.ROOT); offset = 0; rebuild(); }
    void onlyFields(Set<String> fields) { allowedFields = fields; rebuild(); }
    boolean flush() { boolean valid = true; for (BooleanSupplier commit : commits) valid &= commit.getAsBoolean(); return valid; }

    private void rebuild() {
        controls.clear(); commits.clear(); focused = null;
        fields = JsonPath.leaves(data.get()).stream().filter(p -> (p + " " + WorkbenchLabels.field(p)).toLowerCase(Locale.ROOT).contains(filter))
                .filter(p -> allowedFields == null || allowedFields.contains(p.substring(1)))
                .filter(p -> data.get() != project.document || project.graph.slots.stream().noneMatch(slot -> p.startsWith(slot + "/"))).toList();
        int columns = width >= 600 ? 2 : 1, cellWidth = width / columns;
        height = Math.min(maximumHeight, Math.max(42, (fields.size() + columns - 1) / columns * 28 + 14));
        int labelWidth = Math.min(118, cellWidth * 2 / 5);
        int count = Math.max(1, (height - 14) / 28) * columns;
        offset = Math.max(0, Math.min(offset, Math.max(0, fields.size() - count)));
        for (int i = offset; i < Math.min(fields.size(), offset + count); i++) {
            String path = fields.get(i); JsonElement initial = JsonPath.get(data.get(), path);
            int x = getX() + (i - offset) % columns * cellWidth, y = getY() + (i - offset) / columns * 28 + 4;
            int valueX = x + labelWidth + 6, valueWidth = cellWidth - labelWidth - 14;
            List<String> comparisons = List.of("less_ratio", "greater_ratio", "less_absolute", "greater_absolute");
            if (path.endsWith("/comparator") && initial.isJsonPrimitive() && comparisons.contains(initial.getAsString().toLowerCase(Locale.ROOT))) {
                int index = comparisons.indexOf(initial.getAsString().toLowerCase(Locale.ROOT));
                controls.add(WorkbenchStyle.button(valueX, y, valueWidth, tr("compare." + comparisons.get(index)) + " ▸", () -> {
                    if (!flush()) return;
                    project.edit(() -> JsonPath.set(data.get(), path, new JsonPrimitive(comparisons.get((index + 1) % comparisons.size())))); rebuild();
                }));
                continue;
            }
            if (initial.isJsonPrimitive() && initial.getAsJsonPrimitive().isBoolean()) {
                controls.add(WorkbenchStyle.button(valueX, y, Math.min(64, valueWidth), tr(initial.getAsBoolean() ? "enabled" : "disabled"), () -> {
                    if (!flush()) return;
                    project.edit(() -> JsonPath.set(data.get(), path, new JsonPrimitive(!JsonPath.get(data.get(), path).getAsBoolean()))); rebuild();
                }));
                continue;
            }
            boolean numeric = initial.isJsonPrimitive() && initial.getAsJsonPrimitive().isNumber();
            int inputWidth = numeric ? Math.min(68, valueWidth) : valueWidth;
            int sliderWidth = Math.min(100, valueWidth - inputWidth - 6);
            boolean slider = numeric && sliderWidth >= 45;
            EditBox input = new EditBox(font, slider ? valueX + sliderWidth + 6 : valueX, y, inputWidth, 18, Component.literal(path));
            input.setMaxLength(32767); input.setValue(initial.isJsonNull() ? "null" : initial.getAsString());
            BooleanSupplier commit = () -> {
                try {
                    JsonElement value = numeric ? new JsonPrimitive(new BigDecimal(input.getValue())) : initial.isJsonNull() ? JsonParser.parseString(input.getValue()) : new JsonPrimitive(input.getValue());
                    if (numeric && !Double.isFinite(value.getAsDouble())) throw new IllegalArgumentException(tr("error.finite"));
                    if (!value.equals(JsonPath.get(data.get(), path))) {
                        if (!editingPath.equals(path)) { project.checkpoint(); editingPath = path; }
                        JsonPath.set(data.get(), path, value); project.changed();
                    }
                    input.setTextColor(WorkbenchStyle.TEXT);
                    return true;
                } catch (IllegalArgumentException | JsonParseException e) { input.setTextColor(WorkbenchStyle.ERROR); error.accept(tr("error.value", WorkbenchLabels.field(path))); return false; }
            };
            input.setResponder(value -> commit.getAsBoolean());
            commits.add(commit); controls.add(input);
            if (slider) {
                if (path.endsWith("/interruptedWindow/0") || path.endsWith("/interruptedWindow/1")) {
                    JsonElement interval = JsonPath.get(data.get(), path.substring(0, path.lastIndexOf('/')));
                    if (interval.isJsonArray() && interval.getAsJsonArray().size() == 2
                            && interval.getAsJsonArray().asList().stream().allMatch(e -> e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber())) {
                        JsonArray window = interval.getAsJsonArray();
                        controls.add(new TimeWindowSlider(valueX, y, sliderWidth, project, window, () -> {
                            for (AbstractWidget control : controls) if (control instanceof EditBox box) {
                                String field = box.getMessage().getString();
                                if (field.startsWith(path.substring(0, path.lastIndexOf('/') + 1))) box.setValue(JsonPath.get(data.get(), field).getAsString());
                            }
                        }));
                        continue;
                    }
                }
                double min = path.contains("axis") ? -1 : 0;
                String lower = path.toLowerCase(Locale.ROOT);
                double max = lower.contains("chance") || lower.contains("ratio") || lower.endsWith("/health") && JsonPath.text(data.get(), "comparator", "").contains("ratio") ? 1 : lower.contains("angle") ? 360
                        : lower.contains("cooldown") || lower.contains("delay") || lower.endsWith("/guard") || lower.endsWith("/wander") ? 200 : 10;
                double current = initial.getAsDouble();
                controls.add(new AbstractSliderButton(valueX, y, sliderWidth, 18, Component.empty(), Math.max(0, Math.min(1, (current - min) / (max - min)))) {
                    @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                        double current = JsonPath.get(data.get(), path).getAsDouble();
                        value = Math.max(0, Math.min(1, (current - min) / (max - min)));
                        super.renderWidget(g, mx, my, partial);
                    }
                    protected void updateMessage() { setMessage(Component.empty()); }
                    protected void applyValue() {
                        String key = path.substring(path.lastIndexOf('/') + 1);
                        double step = Set.of("phase", "set_phase", "setPhase", "priority", "cooldown", "maxCooldown", "waitTime", "guardTime", "wanderTime", "guard", "wander", "inaction_time", "max_strikes").contains(key) ? 1 : 100;
                        double number = Math.rint((min + value * (max - min)) * step) / step;
                        BigDecimal decimal = BigDecimal.valueOf(number).stripTrailingZeros();
                        JsonPath.set(data.get(), path, new JsonPrimitive(decimal)); project.changed(); input.setValue(decimal.toPlainString()); updateMessage();
                    }
                    @Override public void onClick(double x, double y) { editingPath = ""; project.checkpoint(); super.onClick(x, y); }
                    @Override public boolean keyPressed(int key, int scan, int mods) {
                        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) project.checkpoint();
                        return super.keyPressed(key, scan, mods);
                    }
                });
            }
        }
    }

    @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        g.fill(getX(), getY(), getX() + width, getY() + height, WorkbenchStyle.PANEL);
        g.enableScissor(getX(), getY(), getX() + width, getY() + height);
        int columns = width >= 600 ? 2 : 1, cellWidth = width / columns;
        int labelWidth = Math.min(118, cellWidth * 2 / 5);
        int count = Math.max(1, (height - 14) / 28) * columns;
        for (int i = offset; i < Math.min(fields.size(), offset + count); i++) {
            String path = fields.get(i);
            int x = getX() + (i - offset) % columns * cellWidth, labelY = getY() + (i - offset) / columns * 28 + 9;
            g.drawString(font, font.plainSubstrByWidth(WorkbenchLabels.field(path), labelWidth - 6), x + 4, labelY, WorkbenchStyle.TEXT, false);
            if (mx >= x && mx < x + labelWidth && my >= labelY - 5 && my < labelY + 15)
                net.minecraft.client.Minecraft.getInstance().screen.setTooltipForNextRenderPass(font.split(Component.literal(WorkbenchLabels.hint(path)), 320));
        }
        controls.forEach(c -> c.render(g, mx, my, partial));
        g.disableScissor();
        if (fields.isEmpty()) g.drawString(font, font.plainSubstrByWidth(tr("inspector.empty"), width - 8), getX() + 4, getY() + 8, WorkbenchStyle.MUTED, false);
        else if (fields.size() > count) g.drawString(font, font.plainSubstrByWidth(tr("inspector.more", offset + 1, Math.min(fields.size(), offset + count), fields.size()), width - 8), getX() + 4, getY() + height - 10, WorkbenchStyle.MUTED, false);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (!isMouseOver(x, y)) return false;
        flush();
        for (AbstractWidget c : controls) { c.setFocused(false); }
        for (AbstractWidget c : controls) if (c.mouseClicked(x, y, button)) { focused = c; c.setFocused(true); return true; }
        return true;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) { return focused != null && focused.mouseDragged(x, y, button, dx, dy); }
    @Override public boolean mouseReleased(double x, double y, int button) { return focused != null && focused.mouseReleased(x, y, button); }
    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (!isMouseOver(x, y)) return false; if (!flush()) return true; offset -= (int)Math.signum(delta) * 2; rebuild(); return true;
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { flush(); return true; }
        return focused != null && focused.keyPressed(key, scan, mods);
    }
    @Override public boolean charTyped(char c, int mods) { return focused != null && focused.charTyped(c, mods); }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
