package com.goodbird.cnpcefaddon.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.google.gson.*;
import java.util.*;
import java.util.function.Predicate;

public final class WorkbenchValidation {
    private WorkbenchValidation() {}
    public static List<String> check(WorkbenchProject project, Predicate<String> animationExists, boolean ceLoaded) {
        List<String> errors = new ArrayList<>(project.graph.validate(project.format));
        if (project.format == CombatFormat.COMBAT_EVOLUTION && !ceLoaded) errors.add(tr("error.ce_missing"));
        try { WorkbenchFiles.nativePath(project); } catch (IllegalArgumentException e) { errors.add(e.getMessage()); }
        JsonObject nativeJson;
        try { nativeJson = project.nativeJson(); } catch (RuntimeException e) { errors.add(e.getMessage()); return errors.stream().distinct().toList(); }
        if (!nativeJson.has("preset")) for (String required : List.of("model", "armature", "renderer", "faction"))
            if (JsonPath.text(nativeJson, required, "").isEmpty()) errors.add(tr("validation.required", required));
        for (String path : JsonPath.leaves(nativeJson)) {
            JsonElement value = JsonPath.get(nativeJson, path);
            if (!value.isJsonPrimitive()) continue;
            String key = path.substring(path.lastIndexOf('/') + 1);
            if (value.getAsJsonPrimitive().isNumber()) {
                double number = value.getAsDouble();
                if (!Double.isFinite(number)) errors.add(tr("validation.finite", path));
                if ((key.equals("play_speed") || key.equals("playSpeed") || key.equals("counter_speed")) && number <= 0) errors.add(tr("validation.speed", path));
                if ((key.equals("chance") || key.endsWith("Chance") || key.endsWith("_chance")) && (number < 0 || number > 1)) errors.add(tr("validation.chance", path));
            }
            boolean reference = key.equals("animation") || key.equals("counter") || key.equals("counterAnimation")
                    || path.contains("livingmotions/") || path.contains("stun_animations/") || path.contains("stunAnimations/")
                    || path.contains("livingMotions/") || path.contains("parry_animation/")
                    || key.equals("guard") && value.getAsJsonPrimitive().isString()
                    || path.matches(".*/guardHitAnimation/[0-9]+/animations/[0-9]+");
            if (reference && value.getAsJsonPrimitive().isString() && !animationExists.test(value.getAsString())) errors.add(tr("validation.animation", path, value.getAsString()));
        }
        for (CombatGraph.Node node : project.graph.nodes.values()) {
            String name = WorkbenchI18n.template(node.name);
            for (String key : List.of("weight", "priority", "cooldown", "maxCooldown", "play_speed", "stamina", "convert_time", "set_phase", "counter_speed", "counter_chance", "guardTime", "wanderTime", "waitTime")) {
                JsonElement value = node.data.get(key);
                if (value != null && (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())) errors.add(tr("error.numeric_field", name, key));
            }
            for (String key : List.of("animation", "counter", "counterAnimation")) {
                JsonElement value = node.data.get(key);
                if (value != null && (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())) errors.add(tr("validation.animation_string", name, key));
            }
            if (node.kind == CombatGraph.Kind.ACTION && project.format == CombatFormat.EPIC_FIGHT && JsonPath.text(node.data, "animation", "").isEmpty()) errors.add(tr("validation.ef_animation", name));
            if (node.data.has("interruptedWindow") && "time".equalsIgnoreCase(JsonPath.text(node.data, "interruptType", ""))) {
                JsonArray window = JsonPath.array(node.data, "interruptedWindow");
                if (window.size() != 2 || !window.get(0).isJsonPrimitive() || !window.get(1).isJsonPrimitive()
                        || !window.get(0).getAsJsonPrimitive().isNumber() || !window.get(1).getAsJsonPrimitive().isNumber()
                        || window.get(0).getAsDouble() > window.get(1).getAsDouble()) errors.add(tr("validation.window", name));
            }
            if (node.kind == CombatGraph.Kind.CONDITION && JsonPath.text(node.data, project.format == CombatFormat.COMBAT_EVOLUTION ? "type" : "predicate", "").isEmpty()) errors.add(tr("validation.condition", name));
            if (node.kind == CombatGraph.Kind.ROUTE && project.graph.children(node.id).isEmpty()) errors.add(tr("validation.empty_route", name));
            for (String key : List.of("command_list", "hit_command_list", "blocked_command_list", "onBehaviorStart", "timeEvents", "hitEvents", "blockedEvents")) {
                if (!node.data.has(key)) continue;
                if (!node.data.get(key).isJsonArray()) { errors.add(tr("validation.array", name + ": " + key)); continue; }
                for (JsonElement entry : node.data.getAsJsonArray(key)) {
                    if (!entry.isJsonObject()) { errors.add(tr("error.event_object", name + ": " + key)); continue; }
                    JsonObject event = entry.getAsJsonObject();
                    if (JsonPath.text(event, "command", "").isBlank()) errors.add(tr("validation.empty_command", name, key));
                    String type = JsonPath.text(event, "type", "").toUpperCase(Locale.ROOT);
                    if (key.equals("timeEvents") && !Set.of("TICK", "IN_TIME", "BETWEEN_TIMES").contains(type)) errors.add(tr("validation.time_type", name, type));
                    if (key.equals("hitEvents") && !Set.of("SUCCESS", "BLOCKED", "MISSED").contains(type)) errors.add(tr("validation.hit_type", name, type));
                    if (type.equals("BETWEEN_TIMES") && JsonPath.number(event, "timeStart", 0) > JsonPath.number(event, "timeEnd", 0)) errors.add(tr("validation.time_order", name));
                }
            }
        }
        return errors.stream().distinct().toList();
    }
}
