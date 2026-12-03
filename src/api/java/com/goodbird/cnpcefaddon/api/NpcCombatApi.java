package com.goodbird.cnpcefaddon.api;

import com.goodbird.cnpcefaddon.common.combat.NpcCombatControl;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import noppes.npcs.entity.EntityNPCInterface;

import java.util.function.Predicate;

/**
 * External combat integration, available since 2.10.0. Do not copy these classes into
 * another mod: compileOnly against this addon and isolate optional integration classes.
 */
public final class NpcCombatApi {
    private NpcCombatApi() {}

    /** Side-effect-free query on the entity's logical thread; clients read the last server snapshot. */
    public static CombatStatus getStatus(EntityNPCInterface npc) {
        return NpcCombatControl.status(npc);
    }

    /**
     * Server main thread only. APPLIED means combat has stopped before return.
     * The same owner is idempotent even if configuration becomes unavailable.
     * @throws IllegalStateException when called on a client or off the server thread
     * @throws NullPointerException when controller is null
     */
    public static ControlResult acquireExternalControl(EntityNPCInterface npc, ResourceLocation controller) {
        return NpcCombatControl.acquire(npc, controller);
    }

    /**
     * Server main thread only. Restores from current equipment/configuration, never an old combo.
     * An owned dead/removed NPC can be released without restarting its AI.
     */
    public static ControlResult releaseExternalControl(EntityNPCInterface npc, ResourceLocation controller) {
        return NpcCombatControl.release(npc, controller);
    }

    /**
     * Register once during serial common setup (enqueueWork). Predicates must be pure,
     * and identify the source independently of the shooter's current weapon/control owner.
     * Only NPC attackers are classified; victim defence remains active.
     * @throws IllegalArgumentException for a duplicate id
     */
    public static void registerExternalDamageClassifier(ResourceLocation id, Predicate<DamageSource> classifier) {
        NpcCombatControl.registerClassifier(id, classifier);
    }
}
