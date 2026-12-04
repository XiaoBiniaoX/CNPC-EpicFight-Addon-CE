package com.goodbird.cnpcefaddon.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.google.gson.*;
import java.util.*;
import static com.goodbird.cnpcefaddon.workbench.CombatGraph.Kind.*;

/** Only the native behavior arrays are rebuilt. All other fields stay in their original JSON tree. */
public abstract class NativeAdapter {
    public static NativeAdapter of(CombatFormat format) {
        return switch (format) {
            case EPIC_FIGHT -> new EpicFight();
            case INDESTRUCTIBLE -> new Indestructible();
            case COMBAT_EVOLUTION -> new CombatEvolution();
        };
    }

    protected abstract String rootsKey();
    protected abstract String actionsKey();
    protected boolean tree() { return false; }
    public abstract JsonObject action(String type);
    public abstract List<String> templates();

    public CombatGraph read(JsonObject json) {
        CombatGraph graph = new CombatGraph();
        scan(json, "", graph);
        return graph;
    }

    private void scan(JsonElement value, String path, CombatGraph graph) {
        if (value.isJsonObject()) {
            JsonObject object = value.getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : object.entrySet()) {
                String p = JsonPath.child(path, e.getKey());
                boolean direct = !tree() && e.getKey().equals("combat_behavior") && !Boolean.parseBoolean(JsonPath.text(object, "isHumanoid", "false"));
                if (e.getKey().equals(rootsKey()) || direct) {
                    if (!e.getValue().isJsonArray()) throw new IllegalArgumentException(tr("validation.array", p));
                    graph.slots.add(p);
                    for (JsonElement root : e.getValue().getAsJsonArray()) {
                        JsonObject data = root.getAsJsonObject().deepCopy();
                        if (data.has(actionsKey()) && !data.get(actionsKey()).isJsonArray()) throw new IllegalArgumentException(tr("validation.array", p + "/" + actionsKey()));
                        JsonArray actions = JsonPath.array(data, actionsKey());
                        boolean present = data.has(actionsKey());
                        data.remove(actionsKey());
                        CombatGraph.Node route = graph.add(ROUTE, data, 20, graph.nodes.size() * 90);
                        route.slot = p;
                        route.childArrayPresent = present;
                        route.name = JsonPath.text(data, "rootName", "线路 " + graph.nodes.values().stream().filter(n -> n.kind == ROUTE).count());
                        readActions(actions, route, graph, 0);
                    }
                } else scan(e.getValue(), p, graph);
            }
        } else if (value.isJsonArray()) for (int i = 0; i < value.getAsJsonArray().size(); i++) scan(value.getAsJsonArray().get(i), JsonPath.child(path, "" + i), graph);
    }

    private void readActions(JsonArray actions, CombatGraph.Node parent, CombatGraph graph, int depth) {
        int index = 0;
        for (JsonElement action : actions) {
            JsonObject data = action.getAsJsonObject().deepCopy();
            if (tree() && data.has("nextBehaviors") && !data.get("nextBehaviors").isJsonArray()) throw new IllegalArgumentException(tr("validation.array", "nextBehaviors"));
            JsonArray next = JsonPath.array(data, "nextBehaviors");
            boolean present = data.has("nextBehaviors");
            if (tree()) data.remove("nextBehaviors");
            CombatGraph.Node node = graph.add(ACTION, data, parent.x + 185, parent.y + index * 90);
            node.childArrayPresent = present;
            graph.edges.add(new CombatGraph.Edge(parent.id, node.id));
            if (tree()) { readActions(next, node, graph, depth + 1); index++; }
            else parent = node;
        }
    }

    public JsonObject write(JsonObject original, CombatGraph graph, CombatFormat format) {
        List<String> errors = graph.validate(format);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("\n", errors));
        JsonObject result = original.deepCopy();
        for (String slot : graph.slots) {
            JsonArray roots = new JsonArray();
            for (CombatGraph.Node route : graph.nodes.values()) if (route.kind == ROUTE && route.slot.equals(slot)) {
                JsonObject root = route.data.deepCopy();
                JsonArray actions = new JsonArray();
                for (CombatGraph.Node child : graph.children(route.id)) writeActions(child, graph, actions, new JsonArray());
                if (route.childArrayPresent || !actions.isEmpty()) root.add(actionsKey(), actions);
                roots.add(root);
            }
            JsonPath.set(result, slot, roots);
        }
        return result;
    }

    private void writeActions(CombatGraph.Node node, CombatGraph graph, JsonArray output, JsonArray conditions) {
        if (node.kind == CONDITION) {
            JsonArray merged = conditions.deepCopy(); merged.add(node.data.deepCopy());
            if (graph.children(node.id).isEmpty()) throw new IllegalArgumentException(tr("graph.condition_action", WorkbenchI18n.template(node.name)));
            for (CombatGraph.Node next : graph.children(node.id)) writeActions(next, graph, output, merged);
            return;
        }
        JsonObject action = node.data.deepCopy();
        if (!conditions.isEmpty()) {
            if (action.has("conditions") && !action.get("conditions").isJsonArray()) throw new IllegalArgumentException(tr("validation.array", WorkbenchI18n.template(node.name) + ": conditions"));
            JsonArray merged = conditions.deepCopy();
            merged.addAll(JsonPath.array(action, "conditions"));
            action.add("conditions", merged);
        }
        output.add(action);
        if (tree()) {
            JsonArray next = new JsonArray();
            for (CombatGraph.Node child : graph.children(node.id)) writeActions(child, graph, next, new JsonArray());
            if (node.childArrayPresent || !next.isEmpty()) action.add("nextBehaviors", next);
        } else for (CombatGraph.Node child : graph.children(node.id)) writeActions(child, graph, output, new JsonArray());
    }

    public CombatGraph.Node newRoute(JsonObject document, CombatGraph graph) {
        if (graph.slots.isEmpty()) {
            String combat = tree() ? "combatBehaviors" : "combat_behavior";
            JsonArray groups = JsonPath.array(document, combat);
            if (!document.has(combat)) document.add(combat, groups);
            if (!tree() && !Boolean.parseBoolean(JsonPath.text(document, "isHumanoid", "false"))) graph.slots.add("/" + combat);
            else {
                JsonObject group = new JsonObject();
                JsonArray weapons = new JsonArray(); weapons.add("sword");
                group.add(tree() ? "weaponCategories" : "weapon_categories", weapons);
                group.addProperty("style", "common"); group.add(rootsKey(), new JsonArray());
                groups.add(group);
                graph.slots.add("/" + combat + "/" + (groups.size() - 1) + "/" + rootsKey());
            }
        }
        JsonObject data = new JsonObject(); data.addProperty("weight", 1.0); data.addProperty("cooldown", 0);
        if (tree()) { data.addProperty("rootName", "新线路"); data.addProperty("priority", 1); data.addProperty("maxCooldown", 0); }
        else { data.addProperty("canBeInterrupted", false); data.addProperty("looping", false); }
        CombatGraph.Node node = graph.add(ROUTE, data, 20, graph.nodes.size() * 40);
        node.slot = graph.slots.iterator().next();
        node.childArrayPresent = true;
        return node;
    }

    public static class EpicFight extends NativeAdapter {
        protected String rootsKey() { return "behavior_series"; }
        protected String actionsKey() { return "behaviors"; }
        public List<String> templates() { return List.of("攻击动画", "距离条件", "概率条件", "血量条件", "角度条件", "高度条件"); }
        public JsonObject action(String type) {
            JsonObject data = new JsonObject();
            if (type.equals("距离条件")) { data.addProperty("predicate", "within_distance"); data.addProperty("min", 0.0); data.addProperty("max", 3.0); }
            else if (type.equals("概率条件")) { data.addProperty("predicate", "random_chance"); data.addProperty("chance", 0.5); }
            else if (type.equals("血量条件")) { data.addProperty("predicate", "health"); data.addProperty("health", 0.3); data.addProperty("comparator", "less_ratio"); }
            else if (type.equals("角度条件")) { data.addProperty("predicate", "within_angle"); data.addProperty("min", -60.0); data.addProperty("max", 60.0); }
            else if (type.equals("高度条件")) data.addProperty("predicate", "within_eye_height");
            else { data.addProperty("animation", ""); data.add("conditions", new JsonArray()); }
            return data;
        }
    }

    public static final class Indestructible extends EpicFight {
        @Override public List<String> templates() { return List.of("攻击动画", "防御招架", "游荡等待", "设置战斗阶段", "距离条件", "概率条件", "血量条件", "角度条件", "高度条件", "耐力条件", "战斗阶段条件", "目标破防条件", "目标倒地条件", "目标攻击阶段条件", "目标使用物品条件"); }
        @Override public JsonObject action(String type) {
            JsonObject data = super.action(type);
            if (type.equals("耐力条件")) { data.addProperty("predicate", "indestructible:stamina"); data.addProperty("stamina", 0.3); data.addProperty("comparator", "less_ratio"); }
            if (type.equals("战斗阶段条件") || type.equals("目标攻击阶段条件")) {
                data.addProperty("predicate", type.equals("战斗阶段条件") ? "indestructible:phase" : "indestructible:attack_level"); data.addProperty("min", 0); data.addProperty("max", 1);
            }
            if (type.equals("目标破防条件")) data.addProperty("predicate", "indestructible:guard_break");
            if (type.equals("目标倒地条件")) data.addProperty("predicate", "indestructible:knock_down");
            if (type.equals("目标使用物品条件")) { data.addProperty("predicate", "indestructible:using_item"); data.addProperty("edible", false); }
            if (type.endsWith("条件")) { data.remove("animation"); data.remove("conditions"); }
            if (type.endsWith("条件")) return data;
            if (type.equals("防御招架")) {
                data.remove("animation"); data.addProperty("guard", 20); data.addProperty("parry", true);
                data.addProperty("counter", "indestructible:guard/counter"); data.addProperty("counter_chance", 0.3);
                data.addProperty("counter_cost", 3.0); data.addProperty("counter_speed", 1.0); data.addProperty("stun_immunity_time", 0);
            } else if (type.equals("设置战斗阶段")) {
                data.remove("animation"); data.addProperty("set_phase", 1);
            } else if (type.equals("游荡等待")) {
                data.remove("animation"); data.addProperty("wander", 20); data.addProperty("inaction_time", 20);
                data.addProperty("x_axis", 0.0); data.addProperty("z_axis", 0.0);
            } else {
                data.addProperty("play_speed", 1.0); data.addProperty("stamina", 0.0); data.addProperty("convert_time", 0.0);
                data.addProperty("set_phase", 0);
                JsonObject modifier = new JsonObject(); modifier.addProperty("damage", 1.0); modifier.addProperty("impact", 1.0); modifier.addProperty("armor_negation", 1.0);
                data.add("damage_modifier", modifier);
                for (String key : List.of("command_list", "hit_command_list", "blocked_command_list")) data.add(key, new JsonArray());
            }
            return data;
        }
    }

    public static final class CombatEvolution extends NativeAdapter {
        protected String rootsKey() { return "behaviorRoots"; }
        protected String actionsKey() { return "firstBehaviors"; }
        protected boolean tree() { return true; }
        public List<String> templates() { return List.of("攻击动画", "防御反击", "等待", "游荡", "设置战斗阶段", "修改耐力", "设置冷却", "距离条件", "概率条件", "血量条件", "角度条件", "高度条件"); }
        public JsonObject action(String type) {
            JsonObject data = new JsonObject();
            if (type.endsWith("条件")) {
                data = new EpicFight().action(type);
                data.add("type", data.remove("predicate"));
                if (type.equals("距离条件")) data.addProperty("type", "combat_evolution:target_in_distance");
            } else {
                data.addProperty("behaviorName", type); data.addProperty("priority", 1); data.addProperty("weight", 1.0);
                data.add("conditions", new JsonArray());
                switch (type) {
                    case "防御反击" -> { data.addProperty("guardTime", 20); data.addProperty("counterChance", 0.3); data.addProperty("guardCost", 1.0); }
                    case "等待" -> data.addProperty("waitTime", 20);
                    case "游荡" -> { data.addProperty("wanderTime", 20); data.addProperty("forward", 0.0); data.addProperty("strafe", 0.0); }
                    case "设置战斗阶段" -> data.addProperty("setPhase", 1);
                    case "修改耐力" -> data.addProperty("addStamina", 1.0);
                    case "设置冷却" -> data.addProperty("setCoolDown", 20);
                    default -> data.addProperty("animation", "");
                }
                JsonObject params = new JsonObject(); params.addProperty("playSpeed", 1.0); params.addProperty("transitionTime", 0.0);
                params.add("phaseParams", new JsonArray()); data.add("animationParams", params);
                for (String key : List.of("onBehaviorStart", "timeEvents", "hitEvents", "blockedEvents")) data.add(key, new JsonArray());
            }
            return data;
        }
    }
}
