// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

final class PaletteFixture {
    static final String ID = "vxcheck:plum_tile";

    private PaletteFixture() {}

    static void register(RegisterEvent event) {
        if (!"palette".equals(System.getProperty("voxitect.test.story"))) return;
        var id = new ResourceLocation(ID);
        event.register(ForgeRegistries.Keys.BLOCKS, id, () -> new Block(BlockBehaviour.Properties.of().noLootTable()));
        event.register(ForgeRegistries.Keys.ITEMS, id,
                () -> new BlockItem(ForgeRegistries.BLOCKS.getValue(id), new Item.Properties()));
    }
}
