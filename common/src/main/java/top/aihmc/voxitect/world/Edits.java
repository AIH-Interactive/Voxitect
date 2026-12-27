// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.pattern.AbstractPattern;
import com.sk89q.worldedit.history.change.BiomeChange3D;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.concurrency.LazyReference;
import com.sk89q.worldedit.world.block.BaseBlock;
import org.enginehub.linbus.tree.LinIntTag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Conflicts;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** One server-side draft per open editor. Only immutable descriptions cross to the game thread. */
public final class Edits {
    private static final Logger LOGGER = LoggerFactory.getLogger(Edits.class);
    private static final int MAX_SAMPLES = 2048;

    public record Sample(BlockVector3 point, String state) {}

    public record Preview(long id, String name, int matched, int changes, int limit,
                          List<Sample> samples, String note, List<BlockVector3> biomeCells,
                          Conflicts conflicts, boolean inverse) {
        Preview withBiomeCells(List<BlockVector3> cells) {
            return new Preview(id, name, matched, changes, limit, samples, note, cells, conflicts, inverse);
        }
    }

    public static final class Changed extends IllegalStateException {
        private final Conflicts conflicts;

        Changed(Conflicts conflicts) {
            super("预览已失效 · 方块已变化，" + conflicts.label() + "，请重新预览");
            this.conflicts = conflicts;
        }

        public Conflicts conflicts() {
            return conflicts;
        }
    }

    public record Result(String name, int changes, boolean partial, String message) {}

    record Change(BaseBlock before, BaseBlock after) {}

    @FunctionalInterface
    interface Operation {
        void perform(EditContext ctx, EditSession edit) throws Exception;
    }

    private record Pending(Preview preview, LocalSession session, Mask mask, Map<BlockVector3, Change> changes,
                           Operation action, Map<BlockVector3, BaseBlock> observed,
                           Conflicts.Scan<BlockVector3, BaseBlock> scan) {}

    private final HistoryBook book = new HistoryBook();
    private long sequence;
    private Pending pending;
    private final StrokeHistory strokes = new StrokeHistory();

    public StrokeHistory strokes() {
        return strokes;
    }

    public HistoryBook book() {
        return book;
    }

    static void checkLimit(int limit, long count) {
        int effective = limit < 0 ? Selections.MAX_CELLS : Math.min(limit, Selections.MAX_CELLS);
        if (count > effective) {
            throw new IllegalArgumentException("预计修改 " + count + " 格，超过本次限制 " + effective);
        }
    }

    static boolean allowed(EditSession edit, BlockVector3 point) {
        return edit.getMask() == null || edit.getMask().test(point);
    }

    static void check(boolean valid) {
        if (!valid) {
            throw new IllegalStateException("预览已失效，请检查选区、世界与限制后重新预览");
        }
    }

    // Sponge readers add absolute source coordinates. Minecraft saveWithId omits those metadata fields.
    // A change is already keyed by position. All other NBT, including nested coordinates, must match.
    static BaseBlock payload(BaseBlock block) {
        if (block.getNbtReference() == null) {
            return block;
        }
        var tag = block.getNbt();
        var data = tag.value();
        if (data.get("x") instanceof LinIntTag && data.get("y") instanceof LinIntTag
                && data.get("z") instanceof LinIntTag) {
            var content = tag.toBuilder().remove("x").remove("y").remove("z").build();
            return block.toBaseBlock(LazyReference.computed(content));
        }
        return block;
    }

    static AbstractPattern fixed(Map<BlockVector3, Change> changes) {
        return new AbstractPattern() {
            @Override
            public BaseBlock applyBlock(BlockVector3 position) {
                return Objects.requireNonNull(changes.get(position), "预览范围外的写入").after();
            }
        };
    }

    Preview offer(EditContext ctx, String name, int matched, Map<BlockVector3, Change> changes,
                  String note, Operation action) {
        return offer(ctx, name, matched, changes, 0, note, action);
    }

    Preview offer(EditContext ctx, String name, int matched, Map<BlockVector3, Change> changes, int extra,
                  String note, Operation action) {
        var observed = new LinkedHashMap<BlockVector3, BaseBlock>();
        changes.forEach((point, change) -> observed.put(point, change.before()));
        return offer(ctx, name, matched, changes, observed, extra, note, action);
    }

    Preview offer(EditContext ctx, String name, int matched, Map<BlockVector3, Change> changes,
                  Map<BlockVector3, BaseBlock> observed, int extra, String note, Operation action) {
        var session = ctx.session();
        int limit = session.getBlockChangeLimit();
        int total = Math.addExact(changes.size(), extra);
        checkLimit(limit, total);
        var samples = changes.entrySet().stream().limit(MAX_SAMPLES)
                .map(e -> new Sample(e.getKey(), e.getValue().after().toImmutableState().getAsString())).toList();
        if (changes.size() > samples.size()) {
            note += " · 视口显示前 " + samples.size() + " 格，共 " + changes.size() + " 格";
        }
        var skipped = action instanceof HistoryBook.Reversal reversal ? reversal.conflicts() : Conflicts.NONE;
        var preview = new Preview(++sequence, name, matched, total, limit, samples, note, List.of(),
                skipped, action instanceof HistoryBook.Reversal);
        pending = total == 0 ? null : new Pending(preview, session, session.getMask(), changes, action,
                observed, new Conflicts.Scan<>(observed, skipped));
        return preview;
    }

    static Cell point(BlockVector3 p) {
        return new Cell(p.x(), p.y(), p.z());
    }

    public Conflicts review(EditContext ctx, long id) {
        var plan = pending;
        if (plan == null || plan.preview.id() != id) return null;
        check(plan.session == ctx.session() && plan.mask == plan.session.getMask());
        var world = ctx.world();
        return plan.scan.next((position, original) ->
                world.getFullBlock(position).equals(original) ? null : point(position));
    }

    public void cancel(long id) {
        if (pending != null && pending.preview.id() == id) {
            pending = null;
        }
    }

    public Result confirm(EditContext ctx, long id) throws Exception {
        Pending plan = pending;
        check(plan != null && plan.preview.id() == id);
        strokes.clear();
        pending = null;
        LocalSession session = ctx.session();
        check(plan.session == session && plan.mask == session.getMask());
        checkLimit(session.getBlockChangeLimit(), plan.preview.changes());
        String name = plan.preview.name();
        EditSession edit = ctx.open();
        Exception failure = null;
        try (edit) {
            if (!(plan.action instanceof HistoryBook.Reversal)) {
                var conflicts = new Conflicts.Counter();
                for (var item : plan.observed.entrySet()) {
                    if (!edit.getFullBlock(item.getKey()).equals(item.getValue())) {
                        conflicts.add(point(item.getKey()));
                    }
                }
                var changed = conflicts.snapshot();
                if (changed.total() != 0) throw new Changed(changed);
            }
            plan.action.perform(ctx, edit);
        } catch (Exception error) {
            if (edit.size() == 0) {
                throw error;
            }
            // A thrown operation can still have a flushed prefix. Keep it reachable from WorldEdit undo.
            failure = error;
            LOGGER.warn("WorldEdit recorded changes during failed {}", name, error);
        } finally {
            if (edit.size() > 0) {
                session.remember(edit);
                book.label(edit, name);
            }
            if (edit.getBlockBag() != null) {
                edit.getBlockBag().flushChanges();
            }
        }
        int changed = 0;
        int matched = 0;
        for (var item : plan.changes.entrySet()) {
            var current = ctx.world().getFullBlock(item.getKey());
            if (!current.equals(item.getValue().before())) {
                changed++;
            }
            if (current.equals(item.getValue().after())) {
                matched++;
            }
        }
        boolean extra = !(plan.action instanceof HistoryBook.Reversal) && plan.preview.changes() != plan.changes.size();
        int biomeChanges = 0;
        int biomeMismatches = 0;
        if (extra) {
            var entries = edit.getChangeSet().forwardIterator();
            while (entries.hasNext()) {
                if (entries.next() instanceof BiomeChange3D change) {
                    var biome = ctx.world().getBiome(change.position());
                    if (!biome.equals(change.previous())) {
                        biomeChanges++;
                    }
                    if (!biome.equals(change.current())) {
                        biomeMismatches++;
                    }
                }
            }
        }
        int mismatches = plan.changes.size() - matched + biomeMismatches;
        boolean partial = failure != null || mismatches > 0 || extra && edit.size() < plan.preview.changes();
        String message = name + " · 已修改 " + changed + " 格方块";
        if (plan.action instanceof HistoryBook.Reversal reversal) {
            message += " · " + reversal.report();
        }
        if (biomeChanges > 0) {
            message += "，群系 " + biomeChanges + " 格";
        }
        if (extra) {
            message += "，共记录 " + edit.size() + " 项变化";
        }
        if (partial) {
            message += mismatches > 0 ? "，有 " + mismatches + " 格与预览不同" : "，未完整写入";
            if (failure != null) {
                message += " · " + failure.getClass().getSimpleName();
            }
            message += edit.size() > 0 ? "，已记录历史，可尝试撤销" : "，无可撤销记录";
        }
        return new Result(name, changed + biomeChanges, partial, message);
    }

    static void historyPermission(EditContext ctx, boolean redo) {
        String permission = "history." + (redo ? "redo" : "undo");
        if (!ctx.actor().hasPermission("worldedit." + permission + ".self")) {
            Selections.permission(ctx, permission);
        }
    }

    public Result history(EditContext ctx, boolean redo) {
        pending = null;
        String name = redo ? "重做" : "撤销";
        historyPermission(ctx, redo);
        var session = ctx.session();
        var bag = session.getBlockBag(ctx.actor());
        var original = redo ? session.redo(bag, ctx.actor()) : session.undo(bag, ctx.actor());
        if (bag != null) {
            bag.flushChanges();
        }
        int count = original == null ? 0 : original.size();
        return new Result(name, count, false, original == null ? "没有可" + name + "的记录"
                : "WorldEdit 已" + name + "一笔 · " + count + " 条变化");
    }
}
