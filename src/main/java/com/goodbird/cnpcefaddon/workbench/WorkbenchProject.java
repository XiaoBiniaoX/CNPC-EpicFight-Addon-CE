package com.goodbird.cnpcefaddon.workbench;

import com.google.gson.*;
import java.util.*;

public final class WorkbenchProject {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create();
    public CombatFormat format;
    public String id, directory, source;
    public JsonObject document, original, preview = new JsonObject();
    public CombatGraph graph;
    private final Deque<JsonObject> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String saved;
    public long revision;
    private boolean dirty;

    public WorkbenchProject(CombatFormat format, String id, String directory, String source, JsonObject data) {
        this.format = format; this.id = id; this.directory = directory; this.source = source;
        original = data.deepCopy(); document = data.deepCopy(); graph = NativeAdapter.of(format).read(document);
        markSaved();
    }

    public static WorkbenchProject create() {
        JsonObject json = new JsonObject();
        json.addProperty("model", "epicfight:entity/biped"); json.addProperty("armature", "epicfight:entity/biped");
        json.addProperty("renderer", "zombie"); json.addProperty("isHumanoid", true); json.addProperty("faction", "undead");
        JsonObject attributes = new JsonObject();
        attributes.addProperty("max_stamina", 15.0); attributes.addProperty("stamina_regan_multiply", 1.0);
        attributes.addProperty("stamina_regan_delay", 30); attributes.addProperty("max_stun_shield", 0.0);
        attributes.addProperty("attack_radius", 1.5); attributes.addProperty("guard_radius", 3.0);
        json.add("attributes", attributes);
        json.add("default_livingmotions", new JsonObject()); json.add("stun_animations", new JsonObject());
        json.add("combat_behavior", new JsonArray());
        WorkbenchProject project = new WorkbenchProject(CombatFormat.INDESTRUCTIBLE, "customnpcs:new_combat", CombatFormat.INDESTRUCTIBLE.npcDirectory, "新建工作副本", json);
        project.edit(() -> NativeAdapter.of(project.format).newRoute(project.document, project.graph));
        project.markSaved();
        return project;
    }

    public void checkpoint() {
        undo.addLast(toJson());
        if (undo.size() > 80) undo.removeFirst();
        redo.clear();
        changed();
    }

    public void changed() { revision++; dirty = true; graph.invalidate(); }

    public void edit(Runnable change) {
        JsonObject before = toJson();
        try { change.run(); }
        catch (RuntimeException e) { if (!before.equals(toJson())) restore(before); throw e; }
        if (!before.equals(toJson())) {
            undo.addLast(before); if (undo.size() > 80) undo.removeFirst(); redo.clear();
            changed();
        }
    }

    public void undo() { if (!undo.isEmpty()) { redo.addLast(toJson()); restore(undo.removeLast()); changed(); dirty = !toJson().toString().equals(saved); } }
    public void redo() { if (!redo.isEmpty()) { undo.addLast(toJson()); restore(redo.removeLast()); changed(); dirty = !toJson().toString().equals(saved); } }
    public void reset() { edit(() -> { document = original.deepCopy(); graph = NativeAdapter.of(format).read(document); }); }
    public boolean dirty() { return dirty; }
    public void markSaved() { saved = toJson().toString(); dirty = false; }

    public JsonObject nativeJson() { return NativeAdapter.of(format).write(document, graph, format); }

    public JsonObject toJson() {
        JsonObject root = new JsonObject(); root.addProperty("efblueprint", 1); root.addProperty("format", format.name());
        root.addProperty("id", id); root.addProperty("directory", directory); root.addProperty("source", source);
        root.add("document", document.deepCopy()); root.add("original", original.deepCopy());
        root.add("graph", graph.toJson()); root.add("preview", preview.deepCopy());
        return root;
    }

    private void restore(JsonObject root) {
        format = CombatFormat.valueOf(root.get("format").getAsString()); id = root.get("id").getAsString();
        directory = root.get("directory").getAsString(); source = root.get("source").getAsString();
        document = root.getAsJsonObject("document").deepCopy(); original = root.getAsJsonObject("original").deepCopy();
        graph = CombatGraph.fromJson(root.getAsJsonObject("graph")); preview = JsonPath.object(root, "preview").deepCopy();
    }

    public static WorkbenchProject fromJson(JsonObject root) {
        if (!root.has("efblueprint") || root.get("efblueprint").getAsInt() != 1) throw new IllegalArgumentException(WorkbenchI18n.tr("file.project_version"));
        WorkbenchProject project = new WorkbenchProject(CombatFormat.INDESTRUCTIBLE, "", "", "", new JsonObject());
        project.restore(root); project.markSaved(); return project;
    }
}
