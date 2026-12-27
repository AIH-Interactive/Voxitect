// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

final class PaletteFixture {
    static final String ID = "vxcheck:plum_tile";

    private PaletteFixture() {}

    static void register(IEventBus bus) {
        if (!"palette".equals(System.getProperty("voxitect.test.story"))) return;
        var blocks = DeferredRegister.createBlocks("vxcheck");
        var items = DeferredRegister.createItems("vxcheck");
        var tile = blocks.register("plum_tile", () -> new Block(BlockBehaviour.Properties.of().noLootTable()));
        items.registerSimpleBlockItem(tile);
        blocks.register(bus);
        items.register(bus);
    }
}
