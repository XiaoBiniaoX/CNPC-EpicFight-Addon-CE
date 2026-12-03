package top.bincnpcef.mixin.impl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.bincnpcef.common.NpcCombatRuntime;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;

@Mixin(value = HumanoidMobPatch.class, remap = false)
public class MixinNpcCombatHumanoid {
    @Inject(method = {"initAI", "setAIAsMounted", "setAIAsInfantry", "modifyLivingMotionByCurrentItem", "preTick"},
            at = @At("HEAD"), cancellable = true)
    private void cnpcef$gateCombat(CallbackInfo ci) {
        if (NpcCombatRuntime.blockAI(((HumanoidMobPatch<?>) (Object) this).getOriginal())) ci.cancel();
    }
}
