package top.bincnpcef.mixin.impl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import yesman.epicfight.world.capabilities.entitypatch.HurtableEntityPatch;

@Mixin(value = HurtableEntityPatch.class, remap = false)
public interface IHurtableCombatState {
    @Accessor("cancelKnockback")
    void cnpcef$setCancelKnockback(boolean value);
}
