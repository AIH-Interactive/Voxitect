// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.entity.Entity;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.biome.BiomeType;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.MaxChangedBlocksException;
import com.sk89q.worldedit.extension.platform.Actor;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockState;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Conflicts;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.Samples;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The server retains the full read set. Clients receive only sampled state names and an edit count. */
final class Draft {
    private static final long LIFETIME = 120_000_000_000L;
    final String tool;
    final Set<String> permissions;
    final Map<Cell, BaseBlock> before = new LinkedHashMap<>();
    final Map<Cell, BaseBlock> after = new LinkedHashMap<>();
    private final Map<Cell, BiomeType> originalBiomes = new LinkedHashMap<>();
    private final Map<Cell, BiomeType> biomes = new LinkedHashMap<>();
    private final List<PasteProjection.Spawn> spawns = new ArrayList<>();
    private record Removal(Entity entity, Location location) {}
    private final List<Removal> removals = new ArrayList<>();
    String detail = "";
    final Conflicts.Counter skipped = new Conflicts.Counter();
    private Conflicts.Scan<Cell, BaseBlock> scan;
    private Conflicts visible;
    int masked;
    Runnable validateSource;
    ClipboardHolder copyAfterWrite;
    private final Mask mask;
    private final long created = System.nanoTime();
    private final int limit;
    private byte[] samples;
    private Map<Cell, BaseBlock> underlay = Map.of();

    Draft(Engine engine, String tool, Set<String> permissions) {
        this.tool = tool;
        this.permissions = new java.util.LinkedHashSet<>(permissions);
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
                long changes = maxChanges(limits);
                if (changes >= 0) limit = Math.min(limit, changes);
            } catch (ReflectiveOperationException incompatible) {
                throw new IllegalStateException("无法核对当前 FAWE 的操作限制", incompatible);
            }
        } else if (LocalSession.MAX_HISTORY_SIZE <= 0) {
            throw new IllegalStateException("WorldEdit 未开启操作历史");
        }
        return (int) Math.min(Selection.MAX_CELLS, limit);
    }

    static long maxChanges(Object limits) throws ReflectiveOperationException {
        // FAWE 2.9 and 2.11 expose a long. Newer builds expose an AtomicLong.
        Object value = limits.getClass().getField("MAX_CHANGES").get(limits);
        if (value instanceof Number number) return number.longValue();
        throw new IllegalStateException("无法核对当前 FAWE 的方块修改上限");
    }

    static Draft fill(Engine engine, Session session, Message request) {
        String action = request.require("tool");
        if (!action.equals("region.set") && !action.equals("region.replace")) {
            throw new IllegalArgumentException("不支持此编辑操作");
        }
        session.require(action);
        var selection = session.requireSelection();
        var target = BlockFilter.pattern(engine, request.require("block"));
        boolean replace = action.equals("region.replace");
        if (replace && request.require("from").isBlank()) throw new IllegalArgumentException("请选择替换来源");
        var filter = BlockFilter.matches(engine, replace ? request.require("from") : "");
        boolean preserve = replace && Boolean.parseBoolean(request.get("preserve", "false"));
        var draft = new Draft(engine, action, Set.of(action));
        var mask = BlockFilter.compile(engine, request, p -> draft.read(engine, Engine.cell(p)));
        selection.visit(point -> {
            var old = draft.read(engine, point);
            var vector = Engine.vector(point);
            if (filter.test(old) && mask.test(vector)) {
                var value = target.applyBlock(vector).toImmutableState();
                draft.put(engine, point, preserve ? BlockPlan.preserve(old, value) : value);
            }
        });
        return draft;
    }

    int size() {
        return after.size() + biomes.size() + spawns.size() + removals.size();
    }

    void observeBiome(Engine engine, BlockVector3 p) {
        var cell = Engine.cell(p);
        read(engine, cell);
        originalBiomes.computeIfAbsent(cell, ignored -> engine.peer.actor().getWorld().getBiome(p));
    }

    void biome(Engine engine, BlockVector3 p, BiomeType type) {
        observeBiome(engine, p);
        var cell = Engine.cell(p);
        if (type.equals(originalBiomes.get(cell))) return;
        BiomeCell.allMatch(BiomeCell.origin(p), at -> {
            var point = Engine.cell(at);
            read(engine, point);
            if (!allows(point)) throw new IllegalArgumentException("群系单元受遮罩保护");
            return true;
        });
        biomes.put(cell, type);
        checkSize();
    }

    void spawn(Engine engine, PasteProjection.Spawn entity) {
        var point = Engine.cell(entity.position().toBlockPoint());
        read(engine, point);
        if (!allows(point)) throw new IllegalArgumentException("实体落点受遮罩保护");
        spawns.add(entity);
        checkSize();
    }

    void remove(Engine engine, Entity entity) {
        var point = Engine.cell(entity.getLocation().toVector().toBlockPoint());
        read(engine, point);
        if (!allows(point)) throw new IllegalArgumentException("源实体受遮罩保护");
        removals.add(new Removal(entity, entity.getLocation()));
        checkSize();
    }

    private void checkSize() {
        if (size() > limit) throw new IllegalArgumentException("超过引擎本次修改上限 " + limit + " 格");
    }

    void underlay(Map<Cell, BaseBlock> previous) {
        underlay = previous;
    }

    void merge(Draft step) {
        if (mask != step.mask) throw new IllegalArgumentException("遮罩已变化，请重新绘制");
        step.before.forEach(before::putIfAbsent);
        if (before.size() > Selection.MAX_CELLS) throw new IllegalArgumentException("累计读取范围过大");
        step.after.forEach((p, block) -> {
            if (BlockValues.same(before.get(p), block)) after.remove(p);
            else after.put(p, block);
        });
        if (after.size() > limit) throw new IllegalArgumentException("累计笔迹超过引擎上限");
    }

    BaseBlock read(Engine engine, Cell point) {
        return before.computeIfAbsent(point, p -> {
            if (before.size() >= Selection.MAX_CELLS) throw new IllegalArgumentException("操作读取范围过大");
            engine.peer.check(p);
            var layer = underlay.get(p);
            if (layer != null) return layer;
            return engine.peer.actor().getWorld().getFullBlock(Engine.vector(p));
        });
    }

    boolean allows(Cell point) {
        return mask == null || mask.test(Engine.vector(point));
    }

    void put(Engine engine, Cell point, BlockState state) {
        put(engine, point, state.toBaseBlock());
    }

    void put(Engine engine, Cell point, BaseBlock block) {
        var old = read(engine, point);
        if (BlockValues.same(old, block)) {
            after.remove(point);
        } else {
            if (!allows(point)) return;
            after.put(point, block);
            checkSize();
        }
        samples = null;
    }

    byte[] samples() {
        if (samples == null) {
            var blocks = new LinkedHashMap<Cell, String>();
            after.forEach((cell, block) -> blocks.put(cell, block.toImmutableState().getAsString()));
            biomes.keySet().forEach(p -> blocks.putIfAbsent(p, before.get(p).toImmutableState().getAsString()));
            samples = Samples.encode(blocks);
        }
        return samples;
    }

    String report() {
        if (!tool.equals("history.reverse")) return detail;
        return " · 冲突跳过 " + skipped.snapshot().total() + " 格 · 遮罩跳过 " + masked + " 格";
    }

    Conflicts markers() {
        return visible == null ? skipped.snapshot() : visible;
    }

    Conflicts review(Engine engine, Session session) {
        engine.requireCurrentWorld();
        permissions.forEach(session::require);
        if (System.nanoTime() - created > LIFETIME) throw new IllegalStateException("预览已过期，请重新预览");
        if (engine.local.getMask() != mask) throw new IllegalStateException("WorldEdit 遮罩已变更");
        if (scan == null) scan = new Conflicts.Scan<>(before, skipped.snapshot());
        var world = engine.peer.actor().getWorld();
        var next = scan.next((point, original) -> {
            engine.peer.check(point);
            if (tool.equals("history.reverse") && !after.containsKey(point)) return null;
            return BlockValues.same(world.getFullBlock(Engine.vector(point)), original) ? null : point;
        });
        if (next == null || next.equals(markers())) return null;
        next.points().forEach(engine.peer::check);
        visible = next;
        return next;
    }

    private Conflicts validate(Engine engine, Session session) {
        permissions.forEach(session::require);
        if (validateSource != null) validateSource.run();
        if (System.nanoTime() - created > LIFETIME) throw new IllegalStateException("预览已过期，请重新预览");
        if (size() > checkLimits(engine)) throw new IllegalStateException("修改上限已变更");
        if (engine.local.getMask() != mask) throw new IllegalStateException("WorldEdit 遮罩已变更");
        for (var entry : originalBiomes.entrySet()) {
            var p = Engine.vector(entry.getKey());
            if (!entry.getValue().equals(engine.peer.actor().getWorld().getBiome(p))) {
                throw new IllegalStateException("群系已发生变化，请重新预览");
            }
        }
        for (var p : biomes.keySet()) {
            if (!BiomeCell.allMatch(BiomeCell.origin(Engine.vector(p)), at -> allows(Engine.cell(at)))) {
                throw new IllegalStateException("群系单元遮罩已变化");
            }
        }
        for (var removal : removals) {
            if (removal.entity().getState() == null || !removal.entity().getLocation().toVector().equals(removal.location().toVector())
                    || !allows(Engine.cell(removal.location().toVector().toBlockPoint()))) {
                throw new IllegalStateException("源实体或遮罩已改变，请重新预览");
            }
        }
        for (var spawn : spawns) {
            if (!allows(Engine.cell(spawn.position().toBlockPoint()))) throw new IllegalStateException("实体遮罩已变化");
        }
        var changed = new Conflicts.Counter();
        for (var entry : before.entrySet()) {
            var point = entry.getKey();
            engine.peer.check(point);
            var vector = Engine.vector(point);
            if (tool.equals("history.reverse") && !after.containsKey(point)) continue;
            if (!BlockValues.same(engine.peer.actor().getWorld().getFullBlock(vector), entry.getValue())) {
                if (tool.equals("history.reverse")) {
                    after.remove(point);
                    skipped.add(point);
                    continue;
                }
                changed.add(point);
                continue;
            }
            if (after.containsKey(point) && !allows(point)) {
                if (tool.equals("history.reverse")) {
                    after.remove(point);
                    masked++;
                    continue;
                }
                throw new IllegalStateException("遮罩已变化，请重新预览");
            }
        }
        return changed.snapshot();
    }

    Message confirm(Engine engine, Session session) {
        var changed = validate(engine, session);
        if (changed.total() != 0) {
            return session.state(Op.ERROR, "方块已变化 · " + changed.total() + " 格，请重新预览", changed);
        }
        if (size() == 0) return session.state(Op.RESULT, "没有需要修改的方块" + report());
        var queue = engine.peer.jobs().fastEdit();
        if (queue != null) session.host.checkCapacity();
        engine.prepareHistory();
        var edit = engine.local.createEditSession(engine.peer.actor());
        if (edit.getChangeSet() == null) {
            edit.close();
            throw new IllegalStateException("当前引擎无法登记撤销记录");
        }
        if (queue == null) {
            WriteResult result;
            try {
                result = write(edit);
            } finally {
                remember(engine, edit);
            }
            return complete(engine, session, edit, result);
        }
        try {
            return session.host.submit(engine.peer, session, before.keySet(), queue, () -> write(edit), (result, error) -> {
                remember(engine, edit);
                if (error != null) {
                    System.getLogger("Voxitect").log(System.Logger.Level.ERROR, "FAWE edit failed", error);
                    return session.state(Op.ERROR, "FAWE 写入中断，请检查世界与历史");
                }
                return complete(engine, session, edit, result);
            }, "FAWE 正在执行 · " + after.size() + " 格");
        } catch (IllegalStateException rejected) {
            edit.close();
            throw rejected;
        }
    }

    private record WriteResult(List<Reversals.Change> changes, int extras, String reason) {}

    private WriteResult write(EditSession edit) {
        var changes = new ArrayList<Reversals.Change>();
        String reason = "";
        int extras = 0;
        try (edit) {
            for (var entry : after.entrySet()) {
                var point = entry.getKey();
                var vector = Engine.vector(point);
                var old = before.get(point);
                if (tool.equals("history.reverse") && !BlockValues.same(edit.getFullBlock(vector), old)) {
                    skipped.add(point);
                    continue;
                }
                if (edit.setBlock(vector, entry.getValue())) {
                    changes.add(new Reversals.Change(point, old, entry.getValue()));
                }
            }
            for (var entry : biomes.entrySet()) {
                if (edit.setBiome(Engine.vector(entry.getKey()), entry.getValue())) extras++;
            }
            for (var spawn : spawns) {
                if (edit.createEntity(new Location(edit, spawn.position(), spawn.direction()), spawn.state()) == null) {
                    throw new IllegalStateException("实体写入失败");
                }
                extras++;
            }
        } catch (MaxChangedBlocksException reached) {
            reason = " · 已达到引擎上限";
        }
        return new WriteResult(changes, extras, reason);
    }

    private static void remember(Engine engine, EditSession edit) {
        try {
            if (edit.size() > 0) engine.local.remember(edit);
        } finally {
            if (edit.getBlockBag() != null) edit.getBlockBag().flushChanges();
        }
    }

    private Message complete(Engine engine, Session session, EditSession edit, WriteResult result) {
        int written = result.changes().size() + result.extras();
        if (written == size() - removals.size() && result.reason().isEmpty()) {
            for (var removal : removals) {
                if (removal.entity().getLocation().toVector().equals(removal.location().toVector())
                        && removal.entity().remove()) written++;
            }
        }
        if (biomes.isEmpty() && spawns.isEmpty() && removals.isEmpty()) {
            session.history.saved.add(session, this, edit, result.changes(), engine.peer.jobs().fastEdit() != null);
        }
        if (copyAfterWrite != null && written > 0) engine.local.setClipboard(copyAfterWrite);
        String reason = result.reason();
        if (written != size() && reason.isEmpty()) reason = " · 其余方块未通过引擎检查";
        return session.state(Op.RESULT, "已写入 " + written + " / " + size() + " 格" + reason + report());
    }
}
