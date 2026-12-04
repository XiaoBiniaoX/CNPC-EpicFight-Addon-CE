package com.goodbird.cnpcefaddon.workbench;

import net.minecraft.network.chat.Component;

public final class WorkbenchI18n {
    private WorkbenchI18n() {}
    public static String tr(String key, Object... args) { return Component.translatable("cnpcefaddon.workbench." + key, args).getString(); }
    /** Translate built-in display names without changing the names stored in a project. */
    public static String template(String name) {
        if (name.endsWith(" 副本")) return tr("copy.name", template(name.substring(0, name.length() - 3)));
        if (name.matches("线路 \\d+")) return tr("route.number", name.substring(3));
        String key = switch (name) {
            case "攻击动画" -> "attack"; case "距离条件" -> "distance"; case "概率条件" -> "chance";
            case "血量条件" -> "health"; case "角度条件" -> "angle"; case "高度条件" -> "height";
            case "防御招架", "防御 / 招架" -> "guard"; case "游荡等待" -> "wander_wait";
            case "设置战斗阶段" -> "phase"; case "耐力条件" -> "stamina"; case "战斗阶段条件" -> "combat_phase";
            case "目标破防条件" -> "guard_break"; case "目标倒地条件" -> "knockdown";
            case "目标攻击阶段条件" -> "attack_phase"; case "目标使用物品条件" -> "using_item";
            case "防御反击" -> "counter"; case "等待" -> "wait"; case "游荡" -> "wander";
            case "修改耐力" -> "change_stamina"; case "设置冷却" -> "cooldown";
            case "连招线路", "新线路" -> "route"; case "条件" -> "condition"; case "动作" -> "action";
            default -> "";
        };
        return key.isEmpty() ? name : tr("template." + key);
    }
}
