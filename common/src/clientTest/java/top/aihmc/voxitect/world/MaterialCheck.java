// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.extension.input.InputParseException;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.LinkedHashMap;
import java.util.Map;

import static top.aihmc.voxitect.check.SelectionCheck.*;

public final class MaterialCheck {
    private static final Materials.Request REPLACE = new Materials.Request(Materials.Mode.REPLACE,
            stairs("east").getAsString(), "minecraft:birch_stairs", "#existing", true);

    private interface Attempt {
        void run() throws Exception;
    }

    private static void refused(Class<? extends Exception> type, Attempt operation) throws Exception {
        try {
            operation.run();
        } catch (Exception expected) {
            if (type.isInstance(expected)) {
                return;
            }
            throw expected;
        }
        throw new IllegalStateException("Expected " + type.getSimpleName());
    }

    public static void run(EditContext ctx) throws Exception {
        var selection = fixture(ctx);
        var edits = ctx.edits();
        var session = ctx.session();
        var first = Materials.preview(ctx, selection, REPLACE);
        require(first.matched() == 4 && first.changes() == 4, "Unexpected match " + first);
        edits.cancel(first.id());
        refused(IllegalStateException.class, () -> edits.confirm(ctx, first.id()));
        require(ctx.world().getBlock(A).equals(stairs("east")), "Cancel wrote blocks");
        var stale = Materials.preview(ctx, selection, REPLACE);
        Selections.apply(ctx, BOX.shift(BlockVector3.at(0, 1, 0)));
        refused(IllegalStateException.class, () -> edits.confirm(ctx, stale.id()));
        Selections.apply(ctx, BOX);
        var old = Materials.preview(ctx, selection, REPLACE);
        ctx.world().setBlock(A, BlockTypes.STONE.getDefaultState());
        refused(IllegalStateException.class, () -> edits.confirm(ctx, old.id()));
        ctx.world().setBlock(A, stairs("east"));
        int prior = session.getBlockChangeLimit();
        session.setBlockChangeLimit(3);
        refused(IllegalArgumentException.class, () -> Materials.preview(ctx, selection, REPLACE));
        session.setBlockChangeLimit(prior);
        session.setMask(Materials.mask(A::equals));
        var masked = Materials.preview(ctx, selection, REPLACE);
        require(masked.matched() == 1, "Global mask ignored");
        session.setMask(null);
        refused(IllegalStateException.class, () -> edits.confirm(ctx, masked.id()));
        refused(InputParseException.class, () -> Materials.preview(ctx, selection,
                new Materials.Request(Materials.Mode.FILL, "", "voxitect:missing_block", "", false)));
        var same = new Materials.Request(Materials.Mode.REPLACE, "oak_stairs", "oak_stairs", "", true);
        require(Materials.preview(ctx, selection, same).changes() == 0, "No-op recorded");
        var submit = Materials.preview(ctx, selection, REPLACE);
        var result = edits.confirm(ctx, submit.id());
        require(result.changes() == 4 && !result.partial(), "Replacement " + result);
        refused(IllegalStateException.class, () -> edits.confirm(ctx, submit.id()));
        checkStairs(ctx, true);
        require(edits.history(ctx, false).changes() == 4, "History not one edit");
        checkStairs(ctx, false);
        require(edits.history(ctx, false).changes() == 0, "Duplicate undo history");
        require(edits.history(ctx, true).changes() == 4, "Redo missing");
        checkStairs(ctx, true);
        System.out.println("MATERIAL_CHECK PASS 4 east replaced, 6 west retained, cancel, limits, stale, mask, single undo, redo");
    }

    private static void checkStairs(EditContext ctx, boolean replaced) throws Exception {
        var rows = Selections.analyze(ctx, Selections.read(ctx)).states();
        String east = stairs("east").getAsString();
        if (replaced) {
            east = east.replace("oak_stairs", "birch_stairs");
        }
        require(rows.contains(new Selections.Row(east, 4))
                && rows.contains(new Selections.Row(stairs("west").getAsString(), 6)), "Incorrect directions " + rows);
    }

    public static void afterCommand(EditContext ctx) throws Exception {
        checkStairs(ctx, false);
        var edits = ctx.edits();
        require(edits.history(ctx, true).changes() == 4, "Command undo not in shared history");
        checkStairs(ctx, true);
        var selection = Selections.read(ctx);
        var fill = new Materials.Request(Materials.Mode.FILL, "", "stone", "", false);
        var clear = new Materials.Request(Materials.Mode.CLEAR, "", "", "", false);
        require(edits.confirm(ctx, Materials.preview(ctx, selection, fill).id()).changes() == 24, "Fill failed");
        require(edits.confirm(ctx, Materials.preview(ctx, selection, clear).id()).changes() == 24, "Clear failed");
        require(ctx.world().getBlock(A).getBlockType() == BlockTypes.AIR, "Clear did not write air");
        var changes = new LinkedHashMap<BlockVector3, Edits.Change>();
        for (var p : new BlockVector3[]{A, B}) {
            changes.put(p, new Edits.Change(ctx.world().getFullBlock(p), BlockTypes.STONE.getDefaultState().toBaseBlock()));
        }
        var partial = edits.offer(ctx, "限制检查", 2, changes, "", (c, writer) -> {
            // A lower writer limit discovered after preflight exercises a real WorldEdit partial change set.
            writer.setBlockChangeLimit(1);
            for (Map.Entry<BlockVector3, Edits.Change> item : changes.entrySet()) {
                writer.setBlock(item.getKey(), item.getValue().after());
            }
        });
        var result = edits.confirm(ctx, partial.id());
        require(result.partial() && result.changes() == 1, "Missing partial change " + result);
        require(edits.history(ctx, false).changes() >= 1 && ctx.world().getBlock(A).getBlockType() == BlockTypes.AIR,
                "Partial undo failed");
        System.out.println("MATERIAL_HISTORY PASS command undo, API redo, fill 24, clear 24, partial 1/2 + undo");
    }
}
