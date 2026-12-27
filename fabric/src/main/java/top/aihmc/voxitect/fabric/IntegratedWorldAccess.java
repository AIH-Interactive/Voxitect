// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric;

import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.session.request.Request;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.WorldAccess;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Created on the game thread for a single open editor, bound to that player and dimension. */
public final class IntegratedWorldAccess implements WorldAccess {
    private final Minecraft client;
    private final IntegratedServer server;
    private final UUID playerId;
    private final String dimension;
    private final Edits edits = new Edits();

    public IntegratedWorldAccess(Minecraft client) {
        this.client = client;
        this.server = client.getSingleplayerServer();
        if (server == null || client.player == null || !client.hasSingleplayerServer() || server.isPublished()) {
            throw new IllegalStateException("Voxitect 仅支持未开放联机的单人世界");
        }
        playerId = client.player.getUUID();
        dimension = client.player.level().dimension().identifier().toString();
    }

    @Override
    public Path workspace() {
        var level = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        String id = level + "\n" + dimension + "\n" + playerId;
        var key = UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
        return client.gameDirectory.toPath().resolve("config/voxitect/workspaces").resolve(key.toString());
    }

    @Override
    public boolean isCurrent() {
        return client.hasSingleplayerServer() && client.getSingleplayerServer() == server && !server.isPublished()
                && client.player != null && client.player.getUUID().equals(playerId)
                && client.player.level().dimension().identifier().toString().equals(dimension);
    }

    @Override
    public <T> CompletableFuture<T> submit(Task<T> task) {
        if (!client.isSameThread()) {
            throw new IllegalStateException("请在客户端线程提交编辑请求");
        }
        if (!isCurrent()) {
            return CompletableFuture.failedFuture(new IllegalStateException("当前世界已改变，请重新打开编辑器"));
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        server.execute(() -> Request.runWithRequest(() -> {
            if (result.isCancelled()) {
                return;
            }
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (server.isPublished() || player == null
                        || !dimension.equals(player.level().dimension().identifier().toString())) {
                    throw new IllegalStateException("玩家已离开原单人世界");
                }
                var actor = FabricAdapter.get().fromNativePlayer(player);
                var ctx = new EditContext(actor, dimension, edits);
                Request.request().setWorld(ctx.world());
                Request.request().setSession(com.sk89q.worldedit.WorldEdit.getInstance()
                        .getSessionManager().getIfPresent(actor));
                T value = task.run(ctx);
                client.execute(() -> {
                    if (isCurrent()) {
                        result.complete(value);
                    } else {
                        result.completeExceptionally(new IllegalStateException("当前世界已改变，请重新打开编辑器"));
                    }
                });
            } catch (Exception error) {
                client.execute(() -> result.completeExceptionally(error));
            }
        }));
        return result;
    }
}
