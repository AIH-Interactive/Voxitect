// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

@Mod("ordinary_join_check")
public final class ForgeOrdinaryCheck {
    public ForgeOrdinaryCheck() {
        var mods = ModList.get();
        var tick = new LoopbackJoin(new OrdinaryCheck().start(mods.isLoaded("voxitect"), mods.isLoaded("worldedit")));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) tick.accept(Minecraft.getInstance());
        });
    }
}
