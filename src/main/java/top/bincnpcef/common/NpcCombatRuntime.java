package top.bincnpcef.common;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.network.PacketDistributor;
import noppes.npcs.entity.EntityNPCInterface;
import top.bincnpcef.api.CombatStatus;
import top.bincnpcef.api.IDataDisplay;
import top.bincnpcef.common.network.SPCombatStatus;
import top.bincnpcef.mixin.IAttachmentEntityPatchProvider;
import top.bincnpcef.mixin.impl.IBrainCombatBehaviors;
import yesman.epicfight.registry.entries.EpicFightAttachmentTypes;
import yesman.epicfight.world.capabilities.entitypatch.CustomHumanoidMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.CustomMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.entity.ai.goal.AnimatedAttackGoal;
import yesman.epicfight.world.entity.ai.goal.TargetChasingGoal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/** Internal bridge between the public API, entity state and EF lifecycle hooks. */
public final class NpcCombatRuntime {
    public interface PatchControl {
        void cnpcef$clearCombat();
    }

    private static final Map<ResourceLocation, Predicate<DamageSource>> CLASSIFIERS = new LinkedHashMap<>();
    private NpcCombatRuntime() {}

    public static NpcCombatState state(EntityNPCInterface npc) {
        return ((NpcCombatState.Holder) npc).cnpcef$combatState();
    }

    public static boolean external(Entity entity) {
        // EF asks during Entity's base constructor, before NPC mixin field initializers run.
        return entity instanceof EntityNPCInterface npc && state(npc) != null && state(npc).controller != null;
    }

    public static EntityPatch<?> rawPatch(EntityNPCInterface npc) {
        if (!npc.hasData(EpicFightAttachmentTypes.ENTITY_PATCH)) return null;
        return ((IAttachmentEntityPatchProvider) (Object) npc.getData(EpicFightAttachmentTypes.ENTITY_PATCH))
                .cnpcef$getEntityPatch();
    }

    public static boolean supported(EntityPatch<?> patch) {
        // Only patch implementations whose AI/lifecycle is integrated here can promise APPLIED.
        return patch != null && (patch.getClass() == CustomHumanoidMobPatch.class || patch.getClass() == CustomMobPatch.class)
                && ((IBrainCombatBehaviors) ((Mob) patch.getOriginal()).getBrain()).cnpcef$getBehaviors().isEmpty();
    }

    public static CombatStatus status(EntityNPCInterface npc) {
        if (npc.level().isClientSide()) return state(npc).remoteStatus;
        boolean configured = npc.display instanceof IDataDisplay display && display.cnpcef$hasEFModel();
        boolean ready = configured && !npc.isRemoved() && !NpcDeathRecovery.dead(npc)
                && ((IDataDisplay) npc.display).cnpcef$isCombatReady();
        return new CombatStatus(configured, ready, state(npc).controller);
    }

    public static boolean blockAI(Entity entity) {
        return entity instanceof EntityNPCInterface npc
                && (external(npc) || npc.isRemoved() || NpcDeathRecovery.dead(npc));
    }

    public static void removeCombatGoals(EntityNPCInterface npc) {
        // GoalSelector.removeGoal calls WrappedGoal.stop for running goals. Keep all native goals.
        var goals = npc.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g instanceof AnimatedAttackGoal<?> || g instanceof TargetChasingGoal).toList();
        goals.forEach(npc.goalSelector::removeGoal);
    }

    public static void stop(EntityNPCInterface npc, boolean stopMovement) {
        removeCombatGoals(npc);
        if (rawPatch(npc) instanceof LivingEntityPatch<?> patch) {
            ((PatchControl) patch).cnpcef$clearCombat();
            if (!stopMovement) return;
            npc.getNavigation().stop();
            if (NpcBowDrawFlow.isRealFlowWeapon(npc.getMainHandItem())) NpcBowDrawFlow.reset(npc);
            else if (npc.isBlocking()) npc.stopUsingItem();
            // This EF version drives non-horse mounts from HumanoidMobPatch.preTick.
            if (npc.getVehicle() instanceof Mob mount) {
                var speed = mount.getAttribute(Attributes.MOVEMENT_SPEED);
                var id = ResourceLocation.fromNamespaceAndPath("epicfight", "passenger_chase_speed_boost");
                if (speed != null && speed.hasModifier(id)) {
                    speed.removeModifier(id);
                    mount.getNavigation().stop();
                }
            }
        }
    }

    public static void registerClassifier(ResourceLocation id, Predicate<DamageSource> classifier) {
        if (CLASSIFIERS.putIfAbsent(id, classifier) != null) {
            throw new IllegalArgumentException("Duplicate NPC damage classifier: " + id);
        }
    }

    public static boolean externalDamage(DamageSource source) {
        if (!(source.getEntity() instanceof EntityNPCInterface npc)) return false;
        if (external(npc)) return true;
        return CLASSIFIERS.values().stream().anyMatch(classifier -> classifier.test(source));
    }

    public static void sync(EntityNPCInterface npc) {
        if (npc.level().isClientSide() || npc.isRemoved() || !npc.isAddedToLevel()) return;
        CombatStatus status = status(npc);
        if (status.equals(state(npc).lastSent)) return;
        state(npc).lastSent = status;
        PacketDistributor.sendToPlayersTrackingEntity(npc, new SPCombatStatus(npc.getId(), status));
    }

    public static void receive(EntityNPCInterface npc, CombatStatus status, boolean rebuild) {
        boolean changed = !Objects.equals(state(npc).controller, status.externalController());
        state(npc).controller = status.externalController();
        state(npc).remoteStatus = status;
        if (changed) {
            stop(npc, status.externalController() != null);
            // Spawn-NBT applies configuration/equipment first; its TAIL performs the rebuild.
            if (rebuild) ((IDataDisplay) npc.display).cnpcef$rebuildCombatPatch();
        }
    }
}
