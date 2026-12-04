package com.goodbird.cnpcefaddon.common.network;

import com.goodbird.cnpcefaddon.workbench.*;
import com.google.gson.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.*;

/** Read-only server resources. Never accepts JSON, commands, or filesystem paths from a client. */
public final class WorkbenchNetwork {
    public record Request(int token, String resource) {
        public static Request decode(FriendlyByteBuf buf) { return new Request(buf.readVarInt(), buf.readUtf(512)); }
        public static void encode(Request p, FriendlyByteBuf buf) { buf.writeVarInt(p.token); buf.writeUtf(p.resource, 512); }
        public static void handle(Request p, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null) return;
                if (!player.hasPermissions(2)) { send(player, p.token, "ERROR", "读取服务器数据包需要管理员权限"); return; }
                var manager = player.server.getResourceManager();
                if (p.resource.isEmpty()) {
                    JsonArray list = new JsonArray();
                    for (CombatFormat format : CombatFormat.values()) for (String dir : new String[]{format.nativeDirectory, format.npcDirectory})
                        manager.listResources(dir, id -> id.getPath().endsWith(".json")).forEach((id, resource) -> {
                            JsonObject item = new JsonObject(); item.addProperty("path", id.toString()); item.addProperty("source", resource.sourcePackId()); list.add(item);
                        });
                    send(player, p.token, "INDEX", list.toString());
                } else {
                    ResourceLocation id = ResourceLocation.tryParse(p.resource);
                    if (id == null || CombatFormat.forDirectory(id.getPath().split("/", 2)[0]).isEmpty() || !id.getPath().endsWith(".json")) {
                        send(player, p.token, "ERROR", "无效战斗配置资源路径"); return;
                    }
                    try {
                        var resource = manager.getResourceOrThrow(id);
                        byte[] bytes;
                        try (InputStream input = resource.open()) { bytes = input.readNBytes(WorkbenchFiles.MAX_JSON_BYTES + 1); }
                        if (bytes.length > WorkbenchFiles.MAX_JSON_BYTES) throw new IOException("配置超过 16 MiB");
                        send(player, p.token, p.resource, new String(bytes, StandardCharsets.UTF_8));
                    } catch (IOException e) { send(player, p.token, "ERROR", e.getMessage()); }
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record Reply(int token, String resource, int index, int count, String text) {
        public static Reply decode(FriendlyByteBuf buf) {
            int token = buf.readVarInt(); String resource = buf.readUtf(512); int index = buf.readVarInt(), count = buf.readVarInt();
            if (count < 1 || count > (WorkbenchFiles.MAX_JSON_BYTES + 7998) / 7999 || index < 0 || index >= count) throw new IllegalArgumentException("无效资源分片");
            return new Reply(token, resource, index, count, buf.readUtf(8000));
        }
        public static void encode(Reply p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.token); buf.writeUtf(p.resource, 512); buf.writeVarInt(p.index); buf.writeVarInt(p.count); buf.writeUtf(p.text, 8000);
        }
        public static void handle(Reply p, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> receiver.accept(p)); context.setPacketHandled(true);
        }
    }

    public static Consumer<Reply> receiver = reply -> {};

    private static void send(ServerPlayer player, int token, String resource, String text) {
        if (text.length() > WorkbenchFiles.MAX_JSON_BYTES) { resource = "ERROR"; text = "资源目录超过 16 MiB"; }
        List<String> parts = new ArrayList<>();
        for (int offset = 0; offset < text.length();) {
            int end = Math.min(text.length(), offset + 8000);
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            parts.add(text.substring(offset, end)); offset = end;
        }
        if (parts.isEmpty()) parts.add("");
        for (int i = 0; i < parts.size(); i++) NetworkHandler.send(player, new Reply(token, resource, i, parts.size(), parts.get(i)));
    }
}
