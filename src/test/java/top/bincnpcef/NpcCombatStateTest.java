package top.bincnpcef;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import top.bincnpcef.api.CombatStatus;
import top.bincnpcef.common.NpcCombatState;

import static org.junit.jupiter.api.Assertions.*;
import static top.bincnpcef.api.ControlResult.*;

class NpcCombatStateTest {
    private static final ResourceLocation GUN = ResourceLocation.parse("cnpcgun:combat");
    private static final ResourceLocation OTHER = ResourceLocation.parse("other:combat");

    @Test
    void unavailableConfigurationNeverGrantsOwnership() {
        var state = new NpcCombatState();
        assertEquals(NOT_CONFIGURED, state.acquire(GUN, false, false));
        assertEquals(NOT_READY, state.acquire(GUN, true, false));
        assertNull(state.controller);
        assertEquals(UNCHANGED, state.release(GUN));
    }

    @Test
    void ownershipSurvivesLostConfigurationAndCannotBeStolen() {
        var state = new NpcCombatState();
        assertEquals(APPLIED, state.acquire(GUN, true, true));
        assertEquals(UNCHANGED, state.acquire(GUN, false, false));
        assertEquals(OWNER_MISMATCH, state.acquire(OTHER, false, false));
        assertEquals(OWNER_MISMATCH, state.release(OTHER));
        assertEquals(GUN, state.controller);
        assertEquals(APPLIED, state.release(GUN));
        assertEquals(UNCHANGED, state.release(GUN));
        assertNull(state.controller);
        assertEquals(NOT_READY, state.acquire(GUN, true, false));
    }

    @Test
    void repeatedSwitchesAndSeparateEntitiesDoNotShareOwnership() {
        var first = new NpcCombatState();
        var clone = new NpcCombatState();
        for (int i = 0; i < 100; i++) {
            assertEquals(APPLIED, first.acquire(GUN, true, true));
            assertNull(clone.controller);
            assertEquals(APPLIED, first.release(GUN));
        }
        assertEquals(APPLIED, clone.acquire(OTHER, true, true));
        assertNull(first.controller);
    }

    @Test
    void activeRequiresConfigurationReadinessAndNoOwner() {
        for (boolean configured : new boolean[]{false, true}) {
            for (boolean ready : new boolean[]{false, true}) {
                assertEquals(configured && ready, new CombatStatus(configured, ready, null).epicFightActive());
                assertFalse(new CombatStatus(configured, ready, GUN).epicFightActive());
            }
        }
    }
}
