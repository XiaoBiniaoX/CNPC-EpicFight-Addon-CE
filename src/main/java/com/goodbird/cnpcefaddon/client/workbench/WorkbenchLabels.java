package com.goodbird.cnpcefaddon.client.workbench;

import com.goodbird.cnpcefaddon.workbench.*;
import com.google.gson.JsonObject;
import net.minecraft.client.resources.language.I18n;
import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;
import java.util.*;

/** Display names only: native keys and saved project names are never rewritten. */
final class WorkbenchLabels {
    private static final Set<String> TICKS = Set.of("cooldown", "maxCooldown", "guard", "guardTime", "stun_immunity_time", "wander", "wanderTime", "waitTime", "inaction_time", "stamina_regan_delay", "setCoolDown");
    private static final Set<String> MULTIPLIERS = Set.of("play_speed", "playSpeed", "damage", "damageMultiplier", "impact", "impactMultiplier", "armor_negation", "armorNegationMultiplier", "counter_speed", "stamina_regan_multiply", "speed");
    static String field(String path) {
        if (path.startsWith("/custom_guard_motion/") && path.endsWith("/guard")) return tr("field.guard_animation");
        if (path.startsWith("/attributes/")) {
            if (path.endsWith("/impact")) return tr("field.base_impact");
            if (path.endsWith("/armor_negation")) return tr("field.base_armor_negation");
        }
        String[] parts = path.split("/"); String key = parts[parts.length - 1];
        if (key.matches("\\d+") && parts.length > 2) {
            String parent = parts[parts.length - 2];
            if (parent.equals("interruptedWindow")) return tr(key.equals("0") ? "field.window_start" : "field.window_end");
            return tr("field.item", I18n.exists("cnpcefaddon.workbench.field." + parent) ? tr("field." + parent) : parent, Integer.parseInt(key) + 1);
        }
        return I18n.exists("cnpcefaddon.workbench.field." + key) ? tr("field." + key) : tr("field.extension", key);
    }
    static String hint(String path) {
        String label = field(path);
        String key = path.substring(path.lastIndexOf('/') + 1);
        String help = path.endsWith("/weight") ? "hint.weight"
                : path.endsWith("/looping") ? "hint.looping"
                : path.endsWith("/animation") ? "hint.animation"
                : path.endsWith("/model") || path.endsWith("/armature") ? "hint.resource"
                : path.contains("health") || path.contains("stamina") && path.contains("conditions") ? "hint.threshold"
                : TICKS.contains(key) ? "hint.ticks"
                : MULTIPLIERS.contains(key) ? "hint.multiplier"
                : "hint.field";
        return tr("hint.full", label, tr(help), path);
    }
    static String animation(String id) {
        String leaf = id.substring(Math.max(id.lastIndexOf('/'), id.indexOf(':')) + 1);
        return java.util.regex.Pattern.compile("greatsword|longsword|sword|spear|dagger|katana|auto|dash|airslash|guard|counter|idle")
                .matcher(leaf).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(tr("animation.word." + m.group()))).replace('_', ' ');
    }
    static String node(CombatGraph.Node n) {
        if (n.kind == CombatGraph.Kind.ACTION) {
            String animation = JsonPath.text(n.data, "animation", "");
            if (!animation.isEmpty() && (n.name.equals(animation) || n.name.equals("攻击动画"))) return animation(animation);
            if (n.name.equals("动作")) {
                if (n.data.has("guardTime")) return template("防御反击");
                if (n.data.has("wander") || n.data.has("wanderTime")) return template("游荡等待");
                if (n.data.has("waitTime")) return template("等待");
                if (n.data.has("set_phase") || n.data.has("setPhase")) return template("设置战斗阶段");
            }
        }
        return template(n.name);
    }
    static String group(WorkbenchProject project, String slot) {
        if (slot.lastIndexOf('/') <= 0) return tr("group.general");
        var value = JsonPath.get(project.document, slot.substring(0, slot.lastIndexOf('/')));
        if (!value.isJsonObject()) return tr("group.general");
        JsonObject group = value.getAsJsonObject();
        String style = JsonPath.text(group, "style", "common");
        style = switch (style) { case "common", "one_hand", "two_hand" -> tr("style." + style); default -> style; };
        String names = JsonPath.array(group, project.format == CombatFormat.COMBAT_EVOLUTION ? "weaponCategories" : "weapon_categories")
                .asList().stream().map(e -> animation(e.getAsString())).collect(java.util.stream.Collectors.joining(" / "));
        return (names.isEmpty() ? tr("group.no_weapon") : names) + " · " + style;
    }
    static String format(CombatFormat format) { return format == CombatFormat.INDESTRUCTIBLE ? tr("format.indestructible") : format.label; }
    static String source(String source) {
        if (source.equals("新建工作副本")) return tr("source.new");
        for (String prefix : List.of("预设副本 · ", "工作副本 · "))
            if (source.startsWith(prefix)) return tr("source.copy", source(source.substring(prefix.length())));
        return source;
    }
    static String template(String name) {
        return WorkbenchI18n.template(name);
    }
    private WorkbenchLabels() {}
}
