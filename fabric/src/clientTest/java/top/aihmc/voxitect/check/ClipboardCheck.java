// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.ClipboardOps;
import top.aihmc.voxitect.world.ClipboardOps.Mode;
import top.aihmc.voxitect.world.ClipboardOps.Options;
import top.aihmc.voxitect.world.ClipboardOps.Request;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Placement;
import top.aihmc.voxitect.world.Selections;

import static top.aihmc.voxitect.check.SelectionCheck.require;
import static top.aihmc.voxitect.check.SelectionCheck.stairs;

final class ClipboardCheck {
    private static final BlockVector3 LEFT = BlockVector3.at(10, 64, 1);
    private static final BlockVector3 ORIGIN = LEFT.add(2, 0, 0);
    private static final BlockVector3 TARGET = BlockVector3.at(100, 64, 1);
    private static final Options ALL = new Options(false, false, false);

    private static Request paste(int turns, boolean mirror, boolean skipAir) {
        return new Request(Mode.PASTE, null, new Placement(TARGET, turns, mirror, false),
                new Options(skipAir, false, false), "air");
    }

    static void run(EditContext ctx, ServerLevel level) throws Exception {
        var sel = Selections.apply(ctx, new Box(LEFT, ORIGIN));
        var world = ctx.world();
        var edits = ctx.edits();
        world.setBlock(LEFT, stairs("east"));
        world.setBlock(ORIGIN, BlockTypes.STONE.getDefaultState());
        var hole = TARGET.add(-1, 0, 0);
        var placed = TARGET.add(-2, 0, 0);
        world.setBlock(hole, BlockTypes.GLASS.getDefaultState());
        var info = ClipboardOps.copy(ctx, sel, ORIGIN, ALL);
        require(info.origin().equals(ORIGIN), "Copy changed origin");
        var p = ClipboardOps.preview(ctx, sel, paste(0, false, true));
        require(p.changes() == 2 && p.samples().stream().anyMatch(s -> s.point().equals(placed)), "Landing at 98");
        require(!edits.confirm(ctx, p.id()).partial(), "Paste marked partial");
        require(world.getBlock(placed).equals(stairs("east")) && world.getBlock(hole).getBlockType() == BlockTypes.GLASS,
                "Hole was overwritten");
        edits.history(ctx, false);
        var opaque = ClipboardOps.preview(ctx, sel, paste(0, false, false));
        edits.confirm(ctx, opaque.id());
        require(world.getBlock(hole).getBlockType() == BlockTypes.AIR, "Air failed to overwrite");
        edits.history(ctx, false);
        require(world.getBlock(hole).getBlockType() == BlockTypes.GLASS, "Hole undo failed");
        var rotated = ClipboardOps.preview(ctx, sel, paste(1, false, false));
        var turn = TARGET.add(0, 0, -2);
        require(rotated.samples().stream().anyMatch(s -> s.point().equals(turn) && s.state().contains("facing=south")),
                "Incorrect rotation preview " + rotated);
        edits.confirm(ctx, rotated.id());
        require(world.getBlock(turn).equals(stairs("south")), "Stair rotation drift");
        edits.history(ctx, false);
        var mirrored = ClipboardOps.preview(ctx, sel, paste(0, true, false));
        edits.confirm(ctx, mirrored.id());
        require(world.getBlock(TARGET.add(2, 0, 0)).equals(stairs("west")), "Stair mirror drift");
        edits.history(ctx, false);
        var shift = new Placement(LEFT.add(1, 0, 0), 0, false, false);
        var move = ClipboardOps.preview(ctx, sel, new Request(Mode.MOVE, LEFT, shift, ALL, "dirt"));
        require(!edits.confirm(ctx, move.id()).partial(), "Overlap move failed");
        require(world.getBlock(LEFT).getBlockType() == BlockTypes.DIRT
                && world.getBlock(LEFT.add(1, 0, 0)).equals(stairs("east"))
                && world.getBlock(ORIGIN.add(1, 0, 0)).getBlockType() == BlockTypes.STONE, "Overlap corrupted");
        edits.history(ctx, false);
        require(world.getBlock(LEFT).equals(stairs("east")) && world.getBlock(ORIGIN).getBlockType() == BlockTypes.STONE,
                "Move undo failed");
        var cut = ClipboardOps.preview(ctx, sel, new Request(Mode.CUT, LEFT, shift, ALL, "air"));
        require(world.getBlock(LEFT).equals(stairs("east")), "Cut wrote before confirmation");
        edits.confirm(ctx, cut.id());
        require(world.getBlock(LEFT).getBlockType() == BlockTypes.AIR
                && ClipboardOps.inspect(ctx).origin().equals(LEFT), "Cut did not update clipboard");
        edits.history(ctx, false);
        var stand = new ArmorStand(level, 11.5, 64, 1.5);
        stand.setNoGravity(true);
        require(level.addFreshEntity(stand), "Cannot seed armor stand");
        var extras = new Options(true, true, true);
        var extraInfo = ClipboardOps.copy(ctx, sel, ORIGIN, extras);
        require(extraInfo.biomes() && extraInfo.entities() == 1, "Missing copy flags " + extraInfo);
        // A distant block can be written before its chunk is visible to entity queries.
        // Keep the immediate entity/undo readback in the same tracked chunk as the copied stand.
        var entityTarget = ORIGIN.add(0, 0, 6);
        var withEntity = ClipboardOps.preview(ctx, sel, new Request(Mode.PASTE, null,
                new Placement(entityTarget, 0, false, false), extras, "air"));
        var actual = edits.confirm(ctx, withEntity.id());
        require(!actual.partial(), "Entity paste partial " + actual);
        var targetRegion = new com.sk89q.worldedit.regions.CuboidRegion(world, entityTarget.add(-2, 0, 0),
                entityTarget.add(0, 2, 0));
        var pasted = world.getEntities(targetRegion);
        require(pasted.size() == 1, "Expected one pasted entity, got " + pasted.size());
        var position = pasted.get(0).getLocation().toVector().toBlockPoint();
        require(position.equals(entityTarget.add(-1, 0, 0)), "Incorrect pasted entity position " + position);
        edits.history(ctx, false);
        require(world.getEntities(targetRegion).isEmpty(), "Entity remained after undo");
        System.out.println("CLIPBOARD_CHECK PASS X=98 air skip/overwrite, turn south, mirror west, overlap, cut, entity undo at " + position);
    }
}
