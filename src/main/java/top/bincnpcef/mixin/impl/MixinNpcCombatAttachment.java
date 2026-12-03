package top.bincnpcef.mixin.impl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.bincnpcef.common.NpcCombatRuntime;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.provider.AttachmentEntityPatchProvider;

/** Keep the attachment for lifecycle/configuration, but give EF runtime consumers no active patch. */
@Mixin(value = AttachmentEntityPatchProvider.class, remap = false)
public class MixinNpcCombatAttachment {
    @Shadow private EntityPatch<?> entitypatch;

    @Inject(method = "getCapability", at = @At("HEAD"), cancellable = true)
    private void cnpcef$externalControl(CallbackInfoReturnable<EntityPatch<?>> cir) {
        if (entitypatch != null && NpcCombatRuntime.external(entitypatch.getOriginal())) cir.setReturnValue(null);
    }
}
