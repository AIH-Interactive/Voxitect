// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.MaxChangedBlocksException;
import com.sk89q.worldedit.history.UndoContext;
import com.sk89q.worldedit.history.change.Change;
import com.sk89q.worldedit.world.block.BaseBlock;
import top.aihmc.voxitect.api.tool.ToolContext;
import top.aihmc.voxitect.api.tool.ToolObject;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSpec;
import top.aihmc.voxitect.protocol.Cell;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** The sole change in one WorldEdit history entry. Never remember the inner block write separately. */
final class ToolChange implements Change {
    private final ToolLayer layer;
    private final String id;
    private final String key;
    private final String dimension;
    private final UUID author;
    private final ToolSpec.Mode mode;
    private final Function<UUID, Peer> players;
    private final List<ToolObject.BlockEdit> blocks;
    private ToolLayer.Delta delta;
    private boolean applied;

    ToolChange(ToolLayer layer, ToolLayer.Delta delta, String id, String key, Peer peer, ToolSpec.Mode mode,
               Function<UUID, Peer> players, List<ToolObject.BlockEdit> blocks) {
        this.layer = layer;
        this.delta = delta;
        this.id = id;
        this.key = key;
        this.dimension = peer.dimension();
        this.author = peer.id();
        this.mode = mode;
        this.players = players;
        this.blocks = List.copyOf(blocks);
    }

    static void checkCursor(Engine engine, boolean redo, String id, String key) {
        var history = HistoryStack.read(engine);
        int index = history.cursor() - (redo ? 0 : 1);
        if (index >= 0 && index < history.entries().length
                && history.entries()[index] instanceof EditSession edit && edit.size() == 1) {
            var changes = edit.getChangeSet().forwardIterator();
            if (changes.hasNext() && changes.next() instanceof ToolChange action && action.id.equals(id)
                    && action.key.equals(key) && action.author.equals(engine.peer.id())) {
                action.preflight(engine, redo);
                return;
            }
        }
        throw new IllegalStateException("相邻历史不属于当前对象，请在共享历史中核对操作顺序");
    }

    void commit(Engine engine) {
        var plan = prepare(engine, false);
        try (var entry = engine.local.createEditSession(engine.peer.actor())) {
            if (entry.getChangeSet() == null || !entry.getChangeSet().isRecordingChanges()) {
                throw new IllegalStateException("WorldEdit 未启用历史记录");
            }
            entry.getChangeSet().add(this);
            if (entry.size() != 1) throw new IllegalStateException("无法登记组合历史");
            apply(engine, plan, delta);
            applied = true;
            engine.local.remember(entry);
        }
    }

    private Draft prepare(Engine engine, boolean backwards) {
        var plan = new Draft(engine, id, Set.of());
        for (var block : blocks) {
            var p = block.point();
            var cell = new Cell(p.x(), p.y(), p.z());
            if (plan.before.containsKey(cell)) throw new IllegalArgumentException("同一操作重复写入 " + cell);
            var expected = engine.parse(backwards ? block.replacement() : block.expected());
            var target = engine.parse(backwards ? block.expected() : block.replacement());
            if (target.getBlockType().getMaterial().hasContainer() || expected.getBlockType().getMaterial().hasContainer()) {
                throw new IllegalArgumentException("扩展操作不支持容器");
            }
            if (!BlockValues.same(plan.read(engine, cell), expected.toBaseBlock())) {
                throw new IllegalStateException("方块冲突 " + cell + "，期望 " + expected.getAsString());
            }
            plan.put(engine, cell, target);
            if (!plan.after.containsKey(cell)) throw new IllegalStateException("遮罩拒绝或没有变化 " + cell);
        }
        return plan;
    }

    private static void write(Engine engine, Map<Cell, BaseBlock> values) {
        if (values.isEmpty()) return;
        var edit = engine.local.createEditSession(engine.peer.actor());
        try (edit) {
            for (var change : values.entrySet()) {
                if (!edit.setBlock(Engine.vector(change.getKey()), change.getValue())) {
                    throw new IllegalStateException("引擎拒绝写入 " + change.getKey());
                }
            }
        } catch (MaxChangedBlocksException limit) {
            throw new IllegalStateException("超过引擎修改上限", limit);
        } finally {
            if (edit.getBlockBag() != null) edit.getBlockBag().flushChanges();
        }
        var world = engine.peer.actor().getWorld();
        for (var item : values.entrySet()) {
            if (!BlockValues.same(world.getFullBlock(Engine.vector(item.getKey())), item.getValue())) {
                throw new IllegalStateException("写入回读不一致 " + item.getKey());
            }
        }
    }

    private void apply(Engine engine, Draft plan, ToolLayer.Delta transition) {
        try {
            write(engine, plan.after);
            layer.publish(transition);
        } catch (RuntimeException failure) {
            // Restore only the prefix that still matches our write. Never overwrite a conflicting third state.
            var restore = new LinkedHashMap<Cell, BaseBlock>();
            var world = engine.peer.actor().getWorld();
            plan.after.forEach((cell, block) -> {
                if (BlockValues.same(world.getFullBlock(Engine.vector(cell)), block)) {
                    restore.put(cell, plan.before.get(cell));
                }
            });
            try {
                write(engine, restore);
            } catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
                System.getLogger("Voxitect").log(System.Logger.Level.ERROR, "Tool rollback failed " + id, failure);
                throw new IllegalStateException("方块恢复不完整，请核查 " + id + "/" + key, failure);
            }
            throw failure;
        }
    }

    private Draft preflight(Engine engine, boolean redo) {
        var peer = engine.peer;
        ToolService.requireEditor(peer);
        if (!dimension.equals(peer.dimension()) || applied == redo) throw new IllegalStateException("历史状态或维度已变化");
        engine.requireCurrentWorld();
        var grants = Access.grants(peer.actor()::hasPermission, peer.permission());
        ToolLayer.authorize(grants, redo ? "redo" : "undo", !blocks.isEmpty());
        ToolRegistry.HOST.require(id, new ToolContext(mode, grants));
        layer.inverse(delta);
        return prepare(engine, !redo);
    }

    private void restore(boolean redo) {
        var peer = players.apply(author);
        Engine.run(peer, engine -> {
            var plan = preflight(engine, redo);
            var next = layer.inverse(delta);
            apply(engine, plan, next);
            delta = next;
            applied = redo;
            return null;
        });
    }

    @Override public void undo(UndoContext context) { restore(false); }
    @Override public void redo(UndoContext context) { restore(true); }
}
