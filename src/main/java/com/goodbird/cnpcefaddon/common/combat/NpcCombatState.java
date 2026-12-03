package com.goodbird.cnpcefaddon.common.combat;

import com.goodbird.cnpcefaddon.api.CombatStatus;
import net.minecraft.resources.ResourceLocation;

/** Entity-instance state. Never serialized into persistent NPC data. */
public final class NpcCombatState {
    public ResourceLocation controller;
    public boolean rebuilding;
    public boolean clientStatusReceived;
    public CombatStatus clientStatus = new CombatStatus(false, false, null);
}
