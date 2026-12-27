// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.history.change.BlockChange;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import top.aihmc.voxitect.protocol.Conflicts;
import top.aihmc.voxitect.service.BlockValues;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** One server-side view of the shared WorldEdit stack. A row is valid only in the snapshot that produced it. */
public final class HistoryBook {
    public record Row(int index, String name, String world, int changes, boolean currentWorld, String marker) {}
    public record Timeline(long version, List<Row> rows, int cursor) {}
    public record Position(Timeline timeline, Edits.Result result) {}

    // WorldEdit uses a LinkedList or an ArrayDeque depending on the release. Read an immutable snapshot.
    private record Reader(VarHandle entries, VarHandle pointer) {
        static Reader open() {
            try {
                var lookup = MethodHandles.privateLookupIn(LocalSession.class, MethodHandles.lookup());
                var history = LocalSession.class.getDeclaredField("history");
                if (!Collection.class.isAssignableFrom(history.getType())) {
                    throw new NoSuchFieldException("Unsupported WorldEdit history storage");
                }
                return new Reader(lookup.unreflectVarHandle(history),
                        lookup.findVarHandle(LocalSession.class, "historyPointer", int.class));
            } catch (ReflectiveOperationException inaccessible) {
                throw new IllegalStateException("此版 WorldEdit 无法读取历史列表，仍可使用单步撤销和重做", inaccessible);
            }
        }

        @SuppressWarnings("unchecked")
        List<EditSession> copy(LocalSession session) {
            return List.copyOf((Collection<EditSession>) entries.get(session));
        }

        int cursor(LocalSession session) {
            return (int) pointer.get(session);
        }
    }

    // Labels follow a live entry across editor windows, and expire with the WorldEdit stack.
    private static final Map<EditSession, String> NAMES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EditSession, String> MARKERS = Collections.synchronizedMap(new WeakHashMap<>());
    private Reader reader;
    private LocalSession owner;
    private List<EditSession> entries = List.of();
    private long version;
    private int cursor;

    void label(EditSession edit, String name) {
        NAMES.put(edit, name);
    }

    public Timeline read(EditContext ctx) {
        if (reader == null) {
            reader = Reader.open();
        }
        var session = ctx.session();
        var snapshot = reader.copy(session);
        int index = reader.cursor(session);
        if (index < 0 || index > snapshot.size()) {
            throw new IllegalStateException("历史位置无效，请刷新");
        }
        owner = session;
        entries = snapshot;
        cursor = index;
        var rows = new ArrayList<Row>();
        for (int i = 0; i < entries.size(); i++) {
            var edit = entries.get(i);
            var world = edit.getWorld();
            rows.add(new Row(i, NAMES.getOrDefault(edit, "WorldEdit 操作"),
                    world == null ? "未知世界" : world.getName(), edit.size(), ctx.world().equals(world),
                    MARKERS.getOrDefault(edit, "")));
        }
        return new Timeline(++version, List.copyOf(rows), cursor);
    }

    private void validate(EditContext ctx, long expected) {
        if (reader == null || version != expected || owner != ctx.session() || reader.cursor(owner) != cursor
                || !reader.copy(owner).equals(entries)) {
            throw new IllegalStateException("共享历史已改变，请刷新后重新选择");
        }
    }

    private EditSession item(EditContext ctx, int index) {
        if (index < 0 || index >= entries.size()) {
            throw new IllegalArgumentException("请选择历史记录");
        }
        var edit = entries.get(index);
        if (!ctx.world().equals(edit.getWorld())) {
            throw new IllegalArgumentException("不能跨维度定位历史");
        }
        return edit;
    }

    public Timeline mark(EditContext ctx, long expected, int index, String name) {
        validate(ctx, expected);
        var edit = item(ctx, index);
        if (name.isBlank()) {
            MARKERS.remove(edit);
        } else {
            if (name.length() > 80) {
                throw new IllegalArgumentException("里程碑名称至多 80 个字符");
            }
            MARKERS.put(edit, name.strip());
        }
        return read(ctx);
    }

    public Position seek(EditContext ctx, long expected, int target) {
        validate(ctx, expected);
        if (target < 0 || target > entries.size() || target == cursor) {
            throw new IllegalArgumentException("请选择不同的有效历史位置");
        }
        for (int i = Math.min(cursor, target); i < Math.max(cursor, target); i++) {
            item(ctx, i);
        }
        boolean redo = target > cursor;
        int distance = Math.abs(target - cursor);
        int completed = 0;
        int changes = 0;
        for (int i = 0; i < distance; i++) {
            var step = ctx.edits().history(ctx, redo);
            int now = reader.cursor(owner);
            changes = Math.addExact(changes, step.changes());
            if (now != cursor + (redo ? 1 : -1) || !reader.copy(owner).equals(entries)) {
                break;
            }
            cursor = now;
            completed++;
        }
        var updated = read(ctx);
        boolean partial = completed != distance || updated.cursor != target;
        String message = (redo ? "重做" : "撤销") + " " + completed + "/" + distance + " 步，共 " + changes + " 条变化"
                + (partial ? " · 共享历史已改变，定位中止" : "");
        return new Position(updated, new Edits.Result("历史定位", changes, partial, message));
    }

    private static void checkAccess(EditContext ctx) {
        Edits.historyPermission(ctx, false);
        Selections.permission(ctx, "region.set");
    }

    public Edits.Preview reverse(EditContext ctx, long expected, int index) throws Exception {
        validate(ctx, expected);
        checkAccess(ctx);
        var edit = item(ctx, index);
        if (index >= cursor) {
            throw new IllegalArgumentException("该记录已撤销");
        }
        Edits.checkLimit(-1, edit.size());
        // BlockOptimizedHistory emits one state per iterator. Pair by position, as their orders can differ.
        // The last visit in each direction also handles multiple changes to a single block in ordinary histories.
        var originals = new LinkedHashMap<BlockVector3, BaseBlock>();
        var undo = edit.getChangeSet().backwardIterator();
        while (undo.hasNext()) {
            if (undo.next() instanceof BlockChange block) {
                originals.put(block.getPosition(), Edits.payload(block.getPrevious()));
            }
        }
        var changes = new LinkedHashMap<BlockVector3, Edits.Change>();
        var sequence = edit.getChangeSet().forwardIterator();
        int other = 0;
        while (sequence.hasNext()) {
            if (sequence.next() instanceof BlockChange block) {
                var original = originals.get(block.getPosition());
                if (original == null) {
                    throw new IllegalStateException("历史记录缺少原方块，无法单独恢复");
                }
                changes.put(block.getPosition(), new Edits.Change(Edits.payload(block.getCurrent()), original));
            } else {
                other++;
            }
        }
        changes.values().removeIf(change -> BlockValues.same(change.before(), change.after()));
        int count = changes.size();
        if (count == 0) {
            throw new IllegalArgumentException("这一笔没有可单独恢复的方块，实体与群系请用共享历史");
        }
        var conflicts = new Conflicts.Counter();
        int masked = 0;
        try (var world = ctx.open()) {
            var iterator = changes.entrySet().iterator();
            while (iterator.hasNext()) {
                var e = iterator.next();
                var p = e.getKey();
                if (!BlockValues.same(world.getFullBlock(p), e.getValue().before())) {
                    conflicts.add(Edits.point(p));
                    iterator.remove();
                } else if (!Edits.allowed(world, p)) {
                    iterator.remove();
                    masked++;
                }
            }
        }
        var reversal = new Reversal(expected, changes, conflicts, masked, other);
        return ctx.edits().offer(ctx, "独立恢复 #" + (index + 1), count, changes,
                reversal.report() + " · 仅恢复仍匹配旧结果的方块，新增一笔共享历史", reversal);
    }

    final class Reversal implements Edits.Operation {
        private final long expected;
        private final Map<BlockVector3, Edits.Change> changes;
        private final Conflicts.Counter conflicts;
        private int masked;
        private final int other;

        Reversal(long expected, Map<BlockVector3, Edits.Change> changes, Conflicts.Counter conflicts,
                 int masked, int other) {
            this.expected = expected;
            this.changes = changes;
            this.conflicts = conflicts;
            this.masked = masked;
            this.other = other;
        }

        @Override
        public void perform(EditContext ctx, EditSession writer) throws Exception {
            validate(ctx, expected);
            checkAccess(ctx);
            // The world may have changed between preview and Enter. Only shrink the preview's write set.
            var iterator = changes.entrySet().iterator();
            while (iterator.hasNext()) {
                var e = iterator.next();
                if (!BlockValues.same(writer.getFullBlock(e.getKey()), e.getValue().before())) {
                    conflicts.add(Edits.point(e.getKey()));
                    iterator.remove();
                } else if (!Edits.allowed(writer, e.getKey())) {
                    masked++;
                    iterator.remove();
                }
            }
            for (var e : changes.entrySet()) {
                writer.setBlock(e.getKey(), e.getValue().after());
            }
        }

        Conflicts conflicts() {
            return conflicts.snapshot();
        }

        String report() {
            return "冲突跳过 " + conflicts().total() + " 格 · 遮罩跳过 " + masked + " 格 · 非方块 " + other + " 项未处理";
        }
    }
}
