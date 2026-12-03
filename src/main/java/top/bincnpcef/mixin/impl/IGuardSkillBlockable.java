package top.bincnpcef.mixin.impl;

import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import yesman.epicfight.skill.guard.GuardSkill;

/**
 * 让 {@link MixinGuardSkill} 能调用 {@code GuardSkill} 的 protected {@code isBlockableSource}。
 *
 * <p>生成的方法体是对目标类的虚调用，因此 {@code ImpactGuardSkill}/{@code ParryingSkill}
 * 覆盖的实现仍按原多态生效，判定顺序与 EF 源码完全一致。
 */
@Mixin(value = GuardSkill.class, remap = false)
public interface IGuardSkillBlockable {

    @Invoker("isBlockableSource")
    boolean cnpcef$isBlockableSource(DamageSource damageSource, boolean advanced);
}
