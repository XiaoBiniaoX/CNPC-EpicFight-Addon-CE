package com.goodbird.cnpcefaddon.mixin.impl;

import com.goodbird.cnpcefaddon.common.combat.NpcCombatControl;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

/**
 * Retain the provider for lifecycle/rebinding, but withdraw its public runtime capability.
 * This also covers EF/CE native event, knockback, packet and renderer lookups.
 */
@Mixin(value = LivingEntity.class, remap = false)
public abstract class MixinCombatCapabilityGate {
    @Inject(method = "getCapability", at = @At("HEAD"), cancellable = true)
    private <T> void cnpcef$combatCapability(Capability<T> cap, Direction side, CallbackInfoReturnable<LazyOptional<T>> cir) {
        if (cap == EpicFightCapabilities.CAPABILITY_ENTITY && (Object) this instanceof Entity entity
                && NpcCombatControl.suspended(entity)) {
            cir.setReturnValue(LazyOptional.empty());
        }
    }
}
