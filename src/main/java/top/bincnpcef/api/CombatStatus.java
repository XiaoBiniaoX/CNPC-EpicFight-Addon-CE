package top.bincnpcef.api;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Snapshot of saved configuration, supported patch readiness and temporary ownership. */
public record CombatStatus(boolean configured, boolean ready, @Nullable ResourceLocation externalController) {
    public boolean epicFightActive() {
        return configured && ready && externalController == null;
    }
}
