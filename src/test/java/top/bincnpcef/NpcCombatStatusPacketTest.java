package top.bincnpcef;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import top.bincnpcef.api.CombatStatus;
import top.bincnpcef.common.network.SPCombatStatus;

import static org.junit.jupiter.api.Assertions.*;

class NpcCombatStatusPacketTest {
    @Test
    void roundTripsAcquisitionConfigurationLossAndRelease() {
        var owner = ResourceLocation.parse("cnpcgun:combat");
        for (var status : new CombatStatus[]{new CombatStatus(true, true, owner),
                new CombatStatus(false, false, owner), new CombatStatus(true, true, null)}) {
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                var packet = new SPCombatStatus(32768, status);
                SPCombatStatus.STREAM_CODEC.encode(buffer, packet);
                assertEquals(packet, SPCombatStatus.STREAM_CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
    }
}
