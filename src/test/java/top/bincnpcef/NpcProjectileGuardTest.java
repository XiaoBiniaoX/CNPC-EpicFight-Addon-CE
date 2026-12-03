package top.bincnpcef;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 源码/资源约束；不加载 Mixin，也不运行 Minecraft。 */
class NpcProjectileGuardTest {

    @Test
    void mixinRelaxesOnlyTheSharedBlockableCheckAndKeepsHardBoundaries() throws Exception {
        String mixin = source("mixin/impl/MixinGuardSkill.java");
        assertTrue(mixin.contains("GuardSkill.class, remap = false"));
        assertTrue(mixin.contains("method = \"guard\""));
        assertTrue(mixin.contains("Lyesman/epicfight/skill/guard/GuardSkill;isBlockableSource"
                + "(Lnet/minecraft/world/damagesource/DamageSource;Z)Z"));
        assertTrue(mixin.contains("require = 1"));
        // 先走 EF 原判定，只补 true，绝不把不可格挡改成可格挡。
        assertTrue(mixin.contains("|| NpcProjectileGuard.isNpcProjectile(source)"));
        assertEquals(1, mixin.split("@Redirect", -1).length - 1);
        assertFalse(mixin.contains("cancellable = true"));

        String guard = source("common/NpcProjectileGuard.java");
        assertTrue(guard.contains("AddonConfig.PLAYER_GUARD_BLOCKS_NPC_PROJECTILES.get()"));
        assertTrue(guard.contains("DamageTypeTags.IS_PROJECTILE"));
        assertTrue(guard.contains("entity instanceof EntityProjectile"));
        assertTrue(guard.contains("projectile.getOwner() instanceof EntityNPCInterface"));
        for (String boundary : new String[]{"BYPASSES_INVULNERABILITY", "UNBLOCKALBE",
                "BYPASSES_ARMOR", "IS_EXPLOSION", "DamageTypes.MAGIC", "IS_FIRE"}) {
            assertTrue(guard.contains(boundary), boundary);
        }
    }

    @Test
    void configAndLanguageEntriesAreWiredBothSides() throws Exception {
        String config = source("common/AddonConfig.java");
        assertTrue(config.contains("\"playerGuardBlocksNpcProjectiles\", true"));
        assertTrue(config.contains("builder.translation(\"cnpcef.configuration.player_guard\").push(\"player_guard\")"));
        assertTrue(config.contains("cnpcef.configuration.playerGuardBlocksNpcProjectiles"));

        var zh = JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/assets/cnpcef/lang/zh_cn.json"))).getAsJsonObject();
        var en = JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/assets/cnpcef/lang/en_us.json"))).getAsJsonObject();
        assertEquals(zh.keySet(), en.keySet());
        for (String key : new String[]{"cnpcef.configuration.player_guard",
                "cnpcef.configuration.playerGuardBlocksNpcProjectiles",
                "cnpcef.configuration.playerGuardBlocksNpcProjectiles.tooltip"}) {
            assertTrue(zh.has(key), key);
            assertTrue(en.has(key), key);
        }

        var mixins = JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/cnpcef.mixins.json"))).getAsJsonObject();
        for (String name : new String[]{"impl.MixinGuardSkill", "impl.IGuardSkillBlockable"}) {
            assertTrue(mixins.getAsJsonArray("mixins").contains(new com.google.gson.JsonPrimitive(name)), name);
        }

        String toml = Files.readString(Path.of("src/main/templates/META-INF/neoforge.mods.toml"));
        assertTrue(toml.contains("modId=\"cnpcplus\""));
        assertTrue(toml.contains("versionRange=\"[4.0.5,)\""));
        assertTrue(toml.contains("type=\"required\""));
    }

    private static String source(String path) throws Exception {
        return Files.readString(Path.of("src/main/java/top/bincnpcef", path));
    }
}
