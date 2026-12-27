// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.protocol.Message;

import java.util.HashSet;
import java.util.Map;

/** A published integrated server may belong to a client without WorldEdit. */
final class FabricHost {
    private FabricHost() {}

    static void register(boolean installed) {
        if (installed) {
            CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
                    FabricEngine.INSTANCE.commands(dispatcher));
        }
        var ready = new HashSet<ServerGamePacketListenerImpl>();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (installed) FabricEngine.INSTANCE.start(FabricLoader.getInstance().getConfigDir());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ready.clear();
            if (installed) FabricEngine.INSTANCE.stop();
        });
        // Pending channels may register inside the listener constructor, before canSend is usable.
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
            ready.add(listener);
            if (server.isDedicatedServer() || server.isPublished()) offer(listener.player, installed);
        });
        S2CPlayChannelEvents.REGISTER.register((listener, sender, server, ids) -> {
            if (ready.contains(listener) && ids.contains(BridgePayload.TYPE.id())
                    && (server.isDedicatedServer() || server.isPublished())) {
                offer(listener.player, installed);
            }
        });
        S2CPlayChannelEvents.UNREGISTER.register((listener, sender, server, ids) -> {
            if (installed && ids.contains(BridgePayload.TYPE.id())) FabricEngine.INSTANCE.leave(listener.player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> {
            ready.remove(listener);
            if (installed) FabricEngine.INSTANCE.leave(listener.player);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (installed && server.getTickCount() % 20 == 0) {
                for (var player : server.getPlayerList().getPlayers()) FabricEngine.INSTANCE.refresh(player);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(BridgePayload.TYPE, (payload, context) -> {
            var server = context.server();
            var player = context.player();
            if (!server.isDedicatedServer() && !server.isPublished()) return;
            Message request;
            try {
                request = Message.decode(payload.data());
            } catch (IllegalArgumentException invalid) {
                send(player, Message.of(Message.Op.ERROR, 0, 0, 0, Map.of("status", invalid.getMessage())));
                return;
            }
            if (!installed) {
                send(player, Message.of(Message.Op.ERROR, request.request(), 0, 0,
                        Map.of("status", "服务器未安装 WorldEdit，请联系服主")));
                return;
            }
            FabricEngine.INSTANCE.handle(player, request);
        });
    }

    private static void offer(ServerPlayer player, boolean installed) {
        send(player, installed ? FabricEngine.INSTANCE.offer() : Message.of(Message.Op.OFFER, 0, 0, 0, Map.of()));
    }

    static void send(ServerPlayer player, Message message) {
        if (message != null && ServerPlayNetworking.canSend(player, BridgePayload.TYPE)) {
            ServerPlayNetworking.send(player, new BridgePayload(message.encode()));
        }
    }
}
