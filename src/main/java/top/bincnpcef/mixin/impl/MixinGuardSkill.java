package top.bincnpcef.mixin.impl;

import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.bincnpcef.common.NpcProjectileGuard;
import yesman.epicfight.skill.guard.GuardSkill;

/**
 * 放宽「CNPC 弹射物」这一条格挡限制。
 *
 * <p>EF 的 {@code GuardSkill#isBlockableSource} 硬性排除 {@code IS_PROJECTILE}，
 * {@code ImpactGuardSkill} 与 {@code ParryingSkill} 的覆盖实现也只在 advanced 分支放行，
 * 所以玩家按格挡对 CNPC 的投掷物/箭矢完全无效。
 *
 * <p>注入点是 {@code GuardSkill#guard} 里唯一那次 {@code isBlockableSource} 调用。
 * 三个格挡技能共用该方法（两个子类的 {@code guard} 都调用 {@code super.guard}），
 * 因此不必对每个子类各写一份。这里先走原判定（经 {@link IGuardSkillBlockable}
 * 的虚调用，子类覆盖仍生效），只在原判定因「是弹射物」拒绝、且发射者确为 CNPC 时
 * 补一个 true；护甲穿透/爆炸/魔法/火焰等硬边界仍由原方法拒绝。
 */
@Mixin(value = GuardSkill.class, remap = false)
public class MixinGuardSkill {

    @Redirect(
            method = "guard",
            at = @At(
                    value = "INVOKE",
                    target = "Lyesman/epicfight/skill/guard/GuardSkill;isBlockableSource(Lnet/minecraft/world/damagesource/DamageSource;Z)Z"
            ),
            require = 1
    )
    private boolean cnpcef$allowNpcProjectile(GuardSkill self, DamageSource source, boolean advanced) {
        return ((IGuardSkillBlockable) self).cnpcef$isBlockableSource(source, advanced)
                || NpcProjectileGuard.isNpcProjectile(source);
    }
}
