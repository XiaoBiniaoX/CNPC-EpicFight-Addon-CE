package com.goodbird.cnpcefaddon.common.combat;

import com.goodbird.cnpcefaddon.api.CombatStatus;
import com.goodbird.cnpcefaddon.api.ControlResult;
import com.goodbird.cnpcefaddon.common.NpcBowDrawFlow;
import com.goodbird.cnpcefaddon.common.NpcPatchReloadListener;
import com.goodbird.cnpcefaddon.common.patch.INpcPatch;
import com.goodbird.cnpcefaddon.mixin.ICombatPatchReset;
import com.goodbird.cnpcefaddon.mixin.IDataDisplay;
import com.goodbird.cnpcefaddon.mixin.IMixinCapabilityDispatcher;
import com.goodbird.cnpcefaddon.mixin.INpcCombatState;
import com.goodbird.cnpcefaddon.mixin.impl.MixinCapabilityProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import noppes.npcs.entity.EntityNPCInterface;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.provider.EntityPatchProvider;
import yesman.epicfight.world.capabilities.item.CapabilityItem;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

public final class NpcCombatControl {
    private static final Map<ResourceLocation, Predicate<DamageSource>> CLASSIFIERS = new LinkedHashMap<>();

    private NpcCombatControl() {}

    public static NpcCombatState state(EntityNPCInterface npc) {
        return ((INpcCombatState) npc).cnpcef$getCombatState();
    }

    /** No capability lookup: safe to call from the capability boundary itself. */
    public static boolean suspended(Entity entity) {
        if (!(entity instanceof EntityNPCInterface npc)) return false;
        NpcCombatState state = state(npc);
        // A superclass constructor can query capabilities before the NPC mixin field is initialized.
        return state != null && (state.controller != null || state.rebuilding
                || (npc.level().isClientSide() && state.clientStatusReceived && !state.clientStatus.epicFightActive()));
    }

    /** Internal inspection of the retained provider, bypassing the public capability mask. */
    public static LivingEntityPatch<?> rawPatch(EntityNPCInterface npc) {
        var dispatcher = ((MixinCapabilityProvider) npc).invokeGetCapabilities();
        if (dispatcher == null) return null;
        for (var provider : ((IMixinCapabilityDispatcher) (Object) dispatcher).getCaps()) {
            if (provider instanceof EntityPatchProvider ep && ep.get() instanceof LivingEntityPatch<?> patch) {
                return patch;
            }
        }
        return null;
    }

    public static CombatStatus status(EntityNPCInterface npc) {
        if (npc == null) return new CombatStatus(false, false, null);
        NpcCombatState state = state(npc);
        if (npc.level().isClientSide()) return state.clientStatus;
        boolean configured = npc.display != null && ((IDataDisplay) npc.display).hasEFModel();
        LivingEntityPatch<?> patch = rawPatch(npc);
        boolean ready = configured && patch instanceof INpcPatch supported && patch.isInitialized()
                && supported.getPatchProviderIdentity() != null
                && supported.getPatchProviderIdentity() == NpcPatchReloadListener.branchPatchProvider.resolveProvider(npc);
        return new CombatStatus(configured, ready, state.controller);
    }

    public static ControlResult acquire(EntityNPCInterface npc, ResourceLocation controller) {
        Objects.requireNonNull(controller, "controller");
        if (npc == null) return ControlResult.INVALID_NPC;
        checkThread(npc);
        if (!valid(npc)) return ControlResult.INVALID_NPC;
        NpcCombatState state = state(npc);
        if (state.controller != null) {
            return state.controller.equals(controller) ? ControlResult.UNCHANGED : ControlResult.OWNER_MISMATCH;
        }
        CombatStatus status = status(npc);
        if (!status.configured()) return ControlResult.NOT_CONFIGURED;
        if (!status.ready()) return ControlResult.NOT_READY;
        com.goodbird.cnpcefaddon.common.CeNpcPatchOptional.cancelExecution(npc);
        state.controller = controller;
        LivingEntityPatch<?> patch = rawPatch(npc);
        // EF mirrors offhand weapon modifiers onto its own attributes. Remove the old mirror
        // before the external owner changes equipment; equipment events are masked while paused.
        patch.updateHeldItem(patch.getHoldingItemCapability(InteractionHand.OFF_HAND), CapabilityItem.EMPTY,
                npc.getOffhandItem(), ItemStack.EMPTY, InteractionHand.OFF_HAND);
        stop(npc, patch);
        npc.updateClient();
        return ControlResult.APPLIED;
    }

    public static ControlResult release(EntityNPCInterface npc, ResourceLocation controller) {
        Objects.requireNonNull(controller, "controller");
        if (npc == null) return ControlResult.INVALID_NPC;
        checkThread(npc);
        NpcCombatState state = state(npc);
        if (state.controller == null) return valid(npc) ? ControlResult.UNCHANGED : ControlResult.INVALID_NPC;
        if (!state.controller.equals(controller)) return ControlResult.OWNER_MISMATCH;
        state.controller = null;
        if (valid(npc)) {
            // Rebuild even when the provider is unchanged: no saved combo/guard/event queue survives.
            state.rebuilding = true;
            try {
                ((IDataDisplay) npc.display).refreshEFModel();
                LivingEntityPatch<?> rebuilt = rawPatch(npc);
                if (status(npc).ready()) {
                    rebuilt.updateHeldItem(CapabilityItem.EMPTY,
                            rebuilt.getHoldingItemCapability(InteractionHand.OFF_HAND),
                            ItemStack.EMPTY, npc.getOffhandItem(), InteractionHand.OFF_HAND);
                }
            } finally {
                state.rebuilding = false;
            }
            LivingEntityPatch<?> patch = rawPatch(npc);
            if (status(npc).ready() && patch instanceof INpcPatch supported) supported.refreshCombatAI();
            npc.updateAI = true;
        }
        if (!npc.isRemoved()) npc.updateClient();
        return ControlResult.APPLIED;
    }

    private static void checkThread(EntityNPCInterface npc) {
        if (npc.level().isClientSide() || npc.getServer() == null || !npc.getServer().isSameThread()) {
            throw new IllegalStateException("NPC combat control requires the logical server main thread");
        }
    }

    private static boolean valid(EntityNPCInterface npc) {
        return npc.isAlive() && !npc.isKilled() && !npc.isRemoved()
                && npc.level() instanceof ServerLevel level
                && level.getServer().getLevel(level.dimension()) == level && level.getEntity(npc.getId()) == npc;
    }

    public static void stop(EntityNPCInterface npc, LivingEntityPatch<?> patch) {
        if (!(patch instanceof INpcPatch supported)) return;
        if (!npc.level().isClientSide()) {
            // removeGoal stops running WrappedGoals; keep target selection and unrelated CNPC goals.
            var goals = npc.goalSelector.getAvailableGoals().stream().map(w -> w.getGoal())
                    .filter(goal -> {
                        String name = goal.getClass().getName();
                        return name.startsWith("yesman.epicfight.world.entity.ai.goal.")
                                || name.startsWith("com.nameless.indestructible.world.ai.goal.")
                                || name.startsWith("net.shelmarow.combat_evolution.ai.goal.");
                    }).toList();
            goals.forEach(npc.goalSelector::removeGoal);
            npc.getNavigation().stop();
            npc.getMoveControl().setWantedPosition(npc.getX(), npc.getY(), npc.getZ(), 0.0D);
            if (NpcBowDrawFlow.isRealFlowWeapon(npc.getUseItem())) npc.stopUsingItem();
        }
        supported.stopCombat();
        ((ICombatPatchReset) patch).cnpcef$resetCombat();
    }

    public static void registerClassifier(ResourceLocation id, Predicate<DamageSource> classifier) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(classifier, "classifier");
        if (CLASSIFIERS.putIfAbsent(id, classifier) != null) {
            throw new IllegalArgumentException("Duplicate external damage classifier: " + id);
        }
    }

    public static boolean externalDamage(DamageSource source) {
        if (!(source.getEntity() instanceof EntityNPCInterface npc)) return false;
        if (suspended(npc)) return true;
        for (Predicate<DamageSource> classifier : CLASSIFIERS.values()) {
            if (classifier.test(source)) return true;
        }
        return false;
    }
}
