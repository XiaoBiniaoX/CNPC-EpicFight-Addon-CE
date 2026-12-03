package com.goodbird.cnpcefaddon.common.combat;

import net.minecraft.world.entity.LivingEntity;
import net.shelmarow.combat_evolution.effect.CEMobEffects;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import net.shelmarow.combat_evolution.tickTask.TickTask;
import net.shelmarow.combat_evolution.tickTask.TickTaskManager;
import noppes.npcs.entity.EntityNPCInterface;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

/** Loaded only through the CE optional facade. CE 2.2.6 has no task cancellation API. */
public final class CeExecutionCleanup {
    private static final Field TASKS;
    private static final Field EXECUTOR;
    private static final Field TARGET;
    private static final Field LOCKS;

    static {
        try {
            TASKS = TickTaskManager.class.getDeclaredField("taskMap");
            EXECUTOR = ExecutionTask.class.getDeclaredField("executor");
            TARGET = ExecutionTask.class.getDeclaredField("target");
            LOCKS = ExecutionHandler.class.getDeclaredField("EXECUTION_TARGETS");
            TASKS.setAccessible(true);
            EXECUTOR.setAccessible(true);
            TARGET.setAccessible(true);
            LOCKS.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private CeExecutionCleanup() {}

    @SuppressWarnings("unchecked")
    public static void cancel(EntityNPCInterface npc) {
        if (npc.level().isClientSide()) return;
        try {
            Map<UUID, TickTask> tasks = (Map<UUID, TickTask>) TASKS.get(null);
            var iterator = tasks.values().iterator();
            while (iterator.hasNext()) {
                TickTask task = iterator.next();
                if (!(task instanceof ExecutionTask)) continue;
                LivingEntity executor = (LivingEntity) EXECUTOR.get(task);
                LivingEntity target = (LivingEntity) TARGET.get(task);
                if (executor != npc && target != npc) continue;
                iterator.remove();
                task.onFinish();
                for (LivingEntity participant : new LivingEntity[]{executor, target}) {
                    participant.removeEffect(CEMobEffects.ON_EXECUTION.get());
                    participant.removeEffect(CEMobEffects.FULL_STUN_IMMUNITY.get());
                    if (participant == npc) continue; // The caller resets the NPC animator without callbacks.
                    LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(participant, LivingEntityPatch.class);
                    if (patch != null) {
                        var animation = patch.getAnimator().getPlayerFor(null).getRealAnimation();
                        patch.stopPlaying(animation);
                        patch.setGrapplingTarget(null);
                    }
                }
            }
            Map<UUID, UUID> locks = (Map<UUID, UUID>) LOCKS.get(null);
            locks.entrySet().removeIf(entry -> entry.getKey().equals(npc.getUUID()) || entry.getValue().equals(npc.getUUID()));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot release CE execution state", e);
        }
    }
}
