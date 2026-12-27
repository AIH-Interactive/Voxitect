// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.extension.input.InputParseException;
import com.sk89q.worldedit.extension.input.ParserContext;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.request.Request;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockType;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

/** The common WorldEdit API of the two engines. Entered on the server thread. */
final class Engine {
    private static final Method REQUEST_SCOPE = requestScope();
    private static final Pattern BLOCK = Pattern.compile(
            "[a-z0-9_.-]+:[a-z0-9_./-]+(?:\\[[a-z0-9_]+=[a-z0-9_-]+(?:,[a-z0-9_]+=[a-z0-9_-]+)*\\])?");
    final Peer peer;
    final LocalSession local;

    private Engine(Peer peer) {
        this.peer = peer;
        local = WorldEdit.getInstance().getSessionManager().get(peer.actor());
        Request.request().setWorld(peer.actor().getWorld());
        Request.request().setSession(local);
    }

    void syncSelection() {
        // Some WE versions dispatch a shape packet even when no CUI was negotiated.
        if (local.hasCUISupport() || local.shouldUseServerCUI()) {
            local.dispatchCUISelection(peer.actor());
        }
    }

    private static Method requestScope() {
        try {
            return Request.class.getMethod("runWithRequest", Runnable.class);
        } catch (NoSuchMethodException legacy) {
            return null;
        }
    }

    static Message run(Peer peer, Function<Engine, Message> operation) {
        // WE 7.4 uses a scoped value. Older WE and FAWE keep a thread-local request.
        if (REQUEST_SCOPE == null) {
            try {
                return operation.apply(new Engine(peer));
            } finally {
                Request.reset();
            }
        }
        var result = new Message[1];
        try {
            REQUEST_SCOPE.invoke(null, (Runnable) () -> result[0] = operation.apply(new Engine(peer)));
        } catch (IllegalAccessException denied) {
            throw new IllegalStateException("无法进入 WorldEdit 操作上下文", denied);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException problem) throw problem;
            if (failure.getCause() instanceof Error error) throw error;
            throw new IllegalStateException("WorldEdit 操作失败", failure.getCause());
        }
        return result[0];
    }

    void requireCurrentWorld() {
        if (local.hasWorldOverride() && !peer.actor().getWorld().equals(local.getWorldOverride())) {
            throw new IllegalStateException("请先取消 WorldEdit 的跨世界覆盖");
        }
    }

    static BlockVector3 vector(Cell p) {
        return BlockVector3.at(p.x(), p.y(), p.z());
    }

    static Cell cell(BlockVector3 v) {
        return new Cell(v.getX(), v.getY(), v.getZ());
    }

    static List<String> materials() {
        return BlockType.REGISTRY.keySet().stream()
                .filter(id -> id.length() <= 160 && BLOCK.matcher(id).matches()).sorted().toList();
    }

    BlockState parse(String raw) {
        if (raw.length() > 256) throw new IllegalArgumentException("方块名称过长");
        String name = raw.strip().toLowerCase(Locale.ROOT);
        String id = name.contains(":") ? name : "minecraft:" + name;
        if (!BLOCK.matcher(id).matches()) throw new IllegalArgumentException("仅支持方块 ID 和状态属性");
        var context = new ParserContext();
        context.setActor(peer.actor());
        context.setWorld(peer.actor().getWorld());
        context.setSession(local);
        context.setRestricted(true);
        context.setTryLegacy(false);
        try {
            var state = WorldEdit.getInstance().getBlockFactory().parseFromInput(id, context).toImmutableState();
            String type = id.split("\\[", 2)[0];
            if (!type.equals(state.getBlockType().getId())) throw new IllegalArgumentException("服务端方块 ID 不匹配");
            return state;
        } catch (InputParseException denied) {
            throw new IllegalArgumentException("服务器不支持或禁止此方块 · " + id, denied);
        }
    }

    void prepareHistory() {
        if (peer.jobs().fastEdit() == null) return;
        // FAWE first scans the world's disk history on demand. Do so before the edit creates its own
        // history file, otherwise the first remember() can include both its disk index and live change set.
        try {
            LocalSession.class.getMethod("loadSessionHistoryFromDisk", UUID.class, World.class)
                    .invoke(local, peer.id(), peer.actor().getWorld());
        } catch (ReflectiveOperationException unavailable) {
            throw new IllegalStateException("无法加载 FAWE 本世界历史", unavailable);
        }
    }

    String history(boolean redo) {
        var bag = local.getBlockBag(peer.actor());
        try {
            var edit = redo ? local.redo(bag, peer.actor()) : local.undo(bag, peer.actor());
            if (edit == null) return redo ? "没有可重做的操作" : "没有可撤销的操作";
            return redo ? "已重做一次 WorldEdit 操作" : "已撤销一次 WorldEdit 操作";
        } finally {
            if (bag != null) bag.flushChanges();
        }
    }
}
