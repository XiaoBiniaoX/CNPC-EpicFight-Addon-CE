package top.bincnpcef.common.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import noppes.npcs.entity.EntityNPCInterface;
import top.bincnpcef.api.CombatStatus;
import top.bincnpcef.common.NpcCombatRuntime;

public record SPCombatStatus(int entityId, CombatStatus status) implements CustomPacketPayload {
    public static final Type<SPCombatStatus> TYPE = new Type<>(ResourceLocation.parse("cnpcef:combat_status"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SPCombatStatus> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> {
                buf.writeVarInt(msg.entityId);
                buf.writeBoolean(msg.status.configured());
                buf.writeBoolean(msg.status.ready());
                buf.writeNullable(msg.status.externalController(), FriendlyByteBuf::writeResourceLocation);
            }, buf -> new SPCombatStatus(buf.readVarInt(), new CombatStatus(buf.readBoolean(), buf.readBoolean(),
                    buf.readNullable(FriendlyByteBuf::readResourceLocation))));

    public static void handle(SPCombatStatus msg, IPayloadContext context) {
        // PayloadRegistrar defaults to MAIN, matching EF's ordered animation handlers.
        if (context.player().level().getEntity(msg.entityId) instanceof EntityNPCInterface npc) {
            NpcCombatRuntime.receive(npc, msg.status, true);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
