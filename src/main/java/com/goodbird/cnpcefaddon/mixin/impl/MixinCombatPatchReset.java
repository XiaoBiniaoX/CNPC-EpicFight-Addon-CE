package com.goodbird.cnpcefaddon.mixin.impl;

import com.goodbird.cnpcefaddon.mixin.ICombatPatchReset;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.main.EpicFightSharedConstants;
import yesman.epicfight.world.capabilities.entitypatch.HurtableEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

@Mixin(value = LivingEntityPatch.class, remap = false)
public abstract class MixinCombatPatchReset extends HurtableEntityPatch<LivingEntity> implements ICombatPatchReset {
    @Shadow protected Animator animator;
    @Shadow protected EntityState state;
    @Shadow protected EpicFightDamageSource epicFightDamageSource;
    @Shadow protected Entity lastTryHurtEntity;
    @Shadow protected LivingEntity grapplingTarget;
    @Shadow protected boolean isLastAttackSuccess;
    @Shadow protected abstract void initAnimator(Animator animator);

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void cnpcef$pauseTick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event,
                                 CallbackInfo ci) {
        if (com.goodbird.cnpcefaddon.common.combat.NpcCombatControl.suspended(original)) ci.cancel();
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void cnpcef$pauseAttack(EpicFightDamageSource source, Entity target,
                                   net.minecraft.world.InteractionHand hand,
                                   CallbackInfoReturnable<yesman.epicfight.api.utils.AttackResult> cir) {
        if (com.goodbird.cnpcefaddon.common.combat.NpcCombatControl.suspended(original)) {
            cir.setReturnValue(yesman.epicfight.api.utils.AttackResult.missed(0.0F));
        }
    }

    @Override
    public void cnpcef$resetCombat() {
        LivingEntityPatch<?> patch = (LivingEntityPatch<?>) (Object) this;
        // Replace the animator rather than invoking animation end callbacks, which can attack.
        // This drops queued animations, action coordinates and attack target lists together.
        animator = EpicFightSharedConstants.getAnimator(patch);
        initAnimator(animator);
        animator.postInit();
        state = EntityState.DEFAULT_STATE;
        epicFightDamageSource = null;
        lastTryHurtEntity = null;
        grapplingTarget = null;
        isLastAttackSuccess = false;
        cancelKnockback = false;
        patch.currentLivingMotion = LivingMotions.IDLE;
        patch.currentCompositeMotion = LivingMotions.IDLE;
    }
}
