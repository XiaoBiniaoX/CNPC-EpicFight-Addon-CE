package top.bincnpcef.mixin.impl;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import top.bincnpcef.common.NpcDamageModel;
import yesman.epicfight.api.event.impl.VanillaEntityEventHooks;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import net.minecraft.world.entity.Entity;
import top.bincnpcef.common.NpcCombatRuntime;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import java.util.Optional;

import java.util.function.Consumer;

@Mixin(value = VanillaEntityEventHooks.class, remap = false)
public class MixinNpcBaseDamage {
    @ModifyVariable(method = "onCalculateDamagePre", at = @At("STORE"), ordinal = 0, require = 1)
    private static EpicFightDamageSource cnpcef$externalSourceModifiers(EpicFightDamageSource efSource,
            LivingEntity target, DamageSource source, float amount, Consumer<Float> applier) {
        // Keep the original DamageSource parameter for target events. Use the vanilla calculation
        // branch so TAKE_DAMAGE_PRE's calculator still applies without source combo/extra damage.
        return NpcCombatRuntime.externalDamage(source) ? null : efSource;
    }

    @Redirect(method = "onCalculateDamagePre", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/EpicFightCapabilities;getEntityPatch(Lnet/minecraft/world/entity/Entity;Ljava/lang/Class;)Lyesman/epicfight/world/capabilities/entitypatch/EntityPatch;",
            ordinal = 1), require = 1)
    private static <T extends EntityPatch<?>> T cnpcef$externalAttacker(Entity attacker, Class<T> type,
            LivingEntity target, DamageSource source, float amount, Consumer<Float> applier) {
        // Only the causing-entity lookup; the target's TAKE_DAMAGE_PRE / tryHurt remains intact.
        return NpcCombatRuntime.externalDamage(source) ? null : EpicFightCapabilities.getEntityPatch(attacker, type);
    }

    @Redirect(method = {"onCalculateDamagePost", "onDamageIncomes"}, at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/EpicFightCapabilities;getUnparameterizedEntityPatch(Lnet/minecraft/world/entity/Entity;Ljava/lang/Class;)Ljava/util/Optional;",
            ordinal = 0), require = 1)
    private static <T extends EntityPatch<?>> Optional<T> cnpcef$externalAttackPost(Entity attacker, Class<T> type,
            LivingEntity target, DamageSource source, float amount) {
        return NpcCombatRuntime.externalDamage(source) ? Optional.empty()
                : EpicFightCapabilities.getUnparameterizedEntityPatch(attacker, type);
    }

    @Redirect(method = "onCalculateDamagePre", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;getModifiedBaseDamage(F)F"))
    private static float cnpcef$baseDamage(LivingEntityPatch<?> patch, float damage,
                                          LivingEntity target, DamageSource source, float amount,
                                          Consumer<Float> applier) {
        // CNPC 的 hurt 输入已经过脚本/格挡/护甲；只跳过 NPC 近战的 EF 伤害倍率层。
        // 必须有 source 上下文，否则会误改同一攻击者的箭矢和处决。
        return NpcDamageModel.useMeleeStrength(source) ? damage : patch.getModifiedBaseDamage(damage);
    }
}
