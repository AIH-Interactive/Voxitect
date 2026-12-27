// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.List;

import static top.aihmc.voxitect.world.BuildOps.Mode;
import static top.aihmc.voxitect.world.BuildOps.Symmetry;

public final class BuildCheck {
    private static final BlockVector3 EAST = BlockVector3.at(1, 0, 0);
    private static final BlockVector3 UP = BlockVector3.at(0, 1, 0);

    private BuildCheck() {}

    private static void check(boolean ok, Object message) {
        if (!ok) {
            throw new IllegalStateException("F8 " + message);
        }
    }

    private static Edits.Preview preview(EditContext ctx, Mode mode, int count, int radius,
                                         Symmetry symmetry, BlockVector3... points) throws Exception {
        var axis = mode == Mode.STACK || mode == Mode.ARRAY ? EAST : UP;
        var request = new BuildOps.Request(mode, List.of(points), axis, radius, count, 5, 0, "stone_bricks",
                false, true, false, false, false, true, symmetry, ShapeOps.Filter.ANY);
        return BuildOps.preview(ctx, Selections.read(ctx), request);
    }

    private static void apply(EditContext ctx, Edits.Preview draft, int size) throws Exception {
        check(draft.changes() == size, draft);
        var result = ctx.edits().confirm(ctx, draft.id());
        check(!result.partial() && result.changes() == size, result);
    }

    private static void undo(EditContext ctx, int size) {
        check(ctx.edits().history(ctx, false).changes() == size, "undo " + size);
    }

    public static void run(EditContext ctx) throws Exception {
        var a = ctx.actor().getBlockIn().toVector().toBlockPoint().add(-8, 4, 0);
        var world = ctx.world();
        var area = Selections.apply(ctx, new Box(a.add(2, 0, 0), a));
        var stairs = BlockTypes.OAK_STAIRS.getDefaultState();
        try (var edit = ctx.open()) {
            stairs = Materials.pattern(ctx, edit, "oak_stairs[facing=east]").applyBlock(a).toImmutableState();
            edit.setBlock(a, stairs);
            edit.setBlock(a.add(EAST), BlockTypes.STONE.getDefaultState());
            edit.setBlock(a.add(2, 0, 0), BlockTypes.STONE.getDefaultState());
        }
        var adjacent = preview(ctx, Mode.STACK, 2, 0, Symmetry.NONE);
        check(world.getBlock(a.add(3, 0, 0)).getBlockType().getMaterial().isAir(), "early write");
        apply(ctx, adjacent, 6);
        check(world.getBlock(a.add(3, 0, 0)).equals(stairs) && world.getBlock(a.add(6, 0, 0)).equals(stairs), "stride 3");
        undo(ctx, 6);
        var stepped = preview(ctx, Mode.ARRAY, 2, 0, Symmetry.NONE);
        apply(ctx, stepped, 6);
        check(world.getBlock(a.add(3, 0, 0)).getBlockType().getMaterial().isAir() && world.getBlock(a.add(5, 0, 0)).equals(stairs)
                && world.getBlock(a.add(10, 0, 0)).equals(stairs), "stride 5");
        undo(ctx, 6);

        var mirror = new Symmetry(area.bounds().max(), true, false, false, 1);
        var mirrored = preview(ctx, Mode.MIRROR, 1, 0, mirror);
        check(mirrored.matched() == 2, "mirror duplicates");
        apply(ctx, mirrored, 2);
        check(world.getBlock(a.add(4, 0, 0)).getAsString().contains("facing=west"), "stairs facing");
        undo(ctx, 2);
        apply(ctx, preview(ctx, Mode.EXTRUDE, 2, 0, Symmetry.NONE, a.add(EAST)), 4);
        check(world.getBlock(a.add(2, 2, 0)).getBlockType() == BlockTypes.STONE, "face");
        undo(ctx, 4);
        apply(ctx, preview(ctx, Mode.SMEAR, 2, 0, Symmetry.NONE, a, a.add(0, 0, 4)), 3);
        check(world.getBlock(a.add(0, 1, 2)).equals(stairs) && world.getBlock(a.add(0, 1, 3)).getBlockType().getMaterial().isAir(), "smear");
        undo(ctx, 3);
        apply(ctx, preview(ctx, Mode.CONNECTED_ERASE, 1, 0, Symmetry.NONE, a.add(EAST)), 2);
        check(world.getBlock(a).equals(stairs), "connected erase");
        undo(ctx, 2);
        apply(ctx, preview(ctx, Mode.ERASE, 1, 0, Symmetry.NONE, a, a.add(EAST)), 2);
        undo(ctx, 2);
        System.out.println("BUILD_STACK PASS 3,6 vs 5,10 mirror=2 west extrude=4 smear=3 erase=2");

        var b = a.add(0, 0, -8);
        area = Selections.apply(ctx, new Box(b, b.add(2, 2, 2)));
        apply(ctx, preview(ctx, Mode.WALLS, 1, 0, Symmetry.NONE), 24);
        undo(ctx, 24);
        apply(ctx, preview(ctx, Mode.FACES, 1, 0, Symmetry.NONE), 26);
        undo(ctx, 26);
        try (var edit = ctx.open()) {
            edit.setBlocks(Selections.require(ctx, area), BlockTypes.STONE.getDefaultState());
        }
        apply(ctx, preview(ctx, Mode.HOLLOW, 1, 0, Symmetry.NONE), 1);
        check(world.getBlock(b.add(1, 1, 1)).getBlockType().getMaterial().isAir(), "hollow");
        undo(ctx, 1);
        var p = b.add(6, 0, 0);
        apply(ctx, preview(ctx, Mode.BALL, 1, 1, Symmetry.NONE, p), 19);
        undo(ctx, 19);
        apply(ctx, preview(ctx, Mode.CYLINDER, 3, 1, Symmetry.NONE, p), 27);
        undo(ctx, 27);
        apply(ctx, preview(ctx, Mode.LINE, 1, 0, Symmetry.NONE, p, p.add(7, 0, 0)), 8);
        undo(ctx, 8);
        apply(ctx, preview(ctx, Mode.DRAW, 1, 0, new Symmetry(p, true, false, false, 1),
                p, p.add(3, 0, 0), p.add(3, 0, 2)), 11);
        undo(ctx, 11);
        check(world.getBlock(p).getBlockType().getMaterial().isAir(), "undo residual");
        System.out.println("BUILD_FORMS PASS walls=24 faces=26 hollow=1 sphere=19 cylinder=27 line=8 symmetry=11");
        var foot = ctx.actor().getBlockIn().toVector().toBlockPoint();
        Selections.apply(ctx, new Box(foot.add(-6, -1, 8), foot.add(10, -1, 20)));
    }
}
