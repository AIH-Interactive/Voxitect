// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.platform;

import com.mojang.brigadier.CommandDispatcher;
import com.sk89q.worldedit.entity.Player;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.service.Endpoint;
import top.aihmc.voxitect.service.Peer;
import top.aihmc.voxitect.service.ToolService;

import java.nio.file.Path;
import java.util.Map;

/** Created only on hosts with WorldEdit. Integrated single-player edits use their own session. */
public abstract class ModEngine {
    private final String platform;
    private final String engine;
    private Endpoint endpoint;
    private ToolService tools;

    protected ModEngine(String platform, String version) {
        this.platform = platform;
        this.engine = "WorldEdit " + version.split("\\+")[0];
    }

    protected abstract Player adapt(ServerPlayer player);

    protected abstract boolean allowed(ServerPlayer player, String node);

    protected abstract void send(ServerPlayer player, Message message);

    public final void start(Path config, MinecraftServer server) {
        tools = new ToolService(server.getWorldPath(LevelResource.ROOT).resolve("voxitect/tools"), id -> {
            if (!server.isSameThread()) throw new IllegalStateException("图层历史只允许在逻辑服线程执行");
            var player = server.getPlayerList().getPlayer(id);
            if (player == null) throw new IllegalStateException("操作人不在线");
            return peer(player);
        });
        endpoint = new Endpoint(config.resolve("voxitect"), tools);
    }

    public final void stop() {
        endpoint = null;
        tools = null;
    }

    public final Message offer() {
        return endpoint == null ? Message.of(Message.Op.OFFER, 0, 0, 0, Map.of()) : endpoint.offer();
    }

    public final void leave(ServerPlayer player) {
        if (endpoint != null) endpoint.leave(player.getUUID());
    }

    public final void refresh(ServerPlayer player) {
        if (endpoint != null && endpoint.active(player.getUUID())) {
            send(player, endpoint.refresh(peer(player)));
        }
    }

    public final void handle(ServerPlayer player, Message request) {
        if (endpoint == null) {
            send(player, Message.of(Message.Op.ERROR, request.request(), 0, 0,
                    Map.of("status", "服务器配置不可用，请检查 Voxitect 的 blueprints.properties")));
        } else if (!player.server.isDedicatedServer() && !player.server.isPublished()) {
            if (request.op() == Message.Op.TOOL && player.connection.connection.isMemoryConnection()) {
                send(player, tools.local(peer(player), request));
            }
        } else {
            send(player, endpoint.request(peer(player), request));
        }
    }

    public final void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("voxitect").requires(this::canReload)
                .then(Commands.literal("reload").requires(this::canReload)
                        .executes(context -> reload(context.getSource()))));
    }

    private boolean canReload(CommandSourceStack source) {
        var player = source.getPlayer();
        if (player != null) return allowed(player, "reload");
        return source.getEntity() == null && source.hasPermission(Commands.LEVEL_OWNERS);
    }

    private int reload(CommandSourceStack source) {
        if (!canReload(source) || endpoint == null) {
            source.sendFailure(Component.literal("无权重载或服务尚未就绪"));
            return 0;
        }
        try {
            String summary = endpoint.reload();
            source.sendSuccess(() -> Component.literal(summary), false);
            return 1;
        } catch (IllegalStateException failed) {
            source.sendFailure(Component.literal("Voxitect 重载失败 · " + failed.getMessage()));
            return 0;
        }
    }

    private Peer peer(ServerPlayer player) {
        var level = player.serverLevel();
        var position = player.blockPosition();
        return new Peer(player.getUUID(), player.connection, level.dimension().location().toString(),
                platform, engine, adapt(player),
                node -> allowed(player, node), p -> {
                    var target = new BlockPos(p.x(), p.y(), p.z());
                    return Math.abs(position.getX() - p.x()) <= 256 && Math.abs(position.getZ() - p.z()) <= 256
                            && level.getChunkSource().hasChunk(p.x() >> 4, p.z() >> 4)
                            && level.mayInteract(player, target);
                }, new Peer.Jobs(level.getServer(), net.minecraft.Util.ioPool(), null,
                        result -> send(player, result)));
    }
}
