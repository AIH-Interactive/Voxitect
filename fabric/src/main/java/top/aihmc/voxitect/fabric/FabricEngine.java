package top.aihmc.voxitect.fabric;

import com.sk89q.worldedit.fabric.FabricAdapter;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.service.Access;
import top.aihmc.voxitect.service.Endpoint;
import top.aihmc.voxitect.service.Peer;

import java.util.HashMap;
import java.util.Map;

/** Only linked after the loader has confirmed a compatible WorldEdit. */
final class FabricEngine {
    private static final String VERSION = FabricLoader.getInstance().getModContainer("worldedit").orElseThrow()
            .getMetadata().getVersion().getFriendlyString();
    private static final Map<String, PermissionNode<Boolean>> NODES = new HashMap<>();
    private static Endpoint endpoint;

    private FabricEngine() {}

    static java.nio.file.Path blueprintRoot() {
        var we = com.sk89q.worldedit.WorldEdit.getInstance();
        return we.getWorkingDirectoryPath(we.getConfiguration().saveDir);
    }

    static void start() {
        try {
            endpoint = new Endpoint(FabricLoader.getInstance().getConfigDir().resolve("voxitect"));
        } catch (IllegalStateException unavailable) {
            endpoint = null;
            System.getLogger("Voxitect").log(System.Logger.Level.ERROR, "Remote editing unavailable", unavailable);
        }
    }

    static void stop() {
        endpoint = null;
    }

    static Message offer() {
        return endpoint == null ? Message.of(Message.Op.OFFER, 0, 0, 0, Map.of()) : endpoint.offer();
    }

    static void leave(ServerPlayer player) {
        if (endpoint != null) endpoint.leave(player.getUUID());
    }

    static void refresh(ServerPlayer player) {
        if (endpoint != null && endpoint.active(player.getUUID())) {
            FabricHost.send(player, endpoint.refresh(peer(player)));
        }
    }

    static void handle(ServerPlayer player, Message request) {
        if (endpoint == null) {
            FabricHost.send(player, Message.of(Message.Op.ERROR, request.request(), 0, 0,
                    Map.of("status", "服务器配置不可用，请检查 Voxitect 的 blueprints.properties")));
        } else {
            FabricHost.send(player, endpoint.request(peer(player), request));
        }
    }

    private static Peer peer(ServerPlayer player) {
        var level = player.level();
        var position = player.blockPosition();
        return new Peer(player.getUUID(), player.connection, player.level().dimension().identifier().toString(),
                "Fabric", "WorldEdit " + VERSION.split("\\+")[0], FabricAdapter.get().fromNativePlayer(player), node -> {
                    Boolean granted = player.checkPermission(NODES.computeIfAbsent(node,
                            path -> PermissionNode.of("voxitect", path)));
                    if (granted != null) return granted;
                    return Access.PUBLIC.contains(node)
                            || player.level().getServer().getPlayerList().isOp(player.nameAndId());
                }, p -> {
                    var target = new BlockPos(p.x(), p.y(), p.z());
                    return Math.abs(position.getX() - p.x()) <= 256 && Math.abs(position.getZ() - p.z()) <= 256
                            && level.getChunkSource().hasChunk(p.x() >> 4, p.z() >> 4)
                            && level.mayInteract(player, target);
                }, new Peer.Jobs(level.getServer(), net.minecraft.util.Util.ioPool(), null,
                        result -> FabricHost.send(player, result)));
    }
}
