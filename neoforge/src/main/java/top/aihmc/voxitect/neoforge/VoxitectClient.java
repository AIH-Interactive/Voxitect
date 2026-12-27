// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.neoforge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import top.aihmc.voxitect.client.EditorClient;
import top.aihmc.voxitect.client.EditorView;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.platform.IntegratedWorldAccess;
import top.aihmc.voxitect.world.WorldAccess;

@Mod(value = "voxitect", dist = Dist.CLIENT)
public final class VoxitectClient extends EditorClient {
    private static VoxitectClient instance;

    public VoxitectClient(IEventBus modBus) {
        super(ModList.get().isLoaded("worldedit"), FMLPaths.GAMEDIR.get().resolve(".neoforge/voxitect"),
                FMLPaths.CONFIGDIR.get());
        instance = this;
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(open));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> connected(event.getPlayer().connection));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> connected(null));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(this::onShutdown);
        NeoForge.EVENT_BUS.addListener(this::hideHud);
    }

    private void onShutdown(GameShuttingDownEvent event) {
        // NeoForge posts this from Minecraft.stop(). The current tick can still render its screen.
        var client = Minecraft.getInstance();
        if (client.screen instanceof EditorView) client.setScreen(null);
        close();
    }

    private void hideHud(RenderGuiLayerEvent.Pre event) {
        if (!(Minecraft.getInstance().screen instanceof EditorView)) return;
        var layer = event.getName();
        if (layer.equals(VanillaGuiLayers.HOTBAR) || layer.equals(VanillaGuiLayers.SELECTED_ITEM_NAME)
                || layer.equals(VanillaGuiLayers.SPECTATOR_TOOLTIP)) event.setCanceled(true);
    }

    static void handle(BridgePayload payload, IPayloadContext context) {
        var client = Minecraft.getInstance();
        if (client.getConnection() == context.listener()) instance.receive(client, payload);
    }

    @Override
    protected WorldAccess localWorld(Minecraft client) {
        return new IntegratedWorldAccess(client);
    }

    @Override
    protected boolean canSend(ClientPacketListener connection) {
        return connection.hasChannel(BridgePayload.TYPE);
    }

    @Override
    protected void send(BridgePayload payload) {
        Minecraft.getInstance().getConnection().send(payload);
    }
}
