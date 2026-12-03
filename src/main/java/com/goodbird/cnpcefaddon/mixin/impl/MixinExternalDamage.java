package com.goodbird.cnpcefaddon.mixin.impl;

import com.goodbird.cnpcefaddon.common.combat.NpcCombatControl;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.events.EntityEvents;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Only bypass the attacker multiplier; the rest of hurtEvent (including victim defence) runs. */
@Mixin(value = EntityEvents.class, remap = false)
public abstract class MixinExternalDamage {
    @Redirect(method = "hurtEvent", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;getModifiedBaseDamage(F)F"))
    private static float cnpcef$externalDamage(LivingEntityPatch<?> attacker, float amount, LivingHurtEvent event) {
        return NpcCombatControl.externalDamage(event.getSource()) ? amount : attacker.getModifiedBaseDamage(amount);
    }
}
