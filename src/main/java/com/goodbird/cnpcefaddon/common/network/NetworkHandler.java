package com.goodbird.cnpcefaddon.common.network;

import com.goodbird.cnpcefaddon.CNPCEpicFightAddon;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import noppes.npcs.util.CustomNPCsScheduler;

public class NetworkHandler {
    private static final String PROTOCOL = "CNPCEFADDON";

    public static SimpleChannel CHANNEL;

    public static int index = 0;

    public static void register() {
        CHANNEL = NetworkRegistry.ChannelBuilder
                .named(ResourceLocation.fromNamespaceAndPath(CNPCEpicFightAddon.MODID, "packets"))
                .clientAcceptedVersions(PROTOCOL::equals)
                .serverAcceptedVersions(PROTOCOL::equals)
                .networkProtocolVersion(() -> PROTOCOL)
                .simpleChannel();

        index = 0;
        CHANNEL.registerMessage(index++, SPDatapackSync.class, SPDatapackSync::toBytes, SPDatapackSync::fromBytes, SPDatapackSync::handle);
        CHANNEL.registerMessage(index++, WorkbenchNetwork.Request.class, WorkbenchNetwork.Request::encode, WorkbenchNetwork.Request::decode, WorkbenchNetwork.Request::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(index++, WorkbenchNetwork.Reply.class, WorkbenchNetwork.Reply::encode, WorkbenchNetwork.Reply::decode, WorkbenchNetwork.Reply::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
    }

    public static <MSG> void send(ServerPlayer player, MSG msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }

    public static <MSG> void sendDelayed(ServerPlayer player, MSG msg, int delay) {
        CustomNPCsScheduler.runTack(() -> CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg), delay);
    }

    public static <MSG> void sendNearby(Level level, BlockPos pos, int range, MSG msg) {
        CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(pos.getX(), pos.getY(), pos.getZ(), range, level.dimension())), msg);
    }

    public static <MSG> void sendNearby(Entity entity, MSG msg) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), msg);
    }

    public static <MSG> void sendAll(MSG msg) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), msg);
    }

    public static <MSG> void sendServer(MSG msg){
        if(msg instanceof Packet){
            Minecraft.getInstance().getConnection().getConnection().send((Packet)msg);
        }
        else{
            CHANNEL.sendToServer(msg);
        }
    }
}
