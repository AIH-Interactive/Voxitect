package top.aihmc.voxitect.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs on both physical sides. Keep this entire path independent of UI and optional engine classes. */
public final class VoxitectMod implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger(VoxitectMod.class);

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(BridgePayload.TYPE, BridgePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BridgePayload.TYPE, BridgePayload.CODEC);
        FabricHost.register();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            var engine = FabricLoader.getInstance().getModContainer("worldedit");
            LOGGER.info("Voxitect server={} WorldEdit={}", server.isDedicatedServer() ? "dedicated" : "integrated",
                    engine.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("absent"));
        });
    }
}
