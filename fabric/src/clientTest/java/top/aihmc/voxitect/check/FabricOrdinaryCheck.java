// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

public final class FabricOrdinaryCheck implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        var loader = FabricLoader.getInstance();
        var tick = new OrdinaryCheck().start(loader.isModLoaded("voxitect"), loader.isModLoaded("worldedit"));
        ClientTickEvents.END_CLIENT_TICK.register(tick::accept);
    }
}
