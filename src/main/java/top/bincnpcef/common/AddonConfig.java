package top.bincnpcef.common;

import net.neoforged.neoforge.common.ModConfigSpec;

public class AddonConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue NPC_FACTION_FRIENDLY_FIRE;
    public static final ModConfigSpec.BooleanValue NPC_PLAYER_FACTION_PROTECTION;

    public static final ModConfigSpec.DoubleValue PLAYER_STUN_IMMUNE_ARMOR;
    public static final ModConfigSpec.BooleanValue ARMOR_STUN_BENEFIT_POSITIVE;

    public static final ModConfigSpec.BooleanValue NPC_ATTACK_SPEED_USE_MELEE_DELAY;
    public static final ModConfigSpec.BooleanValue NPC_DAMAGE_USE_MELEE_STRENGTH;
    public static final ModConfigSpec.BooleanValue ATTACK_DIAGNOSTICS;

    public static final ModConfigSpec.BooleanValue PLAYER_GUARD_BLOCKS_NPC_PROJECTILES;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.translation("cnpcef.configuration.damage").push("damage");
        builder.comment("默认开启：EF NPC 近战伤害以 CNPC 的近战伤害为准（设置3则攻击值3），不叠加武器或动画伤害倍率。",
                "不改弹射物/弩或处决；目标护甲、抗性、格挡与阵营保护仍然生效。",
                "关闭可恢复本附属旧版的武器伤害叠加模型。保存配置后即时生效，无需重启。")
                .translation("cnpcef.configuration.npcDamageUseMeleeStrength");
        NPC_DAMAGE_USE_MELEE_STRENGTH = builder.define("npcDamageUseMeleeStrength", true);
        builder.pop();

        builder.translation("cnpcef.configuration.diagnostics").push("diagnostics");
        builder.comment("攻击诊断日志，默认关闭以避免大量 NPC 每招刷 INFO 日志。排障时可热开启。")
                .translation("cnpcef.configuration.attackDiagnostics");
        ATTACK_DIAGNOSTICS = builder.define("attackDiagnostics", false);
        builder.pop();

        builder.translation("cnpcef.configuration.faction_protection").push("faction_protection");

        builder.comment(
                "NPC阵营友伤保护：开启后，NPC的史诗战斗攻击不会伤害与其阵营不敌对的NPC。",
                "仅对NPC攻击者生效，普通生物（如僵尸）不受影响。",
                "Faction friendly fire protection: When enabled, NPC epic fight attacks",
                "will not damage NPCs whose faction is not hostile to the attacker."
        ).translation("cnpcef.configuration.npcFactionFriendlyFire");
        NPC_FACTION_FRIENDLY_FIRE = builder.define("npcFactionFriendlyFire", true);

        builder.comment(
                "NPC对玩家的阵营保护：开启后，友好阵营的NPC攻击不会伤害玩家，",
                "中立阵营的NPC除非以玩家为攻击目标，否则也不会伤害玩家。",
                "阵营声望未设置时按默认点数判断（通常为中立）。",
                "NPC-to-player faction protection: When enabled, NPCs whose faction is friendly",
                "to the player will not damage them. Neutral faction NPCs will only damage",
                "the player if the player is their current attack target."
        ).translation("cnpcef.configuration.npcPlayerFactionProtection");
        NPC_PLAYER_FACTION_PROTECTION = builder.define("npcPlayerFactionProtection", true);

        builder.pop();

        builder.translation("cnpcef.configuration.player_stun").push("player_stun");

        builder.comment(
                "玩家免僵直的防御阈值（原版护甲点）。玩家防御值 >= 此值时，",
                "NPC的攻击不再对该玩家造成任何僵直（短僵直、长僵直、击倒、破防）。",
                "设为 0 或负数可关闭此免疫。",
                "Armor threshold above which a player becomes immune to NPC-inflicted stun.",
                "Set to 0 or below to disable the immunity entirely."
        ).translation("cnpcef.configuration.playerStunImmuneArmor");
        PLAYER_STUN_IMMUNE_ARMOR = builder.defineInRange("playerStunImmuneArmor", 30.0D, -1.0D, 1024.0D);

        builder.comment(
                "防御对僵直的收益方向。",
                "true（正收益）：防御越高，僵直造成的晕眩时长越短。",
                "false（负收益）：防御越高，僵直造成的晕眩时长越长。",
                "缩放按史诗战斗内部的 stunTime = base * (1 - stunReduction) 公式实现，",
                "以玩家防御 / 上面的阈值 作为插值比例。",
                "Direction of the armor-to-stun relationship. true: more armor shortens stun.",
                "false: more armor lengthens stun. Applied through Epic Fight's own",
                "stunTime = base * (1 - stunReduction) formula."
        ).translation("cnpcef.configuration.armorStunBenefitPositive");
        ARMOR_STUN_BENEFIT_POSITIVE = builder.define("armorStunBenefitPositive", true);

        builder.pop();

        builder.translation("cnpcef.configuration.attack_speed").push("attack_speed");

        builder.comment(
                "NPC 攻击速度是否跟随 CNPC 自身的近战攻击延迟（stats.melee.getDelay，单位 tick）。",
                "true：开启时，NPC 的 EF 攻击动画播放速度按 20/meleeDelay 计算，攻速越快攻击动画越短；",
                "false（默认）：关闭时完全使用 EF 默认武器攻击速度，不受 CNPC 近战延迟影响。",
                "Whether NPC attack speed follows the NPC's own melee delay (stats.melee.Delay, in ticks).",
                "true: animation speed is computed as 20 / meleeDelay; false (default): use",
                "Epic Fight's default weapon attack speed untouched."
        ).translation("cnpcef.configuration.npcAttackSpeedUseMeleeDelay");
        NPC_ATTACK_SPEED_USE_MELEE_DELAY = builder.define("npcAttackSpeedUseMeleeDelay", false);

        builder.pop();

        builder.translation("cnpcef.configuration.player_guard").push("player_guard");

        builder.comment(
                "玩家格挡弹射物：开启后，玩家用史诗战斗的格挡技能可以挡下 CNPC 实体投出的投掷物",
                "以及 CNPC 用原版弓/弩射出的箭矢；关闭则恢复史诗战斗原本的“弹射物不可格挡”行为。",
                "仅对 CNPC 作为发射者的弹射物放宽，其他来源的箭矢/火球仍按原版规则不可格挡。",
                "护甲穿透、爆炸、魔法、火焰等原本不可格挡的伤害类型依旧不可格挡。",
                "Player guard against NPC projectiles: when enabled, the player's Epic Fight guard",
                "skill can block projectiles thrown by CNPC entities and arrows shot by CNPC with a",
                "vanilla bow or crossbow. Disabling restores Epic Fight's default behaviour where",
                "projectiles are never blockable. Only NPC-fired projectiles are relaxed; other",
                "projectile sources stay unblockable, as do armor-piercing, explosion, magic and fire."
        ).translation("cnpcef.configuration.playerGuardBlocksNpcProjectiles");
        PLAYER_GUARD_BLOCKS_NPC_PROJECTILES = builder.define("playerGuardBlocksNpcProjectiles", true);

        builder.pop();

        SPEC = builder.build();
    }
}
