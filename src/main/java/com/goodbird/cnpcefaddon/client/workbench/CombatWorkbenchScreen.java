package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.goodbird.cnpcefaddon.common.NpcPatchReloadListener;
import com.goodbird.cnpcefaddon.common.network.*;
import com.goodbird.cnpcefaddon.mixin.IDataDisplay;
import com.goodbird.cnpcefaddon.workbench.*;
import com.google.gson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import noppes.npcs.entity.EntityNPCInterface;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.AttackAnimation;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

/** One session owns all open drafts. Pages and widgets only edit that session. */
public final class CombatWorkbenchScreen extends WorkbenchScreen {
    private static final String[] PAGES = {"page.config", "page.presets", "page.blueprint", "page.combos", "page.animations", "page.files", "page.validation"};
    private static final int[] NAV_ORDER = {1, 0, 3, 2, 4, 5, 6};
    private record Catalog(String name, String source, WorkbenchFiles.Entry local) {
        CombatFormat format() { return local != null ? local.format() : CombatFormat.forDirectory(name.substring(name.indexOf(':') + 1).split("/", 2)[0]).orElse(CombatFormat.INDESTRUCTIBLE); }
        String resourceId() { return local != null ? local.id() : name.substring(0, name.indexOf(':') + 1) + name.substring(name.indexOf('/') + 1).replace(".json", ""); }
        boolean applicable() { return local == null && name.contains(":" + format().npcDirectory + "/") && NpcPatchReloadListener.AVAILABLE_MODELS.contains(ResourceLocation.tryParse(resourceId())); }
    }
    private static final class Draft {
        final WorkbenchProject project;
        final BlueprintCanvas.View view = new BlueprintCanvas.View();
        final Set<String> selected = new LinkedHashSet<>();
        final boolean serverLoaded;
        final String serverResource;
        final JsonObject serverDocument;
        String selection = "";
        Path savedPath;
        Draft(WorkbenchProject project) { this(project, false); }
        Draft(WorkbenchProject project, boolean serverLoaded) {
            this.project = project; this.serverLoaded = serverLoaded;
            serverResource = serverLoaded ? project.id : "";
            serverDocument = serverLoaded ? project.document.deepCopy() : null;
        }
    }
    private final Screen parent;
    private final EntityNPCInterface npc;
    private final Consumer<String> applyConfig;
    private final List<Draft> drafts = new ArrayList<>();
    private final List<Catalog> catalog = new ArrayList<>();
    private final Map<Integer, String> searches = new HashMap<>();
    private final Map<WorkbenchProject, JsonObject> previewStates = new IdentityHashMap<>();
    private final List<String> animationIds;
    private final boolean ceLoaded = ModList.get().isLoaded("combat_evolution");
    private int page = 1, activeDraft, listOffset, navWidth, bodyX, bodyWidth, selectedBranch, requestToken;
    private boolean drawer = true, rebuild, mouseDown, timelineDragging, opened;
    private boolean libraryAnimations, showNodeJson;
    private boolean showConfigJson, requestedPreset;
    private int configSection, comboOffset, timelineX;
    private WorkbenchProject presetProject;
    private Draft presetDraft;
    private boolean onlyApplicablePresets = true;
    private Catalog selectedPreset;
    private String comboRoute = "";
    private boolean canvasDragging, modelDragging;
    private long previewRevision;
    private String previewSessionKey = "";
    private CombatFormat importFormat = CombatFormat.INDESTRUCTIBLE;
    private int libraryOffset, comparisonRoute;
    private int animationReturnPage = 2;
    private int animationReturnOffset;
    private WorkbenchGrid libraryGrid;
    private String status = "", previewError = "", draggingTemplate = "", draggingAnimation = "", animationFilter = "全部";
    private String previewAnimationId = "";
    private String[] chunks;
    private String requestedSource = "";
    private BlueprintCanvas canvas;
    private PropertyInspector inspector;
    private CombatPreview preview;
    private WorkbenchProject previewOwner;
    private EditBox search;
    private CombatGraph clipboard;
    private CombatFormat clipboardFormat;
    private long jsonRevision = -1;
    private WorkbenchProject jsonProject;
    private String jsonText = "";

    public CombatWorkbenchScreen(Screen parent, EntityNPCInterface npc, Consumer<String> applyConfig) {
        super(Component.translatable("cnpcefaddon.workbench.title"));
        this.parent = parent; this.npc = npc; this.applyConfig = applyConfig;
        drafts.add(new Draft(WorkbenchProject.create()));
        animationIds = AnimationManager.getInstance().getAnimations(a -> true).keySet().stream().map(Object::toString).sorted().toList();
    }

    private Draft draft() { return drafts.get(activeDraft); }
    private WorkbenchProject project() { return draft().project; }
    private CombatGraph.Node node() { return project().graph.nodes.get(draft().selection); }
    private JsonObject inspected() { return node() == null ? project().document : node().data; }
    private void message(String text) { status = text == null ? tr("error.unknown") : text; }
    private void run(Runnable action) { try { action.run(); } catch (RuntimeException e) { message(e.getMessage()); refresh(); } }
    private boolean flush() { return inspector == null || inspector.flush(); }
    private void refresh() { rebuild = true; }
    private void button(int x, int y, int w, String text, Runnable action) {
        Button b = WorkbenchStyle.button(x, y, w, text, () -> run(() -> { if (flush()) action.run(); }));
        addRenderableWidget(b);
    }

    private void text(int x, int y, int w, int h, Supplier<String> value) { addRenderableWidget(new WorkbenchText(font, x, y, w, h, value)); }

    @Override protected void init() {
        super.init();
        closePreview(); clearWidgets(); canvas = null; inspector = null; search = null; libraryGrid = null; rebuild = false; timelineX = -1;
        navWidth = drawer && width >= 720 ? 112 : 30;
        bodyX = navWidth + 8; bodyWidth = width - bodyX - 8;
        button(5, 7, navWidth - 10, drawer ? "«" : "»", () -> { drawer = !drawer; refresh(); });
        for (int i = 0; i < NAV_ORDER.length; i++) {
            int target = NAV_ORDER[i];
            button(5, 48 + i * 25, navWidth - 10, navWidth > 30 ? tr(PAGES[target]) : "" + (i + 1), () -> {
                if (target == 4 && page != 4) { animationReturnPage = page; animationReturnOffset = listOffset; }
                page = target; if (target == 4) previewAnimationId = ""; listOffset = 0; status = ""; refresh();
            });
        }
        button(5, height - 28, navWidth - 10, navWidth > 30 ? tr("back.npc") : "←", this::onClose);
        int top = bodyX;
        if (page != 1) {
            button(top, 43, 68, tr("new"), () -> { drafts.add(new Draft(WorkbenchProject.create())); activeDraft = drafts.size() - 1; page = 2; refresh(); });
            button(top + 72, 43, 50, tr("copy"), this::copyProject);
            button(top + 126, 43, 36, tr("undo"), () -> history(false));
            button(top + 166, 43, 36, tr("redo"), () -> history(true));
            button(top + 206, 43, 68, tr("save"), () -> saveProject(false));
            button(top + 278, 43, 48, tr("save_as"), () -> saveProject(true));
            button(top + 330, 43, 82, tr("export_pack"), () -> export(true));
            button(top + 416, 43, 96, tr("select_apply"), () -> { page = 1; listOffset = 0; refresh(); });
            button(top + 516, 43, 58, tr("projects"), this::projectMenu);
            if (bodyWidth > 635) button(top + 578, 43, 66, tr("reset"), () -> confirm(tr("reset.confirm"), () -> { project().reset(); refresh(); }));
        }
        if (page == 0) configPage();
        else if (page == 1) presetPage();
        else if (page == 2) graphPage();
        else if (page == 3) comboPage();
        else if (page == 4) animationPage();
        else if (page == 5) filePage();
        else validationPage();
        WorkbenchNetwork.receiver = this::receive;
        if (!opened) { opened = true; requestIndex(); }
    }

    private void searchBox(int x, int y, int w, String placeholder) {
        search = addRenderableWidget(new EditBox(font, x, y, w, 18, Component.literal(placeholder)));
        search.setHint(Component.literal(font.plainSubstrByWidth(placeholder, search.getInnerWidth())));
        search.setTooltip(Tooltip.create(Component.literal(placeholder)));
        search.setMaxLength(512); search.setValue(searches.getOrDefault(page, ""));
        search.setResponder(value -> { searches.put(page, value); listOffset = 0; libraryOffset = 0; refresh(); });
    }

    private void history(boolean redo) {
        closePreview(); if (redo) project().redo(); else project().undo();
        draft().selected.retainAll(project().graph.nodes.keySet());
        if (node() == null) draft().selection = "";
        inspector = null; refresh();
    }

    private void configPage() {
        int x = bodyX, w = Math.min(760, bodyWidth);
        String[] sections = {tr("model"), tr("section.attributes"), tr("section.motions"), tr("section.weapons"), tr("section.all")};
        for (int i = 0; i < sections.length; i++) { int section = i;
            button(x + i * 86, 74, 82, (configSection == i ? "● " : "") + sections[i], () -> { configSection = section; refresh(); });
        }
        int bottom = showConfigJson ? height - 155 : height - 58;
        inspector = addRenderableWidget(new PropertyInspector(font, x, 104, w, bottom - 110, project(), () -> project().document, this::message));
        if (configSection != 4) inspector.onlyFields(JsonPath.leaves(project().document).stream().filter(p -> switch (configSection) {
            case 0 -> !p.substring(1).contains("/");
            case 1 -> p.startsWith("/attributes/");
            case 2 -> p.startsWith("/default_livingmotions/") || p.startsWith("/stun_animations/") || p.startsWith("/livingMotion");
            default -> p.startsWith("/combat_behavior/") || p.startsWith("/combatBehaviors/");
        }).map(p -> p.substring(1)).collect(java.util.stream.Collectors.toSet()));
        bottom = 104 + inspector.getHeight() + 8;
        button(x, bottom, 100, tr("identity"), this::editIdentity);
        button(x + 104, bottom, 100, tr("edit_json"), this::editDocument);
        button(x + 208, bottom, 100, tr(showConfigJson ? "hide_json" : "show_json"), () -> { showConfigJson = !showConfigJson; refresh(); });
        if (showConfigJson) text(x, bottom + 26, w, height - bottom - 54, this::jsonPreview);
    }

    private void applyLoadedConfig() {
        Draft selected = page == 1 ? presetDraft : draft();
        if (selected == null) throw new IllegalArgumentException(tr("error.select_preset"));
        WorkbenchProject project = selected.project;
        ResourceLocation id = ResourceLocation.tryParse(project.id);
        if (id == null || !NpcPatchReloadListener.AVAILABLE_MODELS.contains(id))
            throw new IllegalArgumentException(tr("error.not_loaded", project.id));
        if (!selected.serverLoaded) throw new IllegalArgumentException(tr("error.server_preset"));
        if (!project.id.equals(selected.serverResource) || !project.nativeJson().equals(selected.serverDocument))
            throw new IllegalArgumentException(tr("error.snapshot"));
        applyConfig.accept(project.id);
        message(tr("applied", project.id));
    }

    private String catalogTitle(Catalog entry) {
        String name = entry.local != null ? entry.local.id() : entry.name;
        String leaf = name.substring(Math.max(name.lastIndexOf('/'), name.indexOf(':')) + 1).replace(".json", "");
        return entry.local != null && !entry.local.error().isEmpty() ? tr("parse_error", leaf) : leaf;
    }

    private void presetPage() {
        int listWidth = Math.min(520, bodyWidth * 3 / 5), x = bodyX + listWidth + 12, w = Math.min(400, bodyWidth - listWidth - 12);
        searchBox(bodyX, 46, listWidth - 152, tr("search.presets"));
        button(bodyX + listWidth - 148, 45, 82, tr(onlyApplicablePresets ? "presets.applicable" : "presets.all"), () -> { onlyApplicablePresets = !onlyApplicablePresets; listOffset = 0; refresh(); });
        button(bodyX + listWidth - 62, 45, 62, tr("refresh"), this::requestIndex);
        List<Catalog> list = filteredCatalog();
        int listHeight = Math.min(height - 108, Math.max(48, (list.size() + 1) / 2 * 24) + 15);
        libraryGrid = addRenderableWidget(new WorkbenchGrid(font, bodyX, 76, listWidth, listHeight, 2,
                list.stream().map(entry -> new WorkbenchGrid.Entry(entry.name,
                        catalogTitle(entry), () -> run(() -> open(entry, true)))).toList(),
                listOffset, offset -> listOffset = offset, () -> selectedPreset == null ? "" : selectedPreset.name));
        Button apply = WorkbenchStyle.button(x, 98, 116, tr("apply"), () -> run(this::applyLoadedConfig));
        apply.active = presetDraft != null && presetDraft.serverLoaded && NpcPatchReloadListener.AVAILABLE_MODELS.contains(ResourceLocation.tryParse(presetProject.id));
        addRenderableWidget(apply);
        Button edit = WorkbenchStyle.button(x + 122, 98, 104, tr("edit_copy"), () -> run(() -> {
            WorkbenchProject copy = WorkbenchProject.fromJson(presetProject.toJson());
            copy.edit(() -> { copy.id += "_copy"; copy.source = "预设副本 · " + copy.source; });
            closePreview(); drafts.add(new Draft(copy)); activeDraft = drafts.size() - 1; page = 0; refresh();
            message(tr("copy_opened"));
        }));
        edit.active = presetProject != null; addRenderableWidget(edit);
        if (presetProject != null) {
            int h = Math.min(320, height - 212);
            createPreview(x, 160, w, h);
            button(x, 166 + h, 72, tr("play"), () -> { if (preview != null) preview.playing = !preview.playing; });
            button(x + 78, 166 + h, 72, tr("reset_view"), () -> { if (preview != null) preview.model.setCameraTransform(PreviewModel.DEFAULT_ZOOM, 0, 180, 0, 0); });
        }
    }

    private void comboPage() {
        String query = searches.getOrDefault(3, "").toLowerCase(Locale.ROOT);
        List<CombatGraph.Node> routes = project().graph.nodes.values().stream().filter(n -> n.kind == CombatGraph.Kind.ROUTE)
                .filter(n -> query.isEmpty() || (n.name + " " + n.group + " " + WorkbenchLabels.group(project(), n.slot) + " " + n.slot).toLowerCase(Locale.ROOT).contains(query)
                        || routeNodes(n.id).stream().map(project().graph.nodes::get).anyMatch(a -> (WorkbenchLabels.node(a) + " " + a.data).toLowerCase(Locale.ROOT).contains(query))).toList();
        CombatGraph.Node route = project().graph.nodes.get(comboRoute);
        if (route == null || !routes.contains(route)) route = routes.contains(node()) ? node() : routes.stream().findFirst().orElse(null);
        comboRoute = route == null ? "" : route.id;
        draft().selection = comboRoute;
        int listWidth = Math.max(160, Math.min(220, bodyWidth / 4)), rightWidth = Math.max(200, Math.min(300, bodyWidth / 3));
        int middleX = bodyX + listWidth + 8, rightX = bodyX + Math.min(1000, bodyWidth) - rightWidth, middleWidth = rightX - middleX - 8;
        searchBox(bodyX, 72, listWidth - 2, tr("search.routes"));
        button(bodyX, 98, listWidth / 2 - 2, tr("route.new"), this::newRoute);
        button(bodyX + listWidth / 2, 98, listWidth / 2 - 2, tr("route.copy"), () -> {
            if (comboRoute.isEmpty()) throw new IllegalArgumentException(tr("error.select_route"));
            Set<String> ids = routeNodes(comboRoute);
            project().edit(() -> {
                Set<String> copied = project().graph.paste(project().graph, ids, 0, 100);
                CombatGraph.Node copy = copied.stream().map(project().graph.nodes::get).filter(n -> n.kind == CombatGraph.Kind.ROUTE).findFirst().orElseThrow();
                copy.name = project().graph.nodes.get(comboRoute).name + " 副本";
                if (project().format == CombatFormat.COMBAT_EVOLUTION) copy.data.addProperty("rootName", copy.name);
                comboRoute = copy.id;
            }); refresh();
        });
        int count = Math.max(1, (height - 230) / 49);
        listOffset = Math.min(listOffset, Math.max(0, routes.size() - 1));
        for (int i = listOffset; i < Math.min(routes.size(), listOffset + count); i++) {
            CombatGraph.Node entry = routes.get(i); int y = 126 + (i - listOffset) * 49;
            String first = project().graph.children(entry.id).stream().findFirst().map(WorkbenchLabels::node).orElse(tr("route.add_action"));
            button(bodyX, y, listWidth, (entry.id.equals(comboRoute) ? "● " : "") + WorkbenchLabels.node(entry) + " · " + first, () -> {
                comboRoute = entry.id; draft().selection = entry.id; comboOffset = 0; selectedBranch = 0;
                run(() -> previewSelected(false)); refresh();
            });
            text(bodyX + 2, y + 23, listWidth - 4, 22, () -> WorkbenchLabels.group(project(), entry.slot));
        }
        pagination(routes.size(), count, bodyX, height - 96, listWidth);
        text(bodyX + 73, height - 96, listWidth - 73, 20, () -> routes.isEmpty() ? tr("route.no_match") : (listOffset + 1) + "–" + Math.min(routes.size(), listOffset + count) + " / " + routes.size());
        button(bodyX, height - 69, listWidth / 2 - 2, tr("route.rename"), this::renameNode);
        button(bodyX + listWidth / 2, height - 69, listWidth / 2 - 2, tr("route.delete"), () -> {
            if (comboRoute.isEmpty()) return;
            Set<String> ids = routeNodes(comboRoute);
            confirm(tr("route.delete_confirm", ids.size() - 1), () -> {
                project().edit(() -> project().graph.delete(ids)); comboRoute = ""; draft().selection = ""; refresh();
            });
        });
        if (route == null) {
            text(middleX, 100, middleWidth + rightWidth, 110, () -> tr(query.isEmpty() ? "route.empty" : "route.search_empty")); return;
        }
        CombatGraph.Node selected = route;
        button(rightX, 72, rightWidth, tr("route.weapon", WorkbenchLabels.group(project(), route.slot)), () -> {
            menu(tr("route.choose_weapon"), project().graph.slots.stream().map(slot -> choice(WorkbenchLabels.group(project(), slot), () -> {
                project().edit(() -> selected.slot = slot); refresh();
            })).toList());
        });
        inspector = addRenderableWidget(new PropertyInspector(font, rightX, 99, rightWidth, height - 235, project(), () -> selected.data, this::message));
        int actionsY = 105 + inspector.getHeight();
        button(rightX, actionsY, rightWidth / 2 - 2, tr("route.conditions"), () -> {
            var first = project().graph.children(selected.id).stream().findFirst().orElseThrow(() -> new IllegalArgumentException(tr("error.first_action")));
            draft().selection = first.id; page = 2; focusNode(first); refresh();
            message(tr("route.conditions_hint"));
        });
        button(rightX + rightWidth / 2, actionsY, rightWidth / 2 - 2, tr("route.json"), this::editNode);
        button(middleX, 72, Math.min(152, middleWidth), tr("route.blueprint"), () -> { draft().selection = selected.id; draft().selected.clear(); draft().selected.add(selected.id); page = 2; focusNode(selected); refresh(); });
        int previewHeight = Math.max(120, Math.min(245, (height - 240) / 2));
        createPreview(middleX, 98, middleWidth, previewHeight);
        int sequenceY = 103 + previewHeight;
        text(middleX, sequenceY, middleWidth, 22, () -> tr("route.sequence"));
        var paths = CombatPreview.routes(project().graph, selected.id);
        List<CombatGraph.Node> sequence = paths.isEmpty() ? List.of() : paths.get(Math.floorMod(selectedBranch, paths.size())).stream().filter(n -> n.kind != CombatGraph.Kind.ROUTE).toList();
        int columns = middleWidth >= 380 ? 2 : 1, cellWidth = Math.min(260, middleWidth / columns);
        int visible = Math.max(1, (height - 139 - sequenceY) / 24) * columns;
        comboOffset = Math.min(comboOffset, Math.max(0, sequence.size() - visible));
        for (int i = comboOffset; i < Math.min(sequence.size(), comboOffset + visible); i++) {
            CombatGraph.Node action = sequence.get(i);
            button(middleX + (i - comboOffset) % columns * cellWidth, sequenceY + 25 + (i - comboOffset) / columns * 24, cellWidth - 4, (i + 1) + ". " + WorkbenchLabels.node(action), () -> {
                draft().selection = action.id; draft().selected.clear(); draft().selected.add(action.id); page = 2; focusNode(action); refresh();
            });
        }
        timelineX = middleX;
        playbackControls(middleX, height - 98, width - middleX - 8);
    }

    private Set<String> routeNodes(String root) {
        Set<String> result = new LinkedHashSet<>(); ArrayDeque<String> pending = new ArrayDeque<>(); pending.add(root);
        while (!pending.isEmpty()) { String id = pending.remove(); if (result.add(id)) project().graph.children(id).forEach(n -> pending.add(n.id)); }
        return result;
    }
    private void focusNode(CombatGraph.Node n) { draft().view.x = 15 - n.x * draft().view.zoom; draft().view.y = 15 - n.y * draft().view.zoom; }
    private void newRoute() {
        project().edit(() -> { var n = NativeAdapter.of(project().format).newRoute(project().document, project().graph); comboRoute = n.id; draft().selection = n.id; draft().selected.clear(); draft().selected.add(n.id); }); refresh();
    }

    private List<Catalog> filteredCatalog() {
        String query = searches.getOrDefault(page, "").toLowerCase(Locale.ROOT);
        return catalog.stream().filter(e -> ceLoaded || e.format() != CombatFormat.COMBAT_EVOLUTION)
                .filter(e -> page != 1 || !onlyApplicablePresets || e.applicable())
                .filter(e -> (e.name + " " + e.source + " " + WorkbenchLabels.format(e.format())).toLowerCase(Locale.ROOT).contains(query))
                .sorted(Comparator.comparing((Catalog e) -> !e.applicable()).thenComparing(this::catalogTitle).thenComparing(Catalog::name)).toList();
    }

    private void graphPage() {
        int libraryWidth = Math.max(160, Math.min(220, bodyWidth / 4));
        int rightWidth = Math.max(160, Math.min(255, bodyWidth / 3));
        int canvasX = bodyX + libraryWidth + 4, rightX = width - rightWidth - 8;
        int graphBottom = height - 103;
        searchBox(bodyX, 72, libraryWidth - 2, tr("search.nodes"));
        button(bodyX, 96, libraryWidth / 2 - 2, tr("route.add"), this::newRoute);
        button(bodyX + libraryWidth / 2, 96, libraryWidth / 2 - 2, tr(libraryAnimations ? "nodes" : "animations"), () -> { libraryAnimations = !libraryAnimations; libraryOffset = 0; refresh(); });
        List<String> library = libraryAnimations ? filteredAnimations() : NativeAdapter.of(project().format).templates().stream().filter(t -> WorkbenchLabels.template(t).toLowerCase(Locale.ROOT).contains(searches.getOrDefault(page, "").toLowerCase(Locale.ROOT))).toList();
        int libraryHeight = Math.min(graphBottom - 150, Math.max(24, (library.size() + 1) / 2 * 24) + 15);
        libraryGrid = addRenderableWidget(new WorkbenchGrid(font, bodyX, 122, libraryWidth - 2, libraryHeight, 2,
                library.stream().map(type -> new WorkbenchGrid.Entry(type, libraryAnimations ? WorkbenchLabels.animation(type) : WorkbenchLabels.template(type),
                        () -> { if (libraryAnimations) draggingAnimation = type; else draggingTemplate = type; })).toList(),
                libraryOffset, offset -> libraryOffset = offset, () -> previewAnimationId));
        button(bodyX, 126 + libraryHeight, libraryWidth - 2, tr("node.menu"), this::nodeMenu);
        canvas = addRenderableWidget(new BlueprintCanvas(font, canvasX, 72, Math.max(70, rightX - canvasX - 4), Math.max(80, graphBottom - 72), project(), draft().view, draft().selected,
                id -> { if (!id.equals(draft().selection)) { draft().selection = id; if (node() != null) run(() -> previewSelected(false)); refresh(); } }, this::message));
        button(rightX, 72, rightWidth / 3 - 2, tr("animation.select"), () -> { animationReturnPage = 2; page = 4; previewAnimationId = ""; listOffset = 0; refresh(); });
        button(rightX + rightWidth / 3, 72, rightWidth / 3 - 2, tr("events"), this::eventMenu);
        button(rightX + rightWidth * 2 / 3, 72, rightWidth / 3 - 2, tr("phases"), this::editPhases);
        int previewHeight = Math.max(105, Math.min(190, (graphBottom - 118) / 3));
        int previewY = 116, optionsY = previewY + previewHeight + 4, inspectorY = optionsY + 24;
        text(rightX, 96, rightWidth, 18, () -> tr("preview.action", node() == null ? tr("preview.select") : WorkbenchLabels.node(node())));
        if (showNodeJson) addRenderableWidget(new WorkbenchText(font, rightX, previewY, rightWidth, previewHeight, () -> WorkbenchProject.GSON.toJson(inspected())));
        else createPreview(rightX, previewY, rightWidth, previewHeight);
        button(rightX, optionsY, rightWidth - 44, tr("preview.options"), this::previewOptions);
        button(rightX + rightWidth - 40, optionsY, 40, showNodeJson ? tr("model") : "JSON", () -> { showNodeJson = !showNodeJson; refresh(); });
        text(rightX, inspectorY, rightWidth, 18, () -> tr("parameters", node() == null ? tr("config") : WorkbenchLabels.node(node())));
        inspector = addRenderableWidget(new PropertyInspector(font, rightX, inspectorY + 20, rightWidth, Math.max(45, graphBottom - inspectorY - 20), project(), this::inspected, this::message));
        timelineX = canvasX;
        playbackControls(canvasX, graphBottom + 5, bodyWidth - libraryWidth);
    }

    private void playbackControls(int x, int y, int available) {
        button(x, y, 68, tr("preview.route"), () -> previewSelected(false));
        button(x + 72, y, 54, tr("preview.branch"), () -> { selectedBranch++; previewSelected(true); if (page == 3) refresh(); });
        button(x + 130, y, 42, tr("play"), () -> { if (preview != null) preview.playing = !preview.playing; });
        button(x + 176, y, 24, "<", () -> { if (preview != null) { preview.playing = false; preview.seek(preview.time - 0.05); } });
        button(x + 204, y, 24, ">", () -> { if (preview != null) { preview.playing = false; preview.seek(preview.time + 0.05); } });
        button(x + 232, y, 40, tr("loop"), () -> { if (preview != null) { preview.loop = !preview.loop; message(tr("toggle", tr("loop"), tr(preview.loop ? "on" : "off"))); } });
        if (available > 340) button(x + 276, y, 55, tr("reset_view"), () -> { if (preview != null) preview.model.setCameraTransform(PreviewModel.DEFAULT_ZOOM, 0, 180, 0, 0); });
        if (available > 400) button(x + 335, y, 58, tr("weapon.items"), this::chooseWeapon);
    }

    private void animationPage() {
        int listWidth = Math.max(300, Math.min(470, bodyWidth * 3 / 5)), x = bodyX + listWidth + 8, w = bodyWidth - listWidth - 8;
        searchBox(bodyX, 72, listWidth - 65, tr("search.animations"));
        button(bodyX + listWidth - 61, 71, 57, tr(animationFilter.equals("全部") ? "filter.all" : animationFilter.equals("攻击") ? "filter.attack" : "filter.other"), () -> { animationFilter = animationFilter.equals("全部") ? "攻击" : animationFilter.equals("攻击") ? "其他" : "全部"; listOffset = 0; refresh(); });
        List<String> ids = filteredAnimations();
        libraryGrid = addRenderableWidget(new WorkbenchGrid(font, bodyX, 98, listWidth, height - 128, 2,
                ids.stream().map(id -> new WorkbenchGrid.Entry(id, WorkbenchLabels.animation(id) + " · " + id.substring(0, id.indexOf(':')),
                        () -> run(() -> previewAnimation(id)))).toList(), listOffset, offset -> listOffset = offset,
                () -> previewAnimationId.isEmpty() && node() != null ? JsonPath.text(node().data, "animation", "") : previewAnimationId));
        String returnName = tr(animationReturnPage == 2 ? "blueprint" : animationReturnPage == 3 ? "combos" : PAGES[animationReturnPage]);
        button(x, 72, Math.min(264, w), tr("animation.return", returnName), this::returnFromAnimations);
        createPreview(x, 98, w, Math.max(100, height - 260));
        text(x, height - 156, w, 48, () -> tr("animation.target", preview == null || preview.current() == null ? tr("animation.choose_left") : preview.current().animation(),
                node() != null && node().kind == CombatGraph.Kind.ACTION ? WorkbenchLabels.node(node()) : tr("animation.no_target")));
        button(x, height - 104, Math.min(148, w / 2 - 2), tr("animation.assign"), () -> {
            if (preview == null || preview.current() == null || node() == null || node().kind != CombatGraph.Kind.ACTION) throw new IllegalArgumentException(tr("error.select_action_animation"));
            String id = preview.current().animation(); project().edit(() -> node().data.addProperty("animation", id));
            page = 2; refresh(); message(tr("animation.assigned", id));
        });
        int secondX = x + Math.min(152, w / 2 + 2);
        button(secondX, height - 104, Math.min(112, w / 2 - 2), tr("animation.reference"), () -> { if (node() != null) previewAnimation(JsonPath.text(node().data, "animation", "")); });
        button(x, height - 78, Math.min(264, w), tr("animation.add"), () -> {
            if (preview == null || preview.current() == null) throw new IllegalArgumentException(tr("error.select_animation"));
            String id = preview.current().animation();
            double px = node() == null ? 230 : node().x + 190, py = node() == null ? 80 : node().y;
            addAnimationNode(id, px, py); focusNode(node()); page = 2; refresh();
        });
        button(x, height - 52, 52, tr("play"), () -> { if (preview != null) preview.playing = !preview.playing; });
        button(x + 56, height - 52, 24, "<", () -> { if (preview != null) { preview.playing = false; preview.seek(preview.time - 0.05); } });
        button(x + 84, height - 52, 24, ">", () -> { if (preview != null) { preview.playing = false; preview.seek(preview.time + 0.05); } });
        button(x + 112, height - 52, 90, tr("reset_view"), () -> { if (preview != null) preview.model.setCameraTransform(PreviewModel.DEFAULT_ZOOM, 0, 180, 0, 0); });
    }

    private void returnFromAnimations() { page = animationReturnPage; listOffset = animationReturnOffset; refresh(); }

    private List<String> filteredAnimations() {
        String query = searches.getOrDefault(page, "").toLowerCase(Locale.ROOT);
        return animationIds.stream().filter(id -> (id + " " + WorkbenchLabels.animation(id)).toLowerCase(Locale.ROOT).contains(query)).filter(id -> animationFilter.equals("全部") || (AnimationManager.byKey(id).get() instanceof AttackAnimation) == animationFilter.equals("攻击")).toList();
    }

    private void filePage() {
        int x = bodyX, y = 76;
        button(x, y, 150, tr("file.import"), () -> dialog(tr("file.import_title"), tr("file.import_hint", WorkbenchLabels.format(importFormat)), "", value -> {
            try {
                List<WorkbenchFiles.Entry> entries = WorkbenchFiles.read(Path.of(value.strip()), importFormat);
                for (var entry : entries) catalog.add(new Catalog(entry.id() + " · " + entry.format().label, entry.source(), entry));
                if (entries.size() == 1 && entries.get(0).error().isEmpty()) open(catalog.get(catalog.size() - 1));
                message(tr("file.imported", entries.size())); page = 0;
            } catch (IOException e) { throw new IllegalArgumentException(e.getMessage(), e); }
        }));
        button(x + 156, y, 130, tr("file.save"), () -> saveProject(true));
        button(x + 292, y, Math.min(160, bodyWidth - 292), tr("file.format", WorkbenchLabels.format(importFormat)), () -> {
            importFormat = importFormat == CombatFormat.INDESTRUCTIBLE ? CombatFormat.EPIC_FIGHT : importFormat == CombatFormat.EPIC_FIGHT && ceLoaded ? CombatFormat.COMBAT_EVOLUTION : CombatFormat.INDESTRUCTIBLE; refresh();
        });
        button(x, y + 27, 150, tr("file.export_json"), () -> export(false));
        button(x + 156, y + 27, 130, tr("file.export_all"), () -> export(true));
        button(x, y + 54, 150, tr("file.identity"), this::editIdentity);
        button(x + 156, y + 54, 130, tr("file.folder"), () -> {
            Path dir = workDirectory(); try { Files.createDirectories(dir); } catch (IOException e) { throw new IllegalArgumentException(e.getMessage(), e); }
            net.minecraft.Util.getPlatform().openFile(dir.toFile());
        });
        addRenderableWidget(new WorkbenchText(font, x, y + 90, bodyWidth, height - y - 120, () ->
                tr("file.description", WorkbenchLabels.format(project().format), project().id, WorkbenchLabels.source(project().source), project().format.npcDirectory, project().format.nativeDirectory)));
    }

    private void validationPage() {
        button(bodyX, 74, 100, tr("validate"), this::refresh);
        List<String> errors = validate(project());
        String report = tr("validation.report", WorkbenchLabels.format(project().format), project().id, project().graph.nodes.size(),
                project().graph.nodes.values().stream().filter(n -> n.kind == CombatGraph.Kind.ROUTE).count()) + "\n\n"
                + (errors.isEmpty() ? tr("validation.passed") : String.join("\n", errors));
        addRenderableWidget(new WorkbenchText(font, bodyX, 102, bodyWidth, height - 132, () -> report));
    }

    private List<String> validate(WorkbenchProject p) {
        List<String> errors = new ArrayList<>(WorkbenchValidation.check(p, id -> ResourceLocation.tryParse(id) != null && AnimationManager.byKey(id) != null, ceLoaded));
        for (CombatGraph.Node n : p.graph.nodes.values()) {
            List<JsonElement> conditions = new ArrayList<>();
            if (n.kind == CombatGraph.Kind.CONDITION) conditions.add(n.data);
            else JsonPath.array(n.data, "conditions").forEach(conditions::add);
            for (JsonElement value : conditions) {
                try {
                    JsonObject condition = value.getAsJsonObject();
                    String name = JsonPath.text(condition, p.format == CombatFormat.COMBAT_EVOLUTION ? "type" : "predicate", "");
                    ResourceLocation id = ResourceLocation.tryParse(name.contains(":") ? name : "epicfight:" + name);
                    var provider = id == null ? null : yesman.epicfight.data.conditions.EpicFightConditions.getConditionOrNull(id);
                    if (provider == null) errors.add(tr("error.condition_unknown", WorkbenchLabels.node(n), name));
                    else provider.get().read(net.minecraft.nbt.TagParser.parseTag(condition.toString()));
                } catch (Exception e) { errors.add(tr("error.condition_invalid", WorkbenchLabels.node(n), e.getMessage())); }
            }
            try {
                JsonObject params = JsonPath.object(n.data, "animationParams");
                if (params.has("playSpeed") && (!params.get("playSpeed").isJsonPrimitive() || !params.get("playSpeed").getAsJsonPrimitive().isNumber())) errors.add(tr("error.numeric_field", WorkbenchLabels.node(n), "playSpeed"));
                JsonElement phases = params.get("phaseParams");
                if (phases == null || phases.isJsonArray() && phases.getAsJsonArray().isEmpty()) continue;
                var animation = AnimationManager.byKey(JsonPath.text(n.data, "animation", JsonPath.text(n.data, "counterAnimation", "")));
                int count = animation != null && animation.get() instanceof AttackAnimation attack ? attack.phases.length : 0;
                for (JsonElement value : phases.getAsJsonArray()) {
                    JsonObject phase = value.getAsJsonObject(); double index = JsonPath.number(phase, "phase", -1);
                    for (String key : List.of("phase", "damageMultiplier", "impactMultiplier", "armorNegationMultiplier"))
                        if (phase.has(key) && (!phase.get(key).isJsonPrimitive() || !phase.get(key).getAsJsonPrimitive().isNumber())) errors.add(tr("error.numeric_field", WorkbenchLabels.node(n), key));
                    if (index != Math.rint(index) || index < -1 || index >= count) errors.add(tr("error.phase_index", WorkbenchLabels.node(n), count));
                    String stun = JsonPath.text(phase, "stunType", "DEFAULT").toUpperCase(Locale.ROOT);
                    if (!stun.equals("DEFAULT")) yesman.epicfight.world.damagesource.StunType.valueOf(stun);
                }
            } catch (RuntimeException e) { errors.add(tr("error.phase_invalid", WorkbenchLabels.node(n), e.getMessage())); }
        }
        return errors.stream().distinct().toList();
    }

    private void pagination(int size, int count, int x, int y, int w) {
        button(x, y, 32, "<", () -> { listOffset = Math.max(0, listOffset - count); refresh(); });
        button(x + 36, y, 32, ">", () -> { if (listOffset + count < size) listOffset += count; refresh(); });
    }

    private void createPreview(int x, int y, int w, int h) {
        try {
            WorkbenchProject viewed = page == 1 ? presetProject : project();
            ResourceLocation texture = npc.textureLocation;
            ItemStack weapon = npc.getMainHandItem().copy();
            ResourceLocation itemId = ResourceLocation.tryParse(JsonPath.text(viewed.preview, "weapon", ""));
            String stackData = JsonPath.text(viewed.preview, "weaponStack", "");
            if (!stackData.isEmpty()) {
                try { weapon = ItemStack.of(TagParser.parseTag(stackData)); }
                catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new IllegalArgumentException(tr("error.weapon_data"), e); }
            } else if (itemId != null && ForgeRegistries.ITEMS.containsKey(itemId)) weapon = new ItemStack(ForgeRegistries.ITEMS.getValue(itemId));
            preview = new CombatPreview(x, y, w, h, viewed.document, texture, npc, weapon, npc.getOffhandItem());
            previewOwner = viewed;
            addWidget(preview.model); previewError = "";
            String start = previewStart();
            List<List<CombatGraph.Node>> routes = start.isEmpty() ? List.of() : CombatPreview.routes(viewed.graph, start);
            List<CombatGraph.Node> nodes = routes.isEmpty() ? List.of() : routes.get(Math.floorMod(selectedBranch, routes.size()));
            if (page == 4) {
                String animation = previewAnimationId;
                if (animation.isEmpty() && node() != null && node().kind == CombatGraph.Kind.ACTION)
                    animation = JsonPath.text(node().data, "animation", "");
                if (!animation.isEmpty()) {
                    JsonObject data = new JsonObject(); data.addProperty("animation", animation);
                    nodes = List.of(new CombatGraph.Node("library", CombatGraph.Kind.ACTION, data, 0, 0));
                } else nodes = List.of();
            }
            String previewKey = previewKey(start);
            previewSessionKey = previewKey;
            JsonObject savedState = previewStates.get(viewed);
            boolean restore = savedState != null && JsonPath.text(savedState, "key", "").equals(previewKey);
            if (!nodes.isEmpty()) {
                preview.load(nodes);
                if (restore) {
                    preview.seek(JsonPath.number(savedState, "time", 0));
                    preview.playing = Boolean.parseBoolean(JsonPath.text(savedState, "playing", "false"));
                    preview.loop = Boolean.parseBoolean(JsonPath.text(savedState, "loop", "false"));
                }
            } else if (page == 2 || page == 3) {
                previewError = tr("preview.select_node");
            }
            preview.loop = restore ? preview.loop : Boolean.parseBoolean(JsonPath.text(viewed.preview, "loop", "false"));
            preview.speed = JsonPath.number(viewed.preview, "speed", 1);
            preview.model.skeleton = Boolean.parseBoolean(JsonPath.text(viewed.preview, "skeleton", "false"));
            preview.model.trails = Boolean.parseBoolean(JsonPath.text(viewed.preview, "trails", "true"));
            preview.model.showWeapon = Boolean.parseBoolean(JsonPath.text(viewed.preview, "showWeapon", "true"));
            JsonObject camera = restore ? JsonPath.object(savedState, "camera") : JsonPath.object(viewed.preview, "camera");
            preview.model.setCameraTransform(JsonPath.number(camera, "zoom", PreviewModel.DEFAULT_ZOOM), (float)JsonPath.number(camera, "pitch", 0),
                    (float)JsonPath.number(camera, "yaw", 180), (float)JsonPath.number(camera, "x", 0), (float)JsonPath.number(camera, "y", 0));
            String target = JsonPath.text(viewed.preview, "targetModel", "");
            if (!target.isEmpty()) {
                preview.model.targetMesh = yesman.epicfight.api.client.model.Meshes.<yesman.epicfight.api.client.model.SkinnedMesh>getOrCreate(ResourceLocation.parse(target), loader -> loader.loadSkinnedMesh(yesman.epicfight.api.client.model.SkinnedMesh::new));
                preview.model.targetArmature = yesman.epicfight.gameasset.Armatures.getOrCreate(ResourceLocation.parse(JsonPath.text(viewed.preview, "targetArmature", "epicfight:entity/biped")), yesman.epicfight.api.model.Armature::new).get().deepCopy();
                preview.model.targetDistance = JsonPath.number(viewed.preview, "targetDistance", 2);
            }
            previewRevision = viewed.revision;
        } catch (RuntimeException e) { previewError = tr("preview.unavailable", e.getMessage()); if (preview != null) { removeWidget(preview.model); preview.close(); preview = null; } }
    }
    private String previewKey(String start) {
        return page + ":" + start + ":" + selectedBranch + ":" + previewAnimationId + ":" + (page == 1 ? presetProject : project()).revision;
    }
    private String previewStart() {
        WorkbenchProject viewed = page == 1 ? presetProject : project();
        String start = page == 1 ? "" : page == 3 ? comboRoute : draft().selection;
        return start.isEmpty() || !viewed.graph.nodes.containsKey(start)
                ? viewed.graph.nodes.values().stream().filter(n -> n.kind == CombatGraph.Kind.ROUTE).map(n -> n.id).findFirst().orElse("") : start;
    }
    private void closePreview() {
        if (preview == null) return;
        if (previewOwner != null) {
            JsonObject state = new JsonObject(); state.addProperty("key", previewSessionKey);
            state.addProperty("time", preview.time); state.addProperty("playing", preview.playing);
            state.addProperty("loop", preview.loop);
            state.add("camera", preview.model.camera()); previewStates.put(previewOwner, state);
        }
        removeWidget(preview.model); preview.close(); preview = null; previewOwner = null;
    }

    private void previewSelected(boolean branch) {
        if (preview == null) throw new IllegalArgumentException(previewError.isEmpty() ? tr("preview.not_ready") : previewError);
        String start = previewStart();
        var routes = CombatPreview.routes(project().graph, start);
        if (routes.isEmpty()) { preview.clear(); throw new IllegalArgumentException(tr("preview.no_route")); }
        if (!branch) selectedBranch = 0;
        selectedBranch %= routes.size(); preview.load(routes.get(selectedBranch)); previewRevision = project().revision; previewSessionKey = previewKey(start); previewError = "";
        message(tr("preview.branch_status", selectedBranch + 1, routes.size()));
    }
    private void previewAnimation(String id) {
        if (preview == null) throw new IllegalArgumentException(previewError);
        previewAnimationId = id;
        JsonObject data = new JsonObject(); data.addProperty("animation", id);
        preview.load(List.of(new CombatGraph.Node("library", CombatGraph.Kind.ACTION, data, 0, 0)));
        previewSessionKey = previewKey(previewStart());
        message(id);
    }

    private void addNode(String template, double x, double y) {
        project().edit(() -> {
            var n = project().graph.add(template.endsWith("条件") ? CombatGraph.Kind.CONDITION : CombatGraph.Kind.ACTION, NativeAdapter.of(project().format).action(template), x, y);
            n.name = template; draft().selection = n.id; draft().selected.clear(); draft().selected.add(n.id);
        }); refresh();
    }
    private void addAnimationNode(String id, double x, double y) {
        addNode("攻击动画", x, y); project().edit(() -> { node().data.addProperty("animation", id); node().name = id; });
    }
    private void copyNodes() {
        if (draft().selected.isEmpty()) throw new IllegalArgumentException(tr("error.select_nodes"));
        clipboard = new CombatGraph(); clipboard.paste(project().graph, draft().selected, 0, 0); clipboardFormat = project().format;
        message(tr("node.copied", clipboard.nodes.size()));
    }
    private void pasteNodes() {
        if (clipboard == null) return;
        if (clipboardFormat != project().format) throw new IllegalArgumentException(tr("error.mixed_formats"));
        project().edit(() -> {
            CombatGraph source = CombatGraph.fromJson(clipboard.toJson());
            for (CombatGraph.Node n : source.nodes.values()) if (n.kind == CombatGraph.Kind.ROUTE && !project().graph.slots.contains(n.slot))
                n.slot = project().graph.slots.stream().findFirst().orElseThrow(() -> new IllegalArgumentException(tr("error.create_route")));
            Set<String> ids = project().graph.paste(source, source.nodes.keySet(), 35, 35);
            draft().selected.clear(); draft().selected.addAll(ids); draft().selection = ids.iterator().next();
        }); refresh();
    }
    private void groupSelection() {
        List<CombatGraph.Node> nodes = project().graph.nodes.values().stream().filter(n -> draft().selected.contains(n.id) && n.kind != CombatGraph.Kind.ROUTE).sorted(Comparator.comparingDouble(n -> n.x)).toList();
        if (nodes.isEmpty()) throw new IllegalArgumentException(tr("error.select_actions"));
        project().edit(() -> {
            CombatGraph.Node route = NativeAdapter.of(project().format).newRoute(project().document, project().graph);
            route.x = nodes.get(0).x - 190; route.y = nodes.get(0).y;
            project().graph.edges.removeIf(e -> draft().selected.contains(e.to()) || draft().selected.contains(e.from()));
            CombatGraph.Node previous = route;
            for (CombatGraph.Node n : nodes) { project().graph.connect(previous.id, n.id); previous = n; }
            draft().selection = route.id;
        }); refresh();
    }
    private void renameNode() {
        if (node() == null) throw new IllegalArgumentException(tr("error.select_node_route"));
        CombatGraph.Node n = node();
        dialog(tr("node.identity"), tr("node.identity_hint"), "name=" + n.name + "\ngroup=" + n.group + "\nreturnRoute=" + n.returnRoute + "\nslot=" + n.slot, value -> project().edit(() -> {
            for (String line : value.split("\n")) { String[] pair = line.split("=", 2); if (pair.length != 2) continue;
                switch (pair[0]) {
                    case "name", "名称" -> { n.name = pair[1]; if (n.kind == CombatGraph.Kind.ROUTE && project().format == CombatFormat.COMBAT_EVOLUTION) n.data.addProperty("rootName", n.name); }
                    case "group", "分组" -> n.group = pair[1]; case "returnRoute", "返回线路" -> n.returnRoute = pair[1];
                    case "slot", "行为组" -> { if (n.kind == CombatGraph.Kind.ROUTE && !project().graph.slots.contains(pair[1])) throw new IllegalArgumentException(tr("error.group_path")); n.slot = pair[1]; }
                }
            }
        }));
    }

    private void editNode() {
        JsonObject data = inspected(); String id = draft().selection;
        dialog(tr("node.json_title"), tr("node.json_hint"), WorkbenchProject.GSON.toJson(data), value -> {
            JsonObject replacement = JsonParser.parseString(value).getAsJsonObject();
            project().edit(() -> { if (id.isEmpty()) { project().document = replacement; project().graph = NativeAdapter.of(project().format).read(replacement); }
                else project().graph.nodes.get(id).data = replacement; });
        });
    }
    private void editDocument() {
        dialog(tr("json.title"), tr("json.hint"), WorkbenchProject.GSON.toJson(project().nativeJson()), value -> {
            JsonObject data = JsonParser.parseString(value).getAsJsonObject();
            project().edit(() -> { project().document = data; project().graph = NativeAdapter.of(project().format).read(data); draft().selection = ""; draft().selected.clear(); });
        });
    }
    private void editPhases() {
        CombatGraph.Node n = node(); if (n == null) throw new IllegalArgumentException(tr("error.select_attack"));
        var accessor = AnimationManager.byKey(JsonPath.text(n.data, "animation", ""));
        if (accessor == null || !(accessor.get() instanceof AttackAnimation attack)) throw new IllegalArgumentException(tr("error.not_attack"));
        if (project().format != CombatFormat.COMBAT_EVOLUTION) { message(tr("phases.unsupported", attack.phases.length)); return; }
        JsonArray phases = JsonPath.array(JsonPath.object(n.data, "animationParams"), "phaseParams").deepCopy();
        if (phases.isEmpty()) for (int i = 0; i < attack.phases.length; i++) { JsonObject phase = new JsonObject(); phase.addProperty("phase", i); phase.addProperty("damageMultiplier", 1.0); phase.addProperty("impactMultiplier", 1.0); phase.addProperty("armorNegationMultiplier", 1.0); phase.addProperty("stunType", "DEFAULT"); phases.add(phase); }
        project().edit(() -> { JsonObject params = JsonPath.object(n.data, "animationParams"); params.add("phaseParams", phases); n.data.add("animationParams", params); });
        minecraft.setScreen(new WorkbenchArrayScreen(this, tr("phases.title", attack.phases.length), project(), phases, () -> {
            JsonObject phase = new JsonObject(); phase.addProperty("phase", -1); phase.addProperty("damageMultiplier", 1.0); phase.addProperty("impactMultiplier", 1.0); phase.addProperty("armorNegationMultiplier", 1.0); phase.addProperty("stunType", "DEFAULT"); return phase;
        }));
    }

    private void menu(String title, List<WorkbenchMenu.Choice> choices) { minecraft.setScreen(new WorkbenchMenu(this, title, choices)); }
    private WorkbenchMenu.Choice choice(String name, Runnable action) { return new WorkbenchMenu.Choice(name, () -> run(action)); }
    private void nodeMenu() {
        menu(tr("node.menu_title"), List.of(choice(tr("node.group"), this::groupSelection), choice(tr("node.rename"), this::renameNode),
                choice(tr("node.copy"), this::copyNodes), choice(tr("node.paste"), this::pasteNodes),
                choice(tr("node.delete"), () -> { project().edit(() -> project().graph.delete(draft().selected)); draft().selected.clear(); draft().selection = ""; refresh(); }),
                choice(tr("node.compare"), () -> {
                    List<CombatGraph.Node> routes = project().graph.nodes.values().stream().filter(n -> n.kind == CombatGraph.Kind.ROUTE && draft().selected.contains(n.id)).toList();
                    if (routes.isEmpty()) throw new IllegalArgumentException(tr("error.select_routes"));
                    draft().selection = routes.get(comparisonRoute++ % routes.size()).id; previewSelected(false);
                }), choice(tr("node.focus"), () -> {
                    CombatGraph.Node n = node(); if (n == null) n = project().graph.nodes.values().stream().findFirst().orElse(null);
                    if (n != null) { draft().view.x = 15 - n.x * draft().view.zoom; draft().view.y = 15 - n.y * draft().view.zoom; }
                }), choice(tr("node.edit_json"), this::editNode)));
    }

    private void eventMenu() {
        if (node() == null || node().kind != CombatGraph.Kind.ACTION) throw new IllegalArgumentException(tr("error.select_action"));
        if (project().format == CombatFormat.EPIC_FIGHT) throw new IllegalArgumentException(tr("error.ef_events"));
        boolean ce = project().format == CombatFormat.COMBAT_EVOLUTION;
        List<WorkbenchMenu.Choice> choices = new ArrayList<>(List.of(choice(tr("events.time"), () -> editEvents(ce ? "timeEvents" : "command_list")),
                choice(tr("events.hit"), () -> editEvents(ce ? "hitEvents" : "hit_command_list")),
                choice(tr("events.block"), () -> editEvents(ce ? "blockedEvents" : "blocked_command_list"))));
        if (ce) choices.add(choice(tr("events.start"), () -> editEvents("onBehaviorStart")));
        menu(tr("events"), choices);
    }
    private void editEvents(String key) {
        CombatGraph.Node n = node();
        if (!key.equals("onBehaviorStart") && !n.data.has("animation")) throw new IllegalArgumentException(tr("error.event_action"));
        if (n.data.has(key) && !n.data.get(key).isJsonArray()) throw new IllegalArgumentException(tr("error.event_array", key));
        JsonArray events = JsonPath.array(n.data, key);
        if (events.asList().stream().anyMatch(e -> !e.isJsonObject())) throw new IllegalArgumentException(tr("error.event_object", key));
        if (!n.data.has(key)) project().edit(() -> n.data.add(key, events));
        minecraft.setScreen(new WorkbenchArrayScreen(this, tr("events.title", key), project(), events, () -> {
            JsonObject event = new JsonObject(); event.addProperty("command", "");
            boolean ce = project().format == CombatFormat.COMBAT_EVOLUTION;
            event.addProperty(ce ? "onTarget" : "execute_at_target", false);
            if (key.equals("command_list")) event.addProperty("time", 0.0);
            if (key.equals("timeEvents")) { event.addProperty("type", "IN_TIME"); event.addProperty("timeStart", 0.0); event.addProperty("timeEnd", 1.0); }
            if (key.equals("hitEvents")) { event.addProperty("type", "SUCCESS"); event.addProperty("phase", -1); }
            if (key.equals("blockedEvents")) { event.addProperty("phase", -1); event.addProperty("parried", false); }
            if (key.equals("blocked_command_list")) event.addProperty("is_parry", false);
            return event;
        }));
    }
    private void chooseWeapon() {
        menu(tr("weapon.source"), List.of(choice(tr("weapon.npc"), () -> {
            project().edit(() -> { project().preview.remove("weapon"); project().preview.remove("weaponStack"); }); refresh();
        }), choice(tr("weapon.player"), () -> {
            ItemStack stack = minecraft.player.getMainHandItem().copy();
            project().edit(() -> { project().preview.remove("weapon"); project().preview.addProperty("weaponStack", stack.save(new CompoundTag()).toString()); }); refresh();
        }), choice(tr("weapon.registry"), () -> dialog(tr("weapon.title"), tr("weapon.hint"), ForgeRegistries.ITEMS.getKey(npc.getMainHandItem().getItem()).toString(), value -> {
            ResourceLocation id = ResourceLocation.tryParse(value.strip());
            if (id == null || !ForgeRegistries.ITEMS.containsKey(id)) throw new IllegalArgumentException(tr("error.item_missing"));
            project().edit(() -> { project().preview.remove("weaponStack"); project().preview.addProperty("weapon", id.toString()); });
        }))));
    }

    private void previewOptions() {
        closePreview();
        JsonObject settings = project().preview.deepCopy();
        if (!settings.has("skeleton")) settings.addProperty("skeleton", false);
        if (!settings.has("trails")) settings.addProperty("trails", true);
        if (!settings.has("targetModel")) settings.addProperty("targetModel", "");
        if (!settings.has("targetArmature")) settings.addProperty("targetArmature", "epicfight:entity/biped");
        if (!settings.has("targetDistance")) settings.addProperty("targetDistance", 2.0);
        if (!settings.has("speed")) settings.addProperty("speed", 1.0);
        if (!settings.has("loop")) settings.addProperty("loop", false);
        if (!settings.has("showWeapon")) settings.addProperty("showWeapon", true);
        project().edit(() -> project().preview = settings);
        minecraft.setScreen(new PreviewSettingsScreen(this, project()));
    }

    private void copyProject() {
        WorkbenchProject copy = WorkbenchProject.fromJson(project().toJson());
        copy.edit(() -> { copy.id += "_copy"; copy.source = "工作副本 · " + copy.source; });
        drafts.add(new Draft(copy)); activeDraft = drafts.size() - 1; refresh();
    }
    private void projectMenu() {
        List<WorkbenchMenu.Choice> choices = new ArrayList<>();
        for (int i = 0; i < drafts.size(); i++) {
            int index = i; WorkbenchProject p = drafts.get(i).project;
            choices.add(choice((i == activeDraft ? "● " : "") + p.id + (p.dirty() ? " *" : ""), () -> { closePreview(); activeDraft = index; refresh(); }));
        }
        choices.add(choice(tr("project.close"), () -> {
            Runnable close = () -> { closePreview(); drafts.remove(activeDraft); if (drafts.isEmpty()) drafts.add(new Draft(WorkbenchProject.create())); activeDraft = Math.min(activeDraft, drafts.size() - 1); refresh(); };
            if (project().dirty()) confirm(tr("project.close_confirm"), close); else close.run();
        }));
        menu(tr("project.list_title"), choices);
    }
    private void editIdentity() {
        dialog(tr("identity.title"), tr("identity.hint"), project().id + "\n" + project().directory, value -> {
            String[] lines = value.strip().split("\n");
            if (lines.length != 2) throw new IllegalArgumentException(tr("identity.error"));
            project().edit(() -> { project().id = lines[0].strip(); project().directory = lines[1].strip(); WorkbenchFiles.nativePath(project()); });
        });
    }
    private Path workDirectory() { return minecraft.gameDirectory.toPath().resolve("cnpcef-workbench"); }
    private void saveProject(boolean as) {
        if (!as && draft().savedPath != null) { writeProject(draft().savedPath, true); return; }
        String filename = project().id.replace(':', '_').replace('/', '_') + ".efblueprint.json";
        dialog(tr("save"), tr("save.hint"), workDirectory().resolve(filename).toString(), value -> {
            Path path = Path.of(value.strip());
            if (Files.exists(path)) confirm(tr("save.overwrite", path), () -> writeProject(path, true)); else writeProject(path, false);
        });
    }
    private void writeProject(Path path, boolean overwrite) {
        closePreview();
        try { WorkbenchFiles.save(path, project().toJson(), overwrite); draft().savedPath = path; project().markSaved(); message(tr("saved", path)); }
        catch (IOException e) { throw new IllegalArgumentException(e.getMessage(), e); }
        refresh();
    }
    private void export(boolean pack) {
        List<WorkbenchProject> projects = pack ? drafts.stream().map(d -> d.project).toList() : List.of(project());
        List<String> errors = projects.stream().flatMap(p -> validate(p).stream().map(e -> p.id + "：" + e)).toList();
        if (!errors.isEmpty()) { page = 6; refresh(); throw new IllegalArgumentException(tr("export.blocked", errors.get(0))); }
        String review = tr("export.review", projects.stream().map(p -> WorkbenchLabels.format(p.format)).distinct().toList(), projects.size(),
                String.join("\n", projects.stream().map(WorkbenchFiles::nativePath).toList()));
        confirm(review, () -> dialog(tr("export.title", pack ? tr("datapack_zip") : WorkbenchLabels.format(project().format) + " JSON"), tr("export.hint"), workDirectory().resolve(pack ? "combat-datapack.zip" : project().id.replace(':', '_').replace('/', '_') + ".json").toString(), value -> {
            Path path = Path.of(value.strip());
            Consumer<Boolean> write = overwrite -> {
                try { if (pack) WorkbenchFiles.exportPack(path, projects, overwrite); else WorkbenchFiles.save(path, projects.get(0).nativeJson(), overwrite); message(tr("exported", path)); }
                catch (IOException e) { throw new IllegalArgumentException(e.getMessage(), e); }
            };
            if (Files.exists(path)) confirm(tr("export.overwrite", path, projects.size()), () -> write.accept(true)); else write.accept(false);
        }));
    }

    private void dialog(String title, String hint, String value, Consumer<String> accept) { minecraft.setScreen(new WorkbenchDialog(this, title, hint, value, accept)); }
    private void confirm(String text, Runnable action) {
        minecraft.setScreen(new ConfirmScreen(yes -> { minecraft.setScreen(this); if (yes) run(action); }, Component.literal(tr("confirm.title")), Component.literal(text)));
    }

    private void requestIndex() {
        if (page == 1) closePreview();
        presetProject = null; presetDraft = null; selectedPreset = null;
        chunks = null; NetworkHandler.CHANNEL.sendToServer(new WorkbenchNetwork.Request(++requestToken, ""));
        message(tr("catalog.loading")); refresh();
    }
    private void open(Catalog entry) { open(entry, false, false); }
    private void open(Catalog entry, boolean preset) { open(entry, preset, false); }
    private void open(Catalog entry, boolean preset, boolean serverLoaded) {
        if (preset) selectedPreset = entry;
        if (entry.local != null) {
            WorkbenchProject p = entry.local.open();
            if (p.format == CombatFormat.COMBAT_EVOLUTION && !ceLoaded) throw new IllegalArgumentException(tr("error.ce_missing"));
            if (preset) { closePreview(); presetProject = p; presetDraft = new Draft(p, serverLoaded); selectedBranch = 0; }
            else { closePreview(); drafts.add(new Draft(p, serverLoaded)); activeDraft = drafts.size() - 1; comboRoute = ""; }
            refresh();
        } else {
            chunks = null; requestedSource = entry.source; requestedPreset = preset;
            if (preset) { closePreview(); presetProject = null; presetDraft = null; refresh(); }
            NetworkHandler.CHANNEL.sendToServer(new WorkbenchNetwork.Request(++requestToken, entry.name)); message(tr("catalog.reading", entry.name));
        }
    }
    private void receive(WorkbenchNetwork.Reply reply) {
        if (reply.token() != requestToken) return;
        if (chunks == null) chunks = new String[reply.count()];
        if (chunks.length != reply.count()) { chunks = null; message(tr("error.chunks")); return; }
        chunks[reply.index()] = reply.text();
        if (Arrays.stream(chunks).anyMatch(Objects::isNull)) return;
        String text = String.join("", chunks); chunks = null;
        run(() -> {
            if (reply.resource().equals("ERROR")) {
                message(switch (text) {
                    case "读取服务器数据包需要管理员权限" -> tr("network.permission");
                    case "无效战斗配置资源路径" -> tr("network.path");
                    case "配置超过 16 MiB" -> tr("file.json_size");
                    case "资源目录超过 16 MiB" -> tr("network.catalog_size");
                    default -> text;
                });
                return;
            }
            if (reply.resource().equals("INDEX")) {
                catalog.removeIf(c -> c.local == null);
                for (JsonElement e : JsonParser.parseString(text).getAsJsonArray()) {
                    JsonObject item = e.getAsJsonObject(); catalog.add(new Catalog(item.get("path").getAsString(), item.get("source").getAsString(), null));
                }
                message(tr("catalog.refreshed"));
            } else {
                ResourceLocation id = ResourceLocation.parse(reply.resource());
                WorkbenchFiles.Entry entry = WorkbenchFiles.parse("data/" + id.getNamespace() + "/" + id.getPath(), requestedSource, text, CombatFormat.INDESTRUCTIBLE);
                Catalog loaded = new Catalog(reply.resource(), requestedSource, entry);
                open(loaded, requestedPreset, id.getPath().startsWith(entry.format().npcDirectory + "/")); message(tr(requestedPreset ? "catalog.selected" : "catalog.opened", entry.id()));
            }
            refresh();
        });
    }

    private String jsonPreview() {
        if (jsonProject != project() || jsonRevision != project().revision) {
            jsonProject = project(); jsonRevision = project().revision;
            try { jsonText = WorkbenchProject.GSON.toJson(project().nativeJson()); }
            catch (RuntimeException e) { jsonText = tr("json.blocked", e.getMessage(), WorkbenchProject.GSON.toJson(inspected())); }
        }
        return jsonText;
    }

    @Override public void tick() {
        if (rebuild && !mouseDown) {
            if (!flush()) return;
            boolean searching = search != null && search.isFocused(); int cursor = searching ? search.getCursorPosition() : 0;
            init(); if (searching && search != null) { setFocused(search); search.setFocused(true); search.moveCursorTo(cursor); }
        }
        if (search != null) search.tick();
        if (preview != null) {
            try {
                if (page != 1 && previewRevision != project().revision && page != 4) previewSelected(true);
                previewRevision = previewOwner.revision;
                preview.tick();
            } catch (RuntimeException e) { previewError = tr("preview.unavailable", e.getMessage()); closePreview(); }
        }
    }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, WorkbenchStyle.BACKGROUND);
        g.fill(0, 0, navWidth, height, WorkbenchStyle.PANEL);
        for (int i = 0; i < NAV_ORDER.length; i++) if (NAV_ORDER[i] == page) g.fill(0, 48 + i * 25, 3, 68 + i * 25, WorkbenchStyle.ACCENT);
        String title = page == 1 ? tr("presets.title") : tr(PAGES[page]) + "   " + project().id + (project().dirty() ? tr("dirty") : "");
        long otherDirty = drafts.stream().filter(d -> d != draft() && d.project.dirty()).count();
        if (page != 1 && otherDirty > 0) title += tr("dirty.others", otherDirty);
        g.drawString(font, font.plainSubstrByWidth(title, bodyWidth), bodyX, 8, WorkbenchStyle.ACCENT, false);
        ResourceLocation bound = ((IDataDisplay)npc.display).getEFModel();
        String context = tr("npc.context", npc.getDisplayName().getString(), bound == null ? tr("none") : bound);
        g.drawString(font, font.plainSubstrByWidth(context, bodyWidth), bodyX, 24, WorkbenchStyle.MUTED, false);
        super.render(g, mx, my, partial);
        if (preview != null) {
            try { preview.render(g, mx, my, partial); }
            catch (RuntimeException e) { previewError = tr("preview.failed", e.getMessage()); closePreview(); }
        }
        if (canvas != null) canvas.playing = preview == null ? "" : preview.node();
        if (page == 1) {
            int x = bodyX + Math.min(520, bodyWidth * 3 / 5) + 12, w = Math.min(400, width - x - 8);
            String name = presetProject == null ? tr("presets.choose") : catalogTitle(selectedPreset);
            String detail = presetProject == null ? tr("presets.choose_hint") : presetProject.id;
            g.drawString(font, font.plainSubstrByWidth(name, w), x, 49, WorkbenchStyle.TEXT, false);
            g.drawString(font, font.plainSubstrByWidth(detail, w), x, 66, WorkbenchStyle.MUTED, false);
            if (presetProject != null) {
                String state = presetDraft.serverLoaded && NpcPatchReloadListener.AVAILABLE_MODELS.contains(ResourceLocation.tryParse(presetProject.id))
                        ? tr("presets.ready", WorkbenchLabels.format(presetProject.format)) : tr("presets.edit_only");
                g.drawString(font, font.plainSubstrByWidth(state, w), x, 132, WorkbenchStyle.MUTED, false);
                if (mx >= x && mx < x + w && my >= 45 && my < 85) setTooltipForNextRenderPass(Component.literal(tr("presets.source", presetProject.id, WorkbenchLabels.source(presetProject.source))));
            }
        }
        if (timelineX >= 0) renderTimeline(g, mx, my);
        g.fill(bodyX, height - 22, width, height, WorkbenchStyle.BACKGROUND);
        if (!previewError.isEmpty() && page >= 1 && page <= 4) {
            g.drawString(font, font.plainSubstrByWidth(previewError, bodyWidth), bodyX, height - 32, WorkbenchStyle.ERROR, false);
            if (mx >= bodyX && my >= height - 34 && my < height - 22)
                setTooltipForNextRenderPass(font.split(Component.literal(previewError), Math.min(520, bodyWidth)));
        }
        String help = switch (page) {
            case 0 -> tr("help.config");
            case 1 -> tr("help.presets");
            case 2 -> tr("help.blueprint");
            case 3 -> tr("help.combos");
            case 4 -> tr("help.animations");
            default -> tr("help.files");
        };
        g.drawString(font, font.plainSubstrByWidth(status.isEmpty() ? help : status, bodyWidth), bodyX, height - 15, WorkbenchStyle.MUTED, false);
        if (mx >= bodyX && my >= height - 22) setTooltipForNextRenderPass(font.split(Component.literal(status.isEmpty() ? help : status), Math.min(520, bodyWidth)));
    }
    private void renderTimeline(GuiGraphics g, int mx, int my) {
        int x = timelineX, y = height - 69, w = width - x - 8;
        g.fill(x, y, x + w, y + 21, WorkbenchStyle.PANEL);
        if (preview == null || preview.steps.isEmpty()) return;
        double total = preview.duration(), cursor = 0;
        for (CombatPreview.Step step : preview.steps) {
            int left = x + (int)(cursor / total * w); cursor += step.duration(); int right = x + (int)(cursor / total * w);
            g.fill(left, y, right - 1, y + 18, step.node().equals(preview.node()) ? 0xFF805A9E : WorkbenchStyle.BORDER);
            CombatGraph.Node action = project().graph.nodes.get(step.node());
            if (right - left > 24) g.drawString(font, font.plainSubstrByWidth(action == null ? WorkbenchLabels.animation(step.animation()) : WorkbenchLabels.node(action), right - left - 5), left + 3, y + 5, WorkbenchStyle.TEXT, false);
        }
        int pointer = x + (int)(preview.time / total * w); g.fill(pointer, y - 2, pointer + 1, y + 23, WorkbenchStyle.ACCENT);
        var step = preview.current();
        String info = String.format(Locale.ROOT, "%.2f / %.2fs · %s", preview.time, total, preview.phaseInfo());
        if (step != null) {
            JsonObject modifiers = JsonPath.object(step.data(), "damage_modifier");
            if (project().format == CombatFormat.COMBAT_EVOLUTION) {
                JsonObject phase = new JsonObject();
                for (JsonElement entry : JsonPath.array(JsonPath.object(step.data(), "animationParams"), "phaseParams")) if (entry.isJsonObject() && JsonPath.number(entry.getAsJsonObject(), "phase", -1) == -1) phase = entry.getAsJsonObject();
                for (JsonElement entry : JsonPath.array(JsonPath.object(step.data(), "animationParams"), "phaseParams")) if (entry.isJsonObject() && JsonPath.number(entry.getAsJsonObject(), "phase", -1) == preview.phaseIndex()) phase = entry.getAsJsonObject();
                modifiers = new JsonObject(); modifiers.addProperty("damage", JsonPath.number(phase, "damageMultiplier", 1));
                modifiers.addProperty("impact", JsonPath.number(phase, "impactMultiplier", 1)); modifiers.addProperty("armor_negation", JsonPath.number(phase, "armorNegationMultiplier", 1));
            }
            info += tr("timeline.stats", step.speed(), JsonPath.number(modifiers, "damage", 1), JsonPath.number(modifiers, "impact", 1),
                    JsonPath.number(modifiers, "armor_negation", 1), JsonPath.number(step.data(), "stamina", JsonPath.number(step.data(), "staminaCost", 0)), step.transition());
        }
        g.drawString(font, font.plainSubstrByWidth(info, w), x, y + 25, WorkbenchStyle.MUTED, false);
        if (mx >= x && mx < x + w && my >= y && my < height - 22) {
            CombatGraph.Node currentNode = project().graph.nodes.get(preview.node()), next = project().graph.nodes.get(preview.nextNode());
            setTooltipForNextRenderPass(Component.literal(tr("timeline.nodes", info, currentNode == null ? step.animation() : WorkbenchLabels.node(currentNode), next == null ? tr("end") : WorkbenchLabels.node(next))));
        }
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inspector != null && !inspector.isMouseOver(x, y) && !flush()) return true;
        mouseDown = true;
        if (timelineX >= 0 && y >= height - 71 && y <= height - 48 && x >= timelineX && preview != null && !preview.steps.isEmpty()) {
            timelineDragging = true; preview.playing = false; seekMouse(x); return true;
        }
        canvasDragging = canvas != null && canvas.isMouseOver(x, y);
        modelDragging = preview != null && preview.model.isMouseOver(x, y);
        return super.mouseClicked(x, y, button);
    }
    private void seekMouse(double x) { preview.seek(Math.max(0, Math.min(1, (x - timelineX) / (width - timelineX - 8))) * preview.duration()); }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (timelineDragging) { seekMouse(x); return true; }
        if (!draggingTemplate.isEmpty() && canvas != null && canvas.isMouseOver(x, y)) return true;
        if (!draggingAnimation.isEmpty()) return true;
        if (canvasDragging && canvas != null) return canvas.mouseDragged(x, y, button, dx, dy);
        if (modelDragging && preview != null) return preview.model.mouseDragged(x, y, button, dx, dy);
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        mouseDown = false;
        if (!draggingTemplate.isEmpty() && canvas != null) {
            String template = draggingTemplate;
            if (canvas.isMouseOver(x, y)) run(() -> addNode(template, canvas.worldX(x), canvas.worldY(y)));
            else if (x < canvas.getX() && x >= bodyX) run(() -> addNode(template, canvas.worldX(canvas.getX() + 40), canvas.worldY(canvas.getY() + 40)));
        }
        draggingTemplate = ""; timelineDragging = false;
        if (!draggingAnimation.isEmpty() && canvas != null) {
            String animation = draggingAnimation;
            run(() -> {
                if (canvas.isMouseOver(x, y)) {
                    CombatGraph.Node target = canvas.hit(x, y);
                    if (target != null && target.kind == CombatGraph.Kind.ACTION) project().edit(() -> { target.data.addProperty("animation", animation); target.name = animation; });
                    else addAnimationNode(animation, canvas.worldX(x), canvas.worldY(y));
                    refresh();
                } else previewAnimation(animation);
            });
        }
        draggingAnimation = "";
        if (canvasDragging && canvas != null) { canvasDragging = false; return canvas.mouseReleased(x, y, button); }
        modelDragging = false;
        return super.mouseReleased(x, y, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double amount) {
        if (page == 3 && preview != null && x >= preview.model.getX() && x < preview.model.getX() + preview.model.getWidth() && y > preview.model.getY() + preview.model.getHeight() && y < height - 103) {
            comboOffset = Math.max(0, comboOffset - (int)Math.signum(amount) * 2); refresh(); return true;
        }
        return super.mouseScrolled(x, y, amount);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && page == 4) { if (flush()) returnFromAnimations(); return true; }
        if (page == 1) return super.keyPressed(key, scan, mods);
        if (hasControlDown() && key == GLFW.GLFW_KEY_S) { if (flush()) run(() -> saveProject(hasShiftDown())); return true; }
        if (hasControlDown() && key == GLFW.GLFW_KEY_Z) { history(false); return true; }
        if (hasControlDown() && key == GLFW.GLFW_KEY_Y) { history(true); return true; }
        if (getFocused() instanceof EditBox || getFocused() == inspector) return super.keyPressed(key, scan, mods);
        if (hasControlDown()) {
            if (key == GLFW.GLFW_KEY_C) { run(this::copyNodes); return true; }
            if (key == GLFW.GLFW_KEY_V) { run(this::pasteNodes); return true; }
            if (key == GLFW.GLFW_KEY_A && canvas != null) { draft().selected.addAll(project().graph.nodes.keySet()); return true; }
        }
        if (key == GLFW.GLFW_KEY_DELETE && canvas != null) { project().edit(() -> project().graph.delete(draft().selected)); draft().selected.clear(); draft().selection = ""; refresh(); return true; }
        return super.keyPressed(key, scan, mods);
    }
    @Override public void onClose() {
        if (!flush()) return;
        closePreview();
        List<String> unsaved = drafts.stream().filter(d -> d.project.dirty()).map(d -> d.project.id).toList();
        if (!unsaved.isEmpty()) confirm(tr("close.confirm", String.join(", ", unsaved)), () -> { WorkbenchNetwork.receiver = reply -> {}; minecraft.setScreen(parent); });
        else { WorkbenchNetwork.receiver = reply -> {}; minecraft.setScreen(parent); }
    }
    @Override public void removed() {
        closePreview(); mouseDown = canvasDragging = modelDragging = false;
        super.removed();
    }
    @Override public boolean isPauseScreen() { return false; }
}
