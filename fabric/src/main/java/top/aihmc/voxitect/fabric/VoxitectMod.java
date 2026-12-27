// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.platform.BridgePayload;

/** Runs on both physical sides. Keep this entire path independent of UI and optional engine classes. */
public final class VoxitectMod implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger(VoxitectMod.class);

    @Override
    public void onInitialize() {
        var loader = FabricLoader.getInstance();
        boolean installed = loader.isModLoaded("worldedit");
        if (!installed && loader.getEnvironmentType() == EnvType.SERVER) {
            throw new IllegalStateException("Voxitect requires WorldEdit on a dedicated server. Install WorldEdit in mods/.");
        }
        PayloadTypeRegistry.playC2S().register(BridgePayload.TYPE, BridgePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(BridgePayload.TYPE, BridgePayload.CODEC);
        FabricHost.register(installed);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            var engine = loader.getModContainer("worldedit");
            LOGGER.info("Voxitect server={} WorldEdit={}", server.isDedicatedServer() ? "dedicated" : "integrated",
                    engine.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("absent"));
        });
    }
}
