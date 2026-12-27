// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.client.BlockCatalog;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Materials;
import top.aihmc.voxitect.world.Selections;

import static top.aihmc.voxitect.check.SelectionCheck.require;

final class PaletteCheck {
    static void checkClient() {
        var catalog = new BlockCatalog();
        var item = catalog.lookup(PaletteFixture.ID);
        require(item != null && item.hasIcon(), "Missing mod block or inventory item");
        require(catalog.search("vxcheck:").equals(java.util.List.of(item)), "Mod namespace lookup");
        require(item.name().equals("紫梅砖") && catalog.search(item.name()).contains(item),
                "Translated name lookup: " + item.name());
        require(catalog.lookup("oak_stairs[facing=east]").hasIcon(), "Missing state icon");
        require(!catalog.lookup("air").hasIcon(), "Air should not have an item");
        require(catalog.search("").getFirst().id().equals("minecraft:stone"), "Inventory order changed");
        System.out.println("PALETTE_REGISTRY PASS " + item.id() + " " + item.name() + ", total " + catalog.search("").size());
    }

    static void checkServer(EditContext ctx) throws Exception {
        var p = BlockVector3.at(2, 8, 1);
        var selection = Selections.apply(ctx, new Box(p, p));
        var old = ctx.world().getFullBlock(p);
        var fill = new Materials.Request(Materials.Mode.FILL, "", PaletteFixture.ID, "", false);
        var preview = Materials.preview(ctx, selection, fill);
        var result = ctx.edits().confirm(ctx, preview.id());
        require(!result.partial() && ctx.world().getBlock(p).getBlockType().id().equals(PaletteFixture.ID),
                "Mod block write failed");
        ctx.edits().history(ctx, false);
        require(ctx.world().getFullBlock(p).equals(old), "Mod block undo failed");
        System.out.println("PALETTE_EDIT PASS real modded state write + undo");
    }
}
