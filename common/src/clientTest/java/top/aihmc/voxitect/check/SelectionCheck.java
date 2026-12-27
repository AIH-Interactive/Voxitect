// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import com.sk89q.worldedit.extension.platform.permission.ActorSelectorLimits;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockTypes;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Selections;

/** Executed only in the native test client's isolated world, on its server thread. */
public final class SelectionCheck {
    public static final BlockVector3 A = BlockVector3.at(-42, 64, -18);
    public static final BlockVector3 B = BlockVector3.at(-40, 65, -15);
    public static final Box BOX = new Box(A, B);

    public static void require(boolean valid, String message) {
        if (!valid) {
            throw new IllegalStateException(message);
        }
    }

    public static BlockState stairs(String facing) {
        var property = BlockTypes.OAK_STAIRS.getProperty("facing");
        return BlockTypes.OAK_STAIRS.getDefaultState().with(property, property.getValueFor(facing));
    }

    public static Selections.Snapshot fixture(EditContext ctx) throws Exception {
        var selected = Selections.apply(ctx, BOX);
        int i = 0;
        try (var edit = ctx.session().createEditSession(ctx.actor())) {
            for (var p : ctx.session().getSelection(ctx.world())) {
                edit.setBlock(p, i < 4 ? stairs("east") : i < 10 ? stairs("west") : BlockTypes.AIR.getDefaultState());
                i++;
            }
        }
        return selected;
    }

    public static void run(EditContext ctx) throws Exception {
        var selector = new CuboidRegionSelector(ctx.world());
        selector.selectSecondary(A, ActorSelectorLimits.forActor(ctx.actor()));
        ctx.session().setRegionSelector(ctx.world(), selector);
        var incomplete = Selections.read(ctx);
        require(A.equals(incomplete.partial()) && incomplete.bounds() == null, "Spurious primary point");
        require(Selections.apply(ctx, new Box(A, A)).info().selectedVolume() == 1, "Negative single block");
        var reversed = Selections.apply(ctx, new Box(B, A));
        require(reversed.info().selectedVolume() == 24 && reversed.bounds().first().equals(B), "Reverse box");
        var selected = fixture(ctx);
        require(ctx.session().getSelection(ctx.world()).getMinimumPoint().equals(A), "WorldEdit selection mismatch");
        var stats = Selections.analyze(ctx, selected);
        require(stats.types().contains(new Selections.Row("minecraft:oak_stairs", 10)), "Type distribution " + stats);
        require(stats.states().contains(new Selections.Row(stairs("east").getAsString(), 4))
                && stats.states().contains(new Selections.Row(stairs("west").getAsString(), 6)), "State rows " + stats);
        Selections.apply(ctx, BOX.shift(BlockVector3.at(4, 0, 0)));
        try {
            Selections.analyze(ctx, selected);
            throw new IllegalStateException("Stale analysis allowed");
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains("选区"), expected.getMessage());
        }
        require(ctx.world().getBlock(A).equals(stairs("east")), "Moving selection moved blocks");
        Selections.apply(ctx, BOX);
        System.out.println("SELECTION_CHECK PASS partial, negative 1, reversed 24, east 4, west 6, stale rejected");
    }
}
