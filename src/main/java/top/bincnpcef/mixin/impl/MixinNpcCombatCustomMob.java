package top.bincnpcef.mixin.impl;

import noppes.npcs.entity.EntityNPCInterface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.bincnpcef.common.NpcCombatRuntime;
import yesman.epicfight.world.capabilities.entitypatch.CustomMobPatch;

@Mixin(value = CustomMobPatch.class, remap = false)
public class MixinNpcCombatCustomMob {
    @Inject(method = "initAI", at = @At("HEAD"), cancellable = true)
    private void cnpcef$gateCombat(CallbackInfo ci) {
        if (((CustomMobPatch<?>) (Object) this).getOriginal() instanceof EntityNPCInterface npc) {
            NpcCombatRuntime.removeCombatGoals(npc);
            if (NpcCombatRuntime.blockAI(npc)) ci.cancel();
        }
    }
}
