package top.aihmc.voxitect.fabric;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ClientboundPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import top.aihmc.voxitect.protocol.Message;

import java.util.HashSet;
import java.util.Map;

/** The common mod entry point must also work on a client or server without WorldEdit. */
final class FabricHost {
    private FabricHost() {}

    static void register() {
        var loader = FabricLoader.getInstance();
        var engine = loader.getModContainer("worldedit");
        boolean compatible = engine.isPresent() && loader.getModContainer("voxitect").orElseThrow()
                .getMetadata().getSuggests().stream().filter(dep -> dep.getModId().equals("worldedit"))
                .allMatch(dep -> dep.matches(engine.orElseThrow().getMetadata().getVersion()));
        var ready = new HashSet<ServerGamePacketListenerImpl>();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (compatible) FabricEngine.start();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ready.clear();
            if (compatible) FabricEngine.stop();
        });
        // Pending channels may register inside the listener constructor, before canSend is usable.
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
            ready.add(listener);
            if (server.isDedicatedServer() || server.isPublished()) offer(listener.player, compatible);
        });
        ClientboundPlayChannelEvents.REGISTER.register((listener, sender, server, ids) -> {
            if (ready.contains(listener) && ids.contains(BridgePayload.TYPE.id())
                    && (server.isDedicatedServer() || server.isPublished())) {
                offer(listener.player, compatible);
            }
        });
        ClientboundPlayChannelEvents.UNREGISTER.register((listener, sender, server, ids) -> {
            if (compatible && ids.contains(BridgePayload.TYPE.id())) FabricEngine.leave(listener.player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> {
            ready.remove(listener);
            if (compatible) FabricEngine.leave(listener.player);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (compatible && server.getTickCount() % 20 == 0) {
                for (var player : server.getPlayerList().getPlayers()) FabricEngine.refresh(player);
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
            if (!compatible) {
                send(player, Message.of(Message.Op.ERROR, request.request(), 0, 0,
                        Map.of("status", "服务器未安装兼容的 WorldEdit，请联系服主")));
                return;
            }
            FabricEngine.handle(player, request);
        });
    }

    private static void offer(ServerPlayer player, boolean compatible) {
        send(player, compatible ? FabricEngine.offer() : Message.of(Message.Op.OFFER, 0, 0, 0, Map.of()));
    }

    static void send(ServerPlayer player, Message message) {
        if (message != null && ServerPlayNetworking.canSend(player, BridgePayload.TYPE)) {
            ServerPlayNetworking.send(player, new BridgePayload(message.encode()));
        }
    }
}
