// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "voxitect", dist = Dist.CLIENT)
public final class NeoNativeCheck {
    public NeoNativeCheck(IEventBus bus) {
        PaletteFixture.register(bus);
        var mods = ModList.get();
        var tick = new NativeCheck().start(mods.isLoaded("worldedit"));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> tick.accept(Minecraft.getInstance()));
    }
}
