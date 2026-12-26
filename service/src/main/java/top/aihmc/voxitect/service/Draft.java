package top.aihmc.voxitect.service;

import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.MaxChangedBlocksException;
import com.sk89q.worldedit.extension.platform.Actor;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockState;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Samples;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** The server retains the full read set. Clients receive only sampled state names and an edit count. */
final class Draft {
    private static final long LIFETIME = 120_000_000_000L;
    final String tool;
    final Set<String> permissions;
    final Map<Cell, BaseBlock> before = new LinkedHashMap<>();
    final Map<Cell, BaseBlock> after = new LinkedHashMap<>();
    private final Mask mask;
    private final long created = System.nanoTime();
    private final int limit;
    private byte[] samples;

    Draft(Engine engine, String tool, Set<String> permissions) {
        this.tool = tool;
        this.permissions = Set.copyOf(permissions);
        mask = engine.local.getMask();
        limit = checkLimits(engine);
    }

    private static int checkLimits(Engine engine) {
        long limit = engine.local.getBlockChangeLimit();
        if (limit < 0) limit = Selection.MAX_CELLS;
        if (engine.peer.engine().startsWith("FastAsyncWorldEdit ")) {
            try {
                Object limits = Actor.class.getMethod("getLimit").invoke(engine.peer.actor());
                if (limits.getClass().getField("MAX_HISTORY").getInt(limits) == 0 || engine.local.hasFastMode()) {
                    throw new IllegalStateException("FAWE 未启用历史，请先启用并关闭快速模式");
                }
                long changes = limits.getClass().getField("MAX_CHANGES").getLong(limits);
                if (changes >= 0) limit = Math.min(limit, changes);
            } catch (ReflectiveOperationException incompatible) {
                throw new IllegalStateException("无法核对当前 FAWE 的操作限制", incompatible);
            }
        } else if (LocalSession.MAX_HISTORY_SIZE <= 0) {
            throw new IllegalStateException("WorldEdit 未开启操作历史");
        }
        return (int) Math.min(Selection.MAX_CELLS, limit);
    }

    static Draft fill(Engine engine, Session session, Message request) {
        String action = request.require("tool");
        if (!action.equals("region.set") && !action.equals("region.replace")) {
            throw new IllegalArgumentException("不支持此编辑操作");
        }
        session.require(action);
        var selection = session.requireSelection();
        var target = engine.parse(request.require("block"));
        var filter = action.equals("region.replace") ? engine.parse(request.require("from")) : null;
        boolean exact = request.get("from", "").contains("[");
        var draft = new Draft(engine, action, Set.of(action));
        selection.visit(point -> {
            var old = draft.read(engine, point);
            if (filter == null || (exact ? old.toImmutableState().equals(filter)
                    : old.getBlockType().equals(filter.getBlockType()))) {
                draft.put(engine, point, target);
            }
        });
        return draft;
    }

    BaseBlock read(Engine engine, Cell point) {
        return before.computeIfAbsent(point, p -> {
            if (before.size() >= Selection.MAX_CELLS) throw new IllegalArgumentException("操作读取范围过大");
            engine.peer.check(p);
            return engine.peer.actor().getWorld().getFullBlock(Engine.vector(p));
        });
    }

    void put(Engine engine, Cell point, BlockState state) {
        put(engine, point, state.toBaseBlock());
    }

    void put(Engine engine, Cell point, BaseBlock block) {
        var old = read(engine, point);
        if (old.equals(block)) {
            after.remove(point);
        } else {
            if (mask != null && !mask.test(Engine.vector(point))) return;
            after.put(point, block);
            if (after.size() > limit) throw new IllegalArgumentException("超过引擎本次修改上限 " + limit + " 格");
        }
        samples = null;
    }

    byte[] samples() {
        if (samples == null) {
            var blocks = new LinkedHashMap<Cell, String>();
            after.forEach((cell, block) -> blocks.put(cell, block.toImmutableState().getAsString()));
            samples = Samples.encode(blocks);
        }
        return samples;
    }

    private void validate(Engine engine, Session session) {
        permissions.forEach(session::require);
        if (System.nanoTime() - created > LIFETIME) throw new IllegalStateException("预览已过期，请重新预览");
        if (after.size() > checkLimits(engine)) throw new IllegalStateException("修改上限已变更");
        if (engine.local.getMask() != mask) throw new IllegalStateException("WorldEdit 遮罩已变更");
        for (var entry : before.entrySet()) {
            var point = entry.getKey();
            engine.peer.check(point);
            var vector = Engine.vector(point);
            if (!engine.peer.actor().getWorld().getFullBlock(vector).equals(entry.getValue())) {
                throw new IllegalStateException("方块已变化 · " + point + "，请重新预览");
            }
            if (after.containsKey(point) && mask != null && !mask.test(vector)) {
                throw new IllegalStateException("遮罩已变化，请重新预览");
            }
        }
    }

    String confirm(Engine engine, Session session) {
        validate(engine, session);
        if (after.isEmpty()) return "没有需要修改的方块";
        var edit = engine.local.createEditSession(engine.peer.actor());
        var bag = edit.getBlockBag();
        int written = 0;
        String reason = "";
        try (edit) {
            if (edit.getChangeSet() == null) throw new IllegalStateException("当前引擎无法登记撤销记录");
            for (var entry : after.entrySet()) {
                if (edit.setBlock(Engine.vector(entry.getKey()), entry.getValue())) written++;
            }
        } catch (MaxChangedBlocksException reached) {
            reason = " · 已达到引擎上限";
        } finally {
            try {
                if (edit.size() > 0) engine.local.remember(edit);
            } finally {
                if (bag != null) bag.flushChanges();
            }
        }
        if (written != after.size() && reason.isEmpty()) reason = " · 其余方块未通过引擎检查";
        return "已写入 " + written + " / " + after.size() + " 格" + reason;
    }
}
