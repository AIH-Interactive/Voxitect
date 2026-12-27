// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.List;
import java.util.Set;

import static top.aihmc.voxitect.world.Cells.Combine;
import static top.aihmc.voxitect.world.ShapeOps.Mode;

public final class ShapeCheck {
    private ShapeCheck() {}

    private static void check(boolean ok, Object message) {
        if (!ok) {
            throw new IllegalStateException("F7 " + message);
        }
    }

    private static ShapeOps.Request request(Mode mode, Combine combine, List<BlockVector3> points) {
        return new ShapeOps.Request(mode, combine, points, 0, 0, false, 0, 100, true, ShapeOps.Filter.ANY, false, null);
    }

    private static void paste(EditContext ctx, Edits.Preview preview, BlockVector3 destination, Cells cells,
                              BlockVector3 hole, BlockVector3 air) throws Exception {
        check(preview.changes() == 18, "paste " + preview.changes());
        var result = ctx.edits().confirm(ctx, preview.id());
        check(result.changes() == 18 && !result.partial(), result);
        var offset = destination.subtract(cells.bounds().min());
        check(ctx.world().getBlock(hole.add(offset)).getBlockType() == BlockTypes.RED_CONCRETE, "Overwrote hole");
        check(ctx.world().getBlock(air.add(offset)).getBlockType().getMaterial().isAir(), "Lost selected air");
        check(ctx.world().getBlock(destination.add(4, 0, 4)).getBlockType() == BlockTypes.RED_CONCRETE, "Overwrote notch");
        check(ctx.edits().history(ctx, false).changes() == 18, "paste undo");
    }

    public static void run(EditContext ctx) throws Exception {
        var a = ctx.actor().getBlockIn().toVector().toBlockPoint().add(4, 0, -8);
        var b = a.add(4, 0, 4);
        var air = a.add(1, 0, 2);
        var hole = a.add(1, 0, 1);
        var destination = a.add(9, 0, 0);
        var initial = Selections.apply(ctx, new Box(a, b));
        try (var edit = ctx.open()) {
            for (var p : Selections.require(ctx, initial)) {
                if (!p.equals(air)) {
                    edit.setBlock(p, (p.equals(hole) ? BlockTypes.GOLD_BLOCK : BlockTypes.STONE).getDefaultState());
                }
                edit.setBlock(p.add(9, 0, 0), BlockTypes.RED_CONCRETE.getDefaultState());
            }
        }
        var points = List.of(a, a.add(4, 0, 0), a.add(4, 0, 1), a.add(2, 0, 1), a.add(2, 0, 4), a.add(0, 0, 4));
        var lasso = request(Mode.LASSO, Combine.REPLACE, points);
        var polygon = request(Mode.POLYGON, Combine.REPLACE, points);
        var shape = ShapeOps.preview(ctx, initial, polygon);
        check(shape.cells().members().size() == 19 && shape.air() == 1, shape);
        check(ShapeOps.preview(ctx, initial, lasso).equals(shape), "Lasso differs");
        var selected = ShapeOps.apply(ctx, initial, lasso, shape);
        var subtract = request(Mode.DRAW, Combine.SUBTRACT, List.of(hole));
        var cut = ShapeOps.preview(ctx, selected, subtract);
        check(cut.cells().members().size() == 18 && cut.air() == 1 && cut.sampledAir().contains(air), cut);
        selected = ShapeOps.apply(ctx, selected, subtract, cut);
        var region = Selections.require(ctx, selected);
        check(!region.contains(hole) && !region.contains(b) && region.contains(air), "Membership");
        var stats = Selections.analyze(ctx, selected);
        check(stats.types().equals(List.of(new Selections.Row("minecraft:air", 1),
                new Selections.Row("minecraft:stone", 17))), stats);
        var filter = new ShapeOps.Filter("stone", "!air", "gold_block", false, a.getY(), a.getY());
        var filtered = ShapeOps.preview(ctx, selected,
                new ShapeOps.Request(Mode.FILTER, Combine.REPLACE, List.of(), 0, 0, false, 0, 16, false, filter, false, null));
        check(filtered.cells().members().equals(Set.of(hole.add(1, 0, 0), hole.add(-1, 0, 0),
                hole.add(0, 0, -1))), filtered);
        var wand = ShapeOps.preview(ctx, selected, request(Mode.WAND, Combine.REPLACE, List.of(a)));
        check(wand.cells().members().size() == 17 && wand.air() == 0, wand);
        var change = Materials.preview(ctx, selected,
                new Materials.Request(Materials.Mode.REPLACE, "stone", "iron_block", "", false));
        check(change.matched() == 17 && ctx.edits().confirm(ctx, change.id()).changes() == 17, change);
        check(ctx.world().getBlock(hole).getBlockType() == BlockTypes.GOLD_BLOCK
                && ctx.world().getBlock(b).getBlockType() == BlockTypes.STONE, "Replaced outside");
        check(ctx.edits().history(ctx, false).changes() == 17, "Undo material");
        var options = new ClipboardOps.Options(false, false, false);
        var place = new Placement(destination, 0, false, false);
        ClipboardOps.copy(ctx, selected, a, options);
        var clipPreview = ClipboardOps.preview(ctx, selected, new ClipboardOps.Request(ClipboardOps.Mode.PASTE,
                null, place, options, "air"));
        paste(ctx, clipPreview, destination, cut.cells(), hole, air);
        var prior = BlueprintLibrary.index(ctx).files().stream().filter(e -> e.path().equals("shape.schem")).findFirst();
        var saved = BlueprintLibrary.save(ctx, selected, a, options, "shape", prior.orElse(null));
        var model = BlueprintLibrary.inspect(ctx, saved);
        check(model.blocks() == 17, "File included structure void");
        var filePreview = BlueprintLibrary.preview(ctx, selected, model.revision(), null, place, options);
        paste(ctx, filePreview, destination, cut.cells(), hole, air);
        var center = a.add(2, 2, 2);
        for (var mode : List.of(Mode.CYLINDER, Mode.ELLIPSOID)) {
            var result = ShapeOps.preview(ctx, selected, request(mode, Combine.REPLACE, List.of(center, b)));
            check(result.cells().members().contains(center) && !result.cells().members().contains(b), result);
        }
        var hull = ShapeOps.preview(ctx, selected, request(Mode.CONVEX, Combine.REPLACE,
                List.of(a, a.add(4, 0, 0), a.add(0, 4, 0), a.add(0, 0, 4))));
        check(hull.cells().members().contains(a.add(1, 1, 1))
                && !hull.cells().members().contains(a.add(3, 3, 3)), hull);
        var add = request(Mode.DRAW, Combine.ADD, List.of(hole));
        var union = ShapeOps.preview(ctx, selected, add);
        check(union.equals(shape), "Union");
        var intersection = ShapeOps.preview(ctx, selected, request(Mode.BOX, Combine.INTERSECT, List.of(a, hole)));
        check(intersection.cells().members().size() == 3, "Intersection");
        System.out.println("SHAPE_CHECK PASS concave 19 minus 1, selected air, 17 changed, clipboard, Sponge holes, masks, hull");
    }
}
