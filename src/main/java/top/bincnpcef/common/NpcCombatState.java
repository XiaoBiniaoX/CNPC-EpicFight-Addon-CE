package top.bincnpcef.common;

import net.minecraft.resources.ResourceLocation;
import top.bincnpcef.api.CombatStatus;
import top.bincnpcef.api.ControlResult;

/** Entity-instance state, deliberately absent from persistent NBT. Internal, not a caller API. */
public final class NpcCombatState {
    public interface Holder {
        NpcCombatState cnpcef$combatState();
    }

    public ResourceLocation controller;
    public CombatStatus remoteStatus = new CombatStatus(false, false, null);
    public CombatStatus lastSent;

    public ControlResult acquire(ResourceLocation owner, boolean configured, boolean ready) {
        if (controller != null) return controller.equals(owner) ? ControlResult.UNCHANGED : ControlResult.OWNER_MISMATCH;
        if (!configured) return ControlResult.NOT_CONFIGURED;
        if (!ready) return ControlResult.NOT_READY;
        controller = owner;
        return ControlResult.APPLIED;
    }

    public ControlResult release(ResourceLocation owner) {
        if (controller == null) return ControlResult.UNCHANGED;
        if (!controller.equals(owner)) return ControlResult.OWNER_MISMATCH;
        controller = null;
        return ControlResult.APPLIED;
    }
}
