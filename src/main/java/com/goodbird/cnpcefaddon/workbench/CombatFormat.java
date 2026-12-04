package com.goodbird.cnpcefaddon.workbench;

import java.util.*;

public enum CombatFormat {
    EPIC_FIGHT("Epic Fight", "epicfight_mobpatch", "npc_epicfight_mobpatch"),
    INDESTRUCTIBLE("坚不可摧", "advanced_mobpatch", "adv_npc_epicfight_mobpatch"),
    COMBAT_EVOLUTION("CombatEvolution", "ce_mobpatch", "ce_npc_epicfight_mobpatch");

    public final String label, nativeDirectory, npcDirectory;

    CombatFormat(String label, String nativeDirectory, String npcDirectory) {
        this.label = label;
        this.nativeDirectory = nativeDirectory;
        this.npcDirectory = npcDirectory;
    }

    public static Optional<CombatFormat> forDirectory(String directory) {
        return Arrays.stream(values()).filter(f -> f.nativeDirectory.equals(directory) || f.npcDirectory.equals(directory)).findFirst();
    }
}
