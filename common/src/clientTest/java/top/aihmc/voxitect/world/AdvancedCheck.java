// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import top.aihmc.voxitect.protocol.FluidSpread;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AdvancedCheck {
    private static final Map<BlockVector3, BaseBlock> before = new LinkedHashMap<>();
    public static volatile BlockVector3 center;

    private AdvancedCheck() {}

    private static void check(boolean value, Object message) {
        if (!value) {
            throw new IllegalStateException("F12 " + message);
        }
    }

    private static boolean is(EditContext ctx, BlockVector3 point, BlockType type) {
        return ctx.world().getBlock(point).getBlockType() == type;
    }

    public static void review(EditContext ctx) throws Exception {
        var a = ctx.actor().getBlockIn().toVector().toBlockPoint().add(-4, 9, -4);
        var edits = ctx.edits();
        var book = edits.book();
        var selection = Selections.apply(ctx, new Box(a, a.add(3, 0, 0)));
        var first = AdvancedOps.expression(ctx, selection,
                new AdvancedOps.Expression("1", 1, 4, 3, "gold_block", "stone"), List.of(), ShapeOps.Filter.ANY);
        check(edits.review(ctx, first.id()).total() == 0, "phantom conflict");
        try (var writer = ctx.open()) {
            writer.setBlock(a, BlockTypes.STONE.getDefaultState());
        }
        int records = book.read(ctx).cursor();
        check(edits.review(ctx, first.id()).points().equals(List.of(Edits.point(a))), "stale draft point");
        try {
            edits.confirm(ctx, first.id());
            throw new IllegalStateException("stale draft accepted");
        } catch (Edits.Changed stale) {
            check(stale.conflicts().points().equals(List.of(Edits.point(a))), stale);
        }
        check(book.read(ctx).cursor() == records && is(ctx, a, BlockTypes.STONE)
                && is(ctx, a.add(1, 0, 0), BlockTypes.AIR), "stale preview wrote blocks or history");
        try (var writer = ctx.open()) {
            writer.setBlock(a, BlockTypes.AIR.getDefaultState());
        }
        System.out.println("LOCAL_REVIEW PASS marker=1 external=1 stale=rejected unchangedHistory=true");
    }

    private static void history(EditContext ctx, BlockVector3 a) throws Exception {
        var edits = ctx.edits();
        var book = edits.book();
        var selection = Selections.apply(ctx, new Box(a, a.add(3, 0, 0)));
        var first = AdvancedOps.expression(ctx, selection,
                new AdvancedOps.Expression("1", 1, 4, 3, "gold_block", "stone"), List.of(), ShapeOps.Filter.ANY);
        check(edits.confirm(ctx, first.id()).changes() == 4, "first action");
        var old = book.read(ctx);
        var b = a.add(1, 0, 0);
        var c = a.add(2, 0, 0);
        var d = a.add(3, 0, 0);
        var extra = a.add(4, 0, 0);
        try (var edit = ctx.open()) {
            edit.setBlock(a, BlockTypes.RED_CONCRETE.getDefaultState());
            edit.setBlock(extra, BlockTypes.DIAMOND_BLOCK.getDefaultState());
            ctx.session().remember(edit);
        }
        try {
            book.seek(ctx, old.version(), 0);
            throw new IllegalStateException("accepted changed stack");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("共享历史"), expected);
        }
        var view = book.read(ctx);
        int start = view.cursor() - 2;
        check(start >= 0 && view.rows().get(start).name().equals("表达式笔刷")
                && view.rows().get(start + 1).name().equals("WorldEdit 操作"), view);
        var marked = book.mark(ctx, view.version(), start, "金色基线");
        var undone = book.seek(ctx, marked.version(), start);
        check(!undone.result().partial() && undone.result().changes() == 6 && is(ctx, a, BlockTypes.AIR)
                && is(ctx, extra, BlockTypes.AIR), undone);
        var redone = book.seek(ctx, undone.timeline().version(), start + 2);
        check(!redone.result().partial() && redone.timeline().rows().get(start).marker().equals("金色基线")
                && is(ctx, a, BlockTypes.RED_CONCRETE) && is(ctx, b, BlockTypes.GOLD_BLOCK)
                && is(ctx, extra, BlockTypes.DIAMOND_BLOCK), redone);
        var inverse = book.reverse(ctx, redone.timeline().version(), start);
        check(inverse.changes() == 3 && inverse.note().contains("冲突跳过 1 格"), inverse);
        check(inverse.conflicts().points().equals(List.of(Edits.point(a))), inverse.conflicts());
        try (var writer = ctx.open()) {
            writer.setBlock(b, BlockTypes.STONE.getDefaultState());
        }
        var latest = edits.review(ctx, inverse.id());
        check(latest.total() == 2 && latest.points().containsAll(List.of(Edits.point(a), Edits.point(b))), latest);
        var result = edits.confirm(ctx, inverse.id());
        check(!result.partial() && result.changes() == 2 && result.message().contains("冲突跳过 2 格"), result);
        check(is(ctx, a, BlockTypes.RED_CONCRETE) && is(ctx, b, BlockTypes.STONE) && is(ctx, c, BlockTypes.AIR)
                && is(ctx, d, BlockTypes.AIR) && is(ctx, extra, BlockTypes.DIAMOND_BLOCK), result);
        check(edits.history(ctx, false).changes() == 2 && is(ctx, c, BlockTypes.GOLD_BLOCK)
                && is(ctx, b, BlockTypes.STONE), "inverse undo");
        System.out.println("ADV_HISTORY PASS undo=2 redo=2 marker=1 external=1 " + result.message());
    }

    private static void expression(EditContext ctx, BlockVector3 origin) throws Exception {
        var points = new ArrayList<BlockVector3>();
        var hole = origin.add(2, 0, 2);
        for (int z = 0; z < 5; z++) {
            for (int x = 0; x < 5; x++) {
                var p = origin.add(x, 0, z);
                if (!p.equals(hole)) {
                    points.add(p);
                }
            }
        }
        ctx.session().setRegionSelector(ctx.world(), new CellSelector(ctx.world(), Cells.of(points)));
        var selection = Selections.read(ctx);
        var formula = new AdvancedOps.Expression("dx % 2 == 0 ? 1 : -1", 31, 5, 4, "quartz_block", "coal_block");
        var draft = AdvancedOps.expression(ctx, selection, formula, List.of(), ShapeOps.Filter.ANY);
        check(draft.changes() == 24 && draft.samples().stream().filter(p -> p.state().endsWith("quartz_block")).count() == 14,
                draft.note());
        check(ctx.edits().confirm(ctx, draft.id()).changes() == 24, "expression write");
        check(is(ctx, hole, BlockTypes.AIR) && is(ctx, origin, BlockTypes.QUARTZ_BLOCK)
                && is(ctx, origin.add(1, 0, 0), BlockTypes.COAL_BLOCK), "expression hole");
        check(ctx.edits().history(ctx, false).changes() == 24 && is(ctx, origin, BlockTypes.AIR), "expression undo");
        var noise = new AdvancedOps.Expression("d <= r && n > 0.5 ? 1 : 0", 91, 3, 3, "stone", "dirt");
        var stroke = List.of(origin.add(-1, 0, 1), origin.add(5, 0, 1));
        var seeded = AdvancedOps.expression(ctx, selection, noise, stroke, ShapeOps.Filter.ANY);
        var repeat = AdvancedOps.expression(ctx, selection, noise, stroke, ShapeOps.Filter.ANY);
        check(seeded.samples().equals(repeat.samples()) && repeat.samples().stream().allMatch(s -> points.contains(s.point())),
                "noise stable selection clipping");
        ctx.edits().cancel(repeat.id());
        System.out.println("ADV_EXPRESSION PASS selected=24 A=14 B=10 hole=1 noise=" + repeat.changes());
    }

    private static void fluids(EditContext ctx, BlockVector3 a) throws Exception {
        var bounds = new Box(a.add(-3, 0, -3), a.add(3, 0, 3));
        var selection = Selections.apply(ctx, bounds);
        try (var edit = ctx.open()) {
            for (var p : Selections.require(ctx, selection)) {
                edit.setBlock(p.add(0, -1, 0), BlockTypes.STONE.getDefaultState());
            }
        }
        for (boolean lava : List.of(false, true)) {
            var options = new FluidSpread.Options(lava, lava ? 2 : 3, 7, true, false, true);
            var preview = AdvancedOps.fluid(ctx, selection, options, List.of(a), ShapeOps.Filter.ANY);
            int count = lava ? 13 : 25;
            check(preview.changes() == count && preview.note().contains("越界") && is(ctx, a, BlockTypes.AIR), preview);
            var result = ctx.edits().confirm(ctx, preview.id());
            check(result.changes() == count && !result.partial(), result);
            for (var sample : preview.samples()) {
                check(ctx.world().getBlock(sample.point()).getAsString().equals(sample.state()), sample);
            }
            check(is(ctx, a.add(4, 0, 0), BlockTypes.AIR), "fluid escaped during commit");
            var undo = ctx.edits().history(ctx, false);
            check(undo.changes() == count && preview.samples().stream().allMatch(s -> is(ctx, s.point(), BlockTypes.AIR)), undo);
            System.out.println("ADV_FLUID PASS lava=" + lava + " changes=" + count + " sameTickUndo=" + undo.changes());
        }
    }

    public static void run(EditContext ctx) throws Exception {
        var foot = ctx.actor().getBlockIn().toVector().toBlockPoint();
        center = BlockVector3.at(0, foot.getY() + 2, 18);
        history(ctx, center.add(10, 8, -31));
        expression(ctx, center.add(-13, 8, -31));
        fluids(ctx, center.add(0, 10, -30));
        var box = new Box(center.add(-13, 0, -13), center.add(13, 1, 13));
        var selected = Selections.apply(ctx, box);
        try (var writer = ctx.open()) {
            for (var p : Selections.require(ctx, selected)) {
                if (p.getY() == center.getY()) {
                    writer.setBlock(p, BlockTypes.SMOOTH_STONE.getDefaultState());
                }
            }
        }
    }

    public static void remember(EditContext ctx, Edits.Preview preview) {
        check(preview.changes() == preview.samples().size() && preview.changes() > 20, preview.note());
        for (var sample : preview.samples()) {
            var p = sample.point();
            check(p.getY() == center.getY() && Math.abs(p.getX()) <= 13 && Math.abs(p.getZ() - center.getZ()) <= 13, sample);
            before.put(p, ctx.world().getFullBlock(p));
        }
        check(preview.samples().stream().map(Edits.Sample::state).distinct().count() == 2, "two materials");
    }

    public static void verify(EditContext ctx, Edits.Preview preview, boolean original) {
        for (var sample : preview.samples()) {
            var now = ctx.world().getFullBlock(sample.point());
            check(original ? before.get(sample.point()).equals(now)
                    : now.toImmutableState().getAsString().equals(sample.state()), "world mismatch " + sample);
        }
        System.out.println("ADV_READBACK PASS original=" + original + " count=" + preview.changes());
    }
}
