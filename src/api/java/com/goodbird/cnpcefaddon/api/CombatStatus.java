package com.goodbird.cnpcefaddon.api;

import net.minecraft.resources.ResourceLocation;

/** Immutable snapshot; externalController is null when no external system owns combat. */
public record CombatStatus(boolean configured, boolean ready, ResourceLocation externalController) {
    public boolean epicFightActive() {
        return configured && ready && externalController == null;
    }
}
