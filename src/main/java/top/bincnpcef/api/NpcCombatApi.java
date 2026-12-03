package top.bincnpcef.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import noppes.npcs.entity.EntityNPCInterface;
import top.bincnpcef.common.NpcCombatRuntime;
import top.bincnpcef.common.NpcDeathRecovery;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * Combat ownership API, available since cnpcef 2.4.0 (Minecraft 1.21.1 / NeoForge).
 * Queries run on the entity's logical thread. Mutations require the server main thread.
 * An APPLIED acquisition stops EF combat before returning; clients switch on synchronization.
 * See docs/combat-api.md for supported patches and the optional integration example.
 */
public final class NpcCombatApi {
    private NpcCombatApi() {}

    /** Pure query: never constructs a patch, changes AI or sends a packet. */
    public static CombatStatus getStatus(EntityNPCInterface npc) {
        Objects.requireNonNull(npc, "npc");
        return NpcCombatRuntime.status(npc);
    }

    /** Idempotent single-owner acquisition. Invalid entities never gain ownership. */
    public static ControlResult acquireExternalControl(EntityNPCInterface npc, ResourceLocation controller) {
        Objects.requireNonNull(controller, "controller");
        if (npc == null) return ControlResult.INVALID_NPC;
        ServerLevel level = requireServerThread(npc);
        if (npc.isRemoved() || NpcDeathRecovery.dead(npc) || !npc.isAddedToLevel()
                || level.getServer().getLevel(level.dimension()) != level || level.getEntity(npc.getId()) != npc) {
            return ControlResult.INVALID_NPC;
        }
        var status = NpcCombatRuntime.status(npc);
        ControlResult result = NpcCombatRuntime.state(npc).acquire(controller, status.configured(), status.ready());
        if (result == ControlResult.APPLIED) {
            NpcCombatRuntime.stop(npc, true);
            NpcCombatRuntime.sync(npc);
        }
        return result;
    }

    /** May release a dead/removed entity, but never restarts its attack AI. */
    public static ControlResult releaseExternalControl(EntityNPCInterface npc, ResourceLocation controller) {
        Objects.requireNonNull(controller, "controller");
        if (npc == null) return ControlResult.INVALID_NPC;
        requireServerThread(npc);
        ControlResult result = NpcCombatRuntime.state(npc).release(controller);
        if (result == ControlResult.APPLIED) {
            if (!npc.isRemoved() && npc.isAddedToLevel()) {
                ((IDataDisplay) npc.display).cnpcef$rebuildCombatPatch();
            }
            NpcCombatRuntime.sync(npc);
        }
        return result;
    }

    /**
     * Register once during serial common setup (enqueueWork). Predicates must be pure and
     * identify the damage itself, including delayed hits. Duplicate IDs throw.
     * Only NPC attackers are classified; target-side defense is retained.
     */
    public static void registerExternalDamageClassifier(ResourceLocation id, Predicate<DamageSource> classifier) {
        NpcCombatRuntime.registerClassifier(Objects.requireNonNull(id, "id"),
                Objects.requireNonNull(classifier, "classifier"));
    }

    private static ServerLevel requireServerThread(EntityNPCInterface npc) {
        if (!(npc.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            throw new IllegalStateException("NPC combat ownership requires the logical server main thread");
        }
        return level;
    }
}
