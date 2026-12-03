package top.bincnpcef.mixin.impl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.bincnpcef.common.NpcCombatRuntime;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.main.EpicFightSharedConstants;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

@Mixin(value = LivingEntityPatch.class, remap = false)
public abstract class MixinNpcCombatPatch implements NpcCombatRuntime.PatchControl {
    @Shadow protected EntityState state;
    @Shadow protected EpicFightDamageSource epicFightDamageSource;
    @Shadow protected Animator animator;
    @Shadow protected abstract void initAnimator(Animator animator);

    @Override
    public void cnpcef$clearCombat() {
        LivingEntityPatch<?> self = (LivingEntityPatch<?>) (Object) this;
        // Discard the old animator and its variables/queued attacks without firing end events.
        animator.setHardPause(true);
        animator = EpicFightSharedConstants.getAnimator(self);
        initAnimator(animator);
        animator.setHardPause(true);
        state = EntityState.DEFAULT_STATE;
        epicFightDamageSource = null;
        ((IHurtableCombatState) self).cnpcef$setCancelKnockback(false);
        self.setGrapplingTarget(null);
        self.setLastAttackEntity(null);
        self.setLastAttackSuccess(false);
        self.currentLivingMotion = LivingMotions.IDLE;
        self.currentCompositeMotion = LivingMotions.NONE;
    }

    @Redirect(method = "onConstructed", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/api/animation/Animator;postInit()V"))
    private void cnpcef$constructPaused(Animator newAnimator) {
        if (NpcCombatRuntime.external(((LivingEntityPatch<?>) (Object) this).getOriginal())) {
            newAnimator.setHardPause(true);
        } else {
            newAnimator.postInit();
        }
    }

    @Inject(method = "preTick", at = @At("HEAD"), cancellable = true)
    private void cnpcef$stopCachedTick(CallbackInfo ci) {
        if (NpcCombatRuntime.external(((LivingEntityPatch<?>) (Object) this).getOriginal())) ci.cancel();
    }

    @Inject(method = "getModifiedBaseDamage", at = @At("HEAD"), cancellable = true)
    private void cnpcef$externalBaseDamage(float amount, CallbackInfoReturnable<Float> cir) {
        if (NpcCombatRuntime.external(((LivingEntityPatch<?>) (Object) this).getOriginal())) cir.setReturnValue(amount);
    }

    @Inject(method = "overrideRender", at = @At("HEAD"), cancellable = true)
    private void cnpcef$nativeModel(CallbackInfoReturnable<Boolean> cir) {
        if (NpcCombatRuntime.external(((LivingEntityPatch<?>) (Object) this).getOriginal())) cir.setReturnValue(false);
    }
}
