package com.goodbird.cnpcefaddon.mixin.impl;

import com.goodbird.cnpcefaddon.api.CombatStatus;
import com.goodbird.cnpcefaddon.common.combat.NpcCombatControl;
import com.goodbird.cnpcefaddon.common.combat.NpcCombatState;
import com.goodbird.cnpcefaddon.mixin.IDataDisplay;
import com.goodbird.cnpcefaddon.mixin.INpcCombatState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import noppes.npcs.entity.EntityNPCInterface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityNPCInterface.class)
public abstract class MixinNpcCombatState implements INpcCombatState {
    @Unique private final NpcCombatState cnpcef$combatState = new NpcCombatState();
    @Unique private boolean cnpcef$resumeAfterSpawn;

    @Override
    public NpcCombatState cnpcef$getCombatState() {
        return cnpcef$combatState;
    }

    // These two methods are CNPC's network payload, NOT write/readAdditionalSaveData.
    @Inject(method = "writeSpawnData()Lnet/minecraft/nbt/CompoundTag;", at = @At("RETURN"), remap = false)
    private void cnpcef$writeCombatStatus(CallbackInfoReturnable<CompoundTag> cir) {
        CombatStatus status = NpcCombatControl.status((EntityNPCInterface) (Object) this);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Configured", status.configured());
        tag.putBoolean("Ready", status.ready());
        if (status.externalController() != null) tag.putString("Owner", status.externalController().toString());
        cir.getReturnValue().put("cnpcefCombatStatus", tag);
    }

    @Inject(method = "readSpawnData(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("HEAD"), remap = false)
    private void cnpcef$readCombatStatus(CompoundTag data, CallbackInfo ci) {
        EntityNPCInterface npc = (EntityNPCInterface) (Object) this;
        if (!npc.level().isClientSide()) return;
        CompoundTag tag = data.getCompound("cnpcefCombatStatus");
        boolean wasSuspended = NpcCombatControl.suspended(npc);
        cnpcef$combatState.clientStatusReceived = data.contains("cnpcefCombatStatus");
        ResourceLocation owner = tag.contains("Owner") ? ResourceLocation.tryParse(tag.getString("Owner")) : null;
        cnpcef$resumeAfterSpawn = (cnpcef$combatState.controller != null && owner == null)
                || (cnpcef$combatState.clientStatus.configured() && !tag.getBoolean("Configured"));
        cnpcef$combatState.controller = owner;
        cnpcef$combatState.clientStatus = new CombatStatus(tag.getBoolean("Configured"), tag.getBoolean("Ready"), owner);
        cnpcef$resumeAfterSpawn |= wasSuspended && !NpcCombatControl.suspended(npc);
        if (data.contains("cnpcefCombatStatus") && !tag.getBoolean("Configured")) {
            ((IDataDisplay) npc.display).setEFModel(null, false);
        }
        if (!wasSuspended && NpcCombatControl.suspended(npc)) {
            NpcCombatControl.stop(npc, NpcCombatControl.rawPatch(npc));
        }
    }

    @Inject(method = "readSpawnData(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("RETURN"), remap = false)
    private void cnpcef$resumeCombat(CompoundTag data, CallbackInfo ci) {
        if (cnpcef$resumeAfterSpawn) {
            cnpcef$resumeAfterSpawn = false;
            ((IDataDisplay) ((EntityNPCInterface) (Object) this).display).refreshEFModel();
        }
    }
}
