package com.goodbird.cnpcefaddon.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.google.gson.*;
import java.util.*;

/** Graph metadata is saved only in .efblueprint.json, never in native mobpatch files. */
public final class CombatGraph {
    public enum Kind { ROUTE, ACTION, CONDITION }
    public static final class Node {
        public String id, name, slot = "", group = "", returnRoute = "";
        public Kind kind;
        public JsonObject data;
        public double x, y;
        public boolean childArrayPresent;

        public Node(String id, Kind kind, JsonObject data, double x, double y) {
            this.id = id; this.kind = kind; this.data = data; this.x = x; this.y = y;
            this.name = kind == Kind.ROUTE ? "连招线路" : kind == Kind.CONDITION ? "条件" : JsonPath.text(data, "animation", data.has("guard") ? "防御 / 招架" : "动作");
        }
    }
    public record Edge(String from, String to) {}
    public final LinkedHashMap<String, Node> nodes = new LinkedHashMap<>();
    public final List<Edge> edges = new ArrayList<>();
    public final LinkedHashSet<String> slots = new LinkedHashSet<>();
    private Map<String, List<Node>> adjacency;

    public void invalidate() { adjacency = null; }

    public Node add(Kind kind, JsonObject data, double x, double y) {
        Node node = new Node(UUID.randomUUID().toString(), kind, data, x, y);
        nodes.put(node.id, node);
        invalidate();
        return node;
    }

    public List<Node> children(String id) {
        if (adjacency == null) {
            adjacency = new HashMap<>();
            for (Edge edge : edges) {
                Node child = nodes.get(edge.to);
                if (child != null) adjacency.computeIfAbsent(edge.from, key -> new ArrayList<>()).add(child);
            }
        }
        return adjacency.getOrDefault(id, List.of());
    }

    public void connect(String from, String to) {
        if (from.equals(to)) throw new IllegalArgumentException(tr("graph.self"));
        if (!nodes.containsKey(from) || !nodes.containsKey(to)) throw new IllegalArgumentException(tr("graph.endpoint"));
        if (nodes.get(to).kind == Kind.ROUTE) throw new IllegalArgumentException(tr("graph.return"));
        if (reachable(to, from, new HashSet<>())) throw new IllegalArgumentException(tr("graph.cycle_connect"));
        Edge edge = new Edge(from, to);
        if (!edges.contains(edge)) { edges.add(edge); invalidate(); }
    }

    private boolean reachable(String from, String target, Set<String> visited) {
        return from.equals(target) || visited.add(from) && children(from).stream().anyMatch(n -> reachable(n.id, target, visited));
    }

    public void delete(Set<String> selected) {
        selected.forEach(nodes::remove);
        edges.removeIf(e -> selected.contains(e.from) || selected.contains(e.to));
        nodes.values().stream().filter(n -> selected.contains(n.returnRoute)).forEach(n -> n.returnRoute = "");
        invalidate();
    }

    public Set<String> paste(CombatGraph source, Set<String> selected, double dx, double dy) {
        Map<String, String> ids = new LinkedHashMap<>();
        for (Node old : source.nodes.values().stream().filter(n -> selected.contains(n.id)).toList()) {
            Node copy = add(old.kind, old.data.deepCopy(), old.x + dx, old.y + dy);
            copy.name = old.name; copy.slot = old.slot; copy.group = old.group; copy.returnRoute = old.returnRoute;
            copy.childArrayPresent = old.childArrayPresent;
            ids.put(old.id, copy.id);
        }
        for (Edge edge : List.copyOf(source.edges)) if (ids.containsKey(edge.from) && ids.containsKey(edge.to))
            edges.add(new Edge(ids.get(edge.from), ids.get(edge.to)));
        for (String id : ids.values()) {
            Node node = nodes.get(id);
            node.returnRoute = ids.getOrDefault(node.returnRoute, node.returnRoute);
            if (!node.slot.isEmpty()) slots.add(node.slot);
        }
        invalidate();
        return new LinkedHashSet<>(ids.values());
    }

    public List<String> validate(CombatFormat format) {
        List<String> issues = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (Edge edge : edges) {
            if (!nodes.containsKey(edge.from) || !nodes.containsKey(edge.to)) issues.add(tr("graph.endpoint"));
            else if (nodes.get(edge.to).kind == Kind.ROUTE) issues.add(tr("graph.entry_successor"));
        }
        for (Node node : nodes.values()) {
            String name = WorkbenchI18n.template(node.name);
            String childrenKey = format == CombatFormat.COMBAT_EVOLUTION ? (node.kind == Kind.ROUTE ? "firstBehaviors" : "nextBehaviors") : "behaviors";
            if ((node.kind == Kind.ROUTE || format == CombatFormat.COMBAT_EVOLUTION && node.kind == Kind.ACTION) && node.data.has(childrenKey))
                issues.add(tr("graph.children", name, childrenKey));
            if (node.kind == Kind.ROUTE && !slots.contains(node.slot)) issues.add(tr("graph.slot", name));
            if (!node.returnRoute.isEmpty()) issues.add(tr("graph.return_unsupported", name));
            if (node.kind == Kind.ROUTE) visit(node, new HashSet<>(), visited, issues);
            if (format != CombatFormat.COMBAT_EVOLUTION && children(node.id).size() > 1)
                issues.add(tr("graph.branch", name));
        }
        for (Node node : nodes.values()) if (!visited.contains(node.id)) issues.add(tr("graph.orphan", WorkbenchI18n.template(node.name)));
        return issues;
    }

    private void visit(Node node, Set<String> stack, Set<String> visited, List<String> issues) {
        if (!stack.add(node.id)) { issues.add(tr("graph.cycle", WorkbenchI18n.template(node.name))); return; }
        if (visited.add(node.id)) for (Node child : children(node.id)) visit(child, stack, visited, issues);
        stack.remove(node.id);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.add("nodes", WorkbenchProject.GSON.toJsonTree(nodes.values()));
        json.add("edges", WorkbenchProject.GSON.toJsonTree(edges));
        json.add("slots", WorkbenchProject.GSON.toJsonTree(slots));
        return json;
    }

    public static CombatGraph fromJson(JsonObject json) {
        CombatGraph graph = new CombatGraph();
        for (JsonElement e : json.getAsJsonArray("nodes")) {
            Node node = WorkbenchProject.GSON.fromJson(e, Node.class);
            if (node.id == null || node.kind == null || node.data == null || graph.nodes.put(node.id, node) != null)
                throw new IllegalArgumentException(tr("graph.invalid_nodes"));
        }
        for (JsonElement e : json.getAsJsonArray("edges")) graph.edges.add(WorkbenchProject.GSON.fromJson(e, Edge.class));
        for (JsonElement e : json.getAsJsonArray("slots")) graph.slots.add(e.getAsString());
        return graph;
    }
}
