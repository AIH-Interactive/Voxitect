// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import top.aihmc.voxitect.client.EditorClient;
import top.aihmc.voxitect.client.EditorView;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.platform.IntegratedWorldAccess;
import top.aihmc.voxitect.world.WorldAccess;

public final class VoxitectClient extends EditorClient {
    VoxitectClient(IEventBus modBus) {
        super(ModList.get().isLoaded("worldedit"), FMLPaths.GAMEDIR.get().resolve(".forge/voxitect"),
                FMLPaths.CONFIGDIR.get());
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(open));
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> connected(event.getPlayer().connection));
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> connected(null));
        bus.addListener(this::clientTick);
        bus.addListener(this::onShutdown);
        bus.addListener(this::hideHud);
        VoxitectMod.CHANNEL.addListener(this::handle);
    }

    private void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) tick(Minecraft.getInstance());
    }

    private void onShutdown(GameShuttingDownEvent event) {
        var client = Minecraft.getInstance();
        if (client.screen instanceof EditorView) client.setScreen(null);
        close();
    }

    private void hideHud(RenderGuiOverlayEvent.Pre event) {
        if (!(Minecraft.getInstance().screen instanceof EditorView)) return;
        var id = event.getOverlay().id();
        if (id.equals(VanillaGuiOverlay.HOTBAR.id()) || id.equals(VanillaGuiOverlay.ITEM_NAME.id())
                || id.equals(VanillaGuiOverlay.CROSSHAIR.id())) event.setCanceled(true);
    }

    private void handle(NetworkEvent.ServerCustomPayloadEvent event) {
        var context = event.getSource().get();
        if (context.getDirection() != NetworkDirection.PLAY_TO_CLIENT) return;
        context.setPacketHandled(true);
        var payload = BridgePayload.copy(event.getPayload());
        context.enqueueWork(() -> {
            var client = Minecraft.getInstance();
            var connection = client.getConnection();
            if (connection != null && connection.getConnection() == context.getNetworkManager()) {
                receive(client, payload);
            }
        });
    }

    @Override
    protected WorldAccess localWorld(Minecraft client) {
        return new IntegratedWorldAccess(client);
    }

    @Override
    protected boolean canSend(ClientPacketListener connection) {
        return VoxitectMod.hasChannel(connection.getConnection());
    }

    @Override
    protected void send(BridgePayload payload) {
        Minecraft.getInstance().getConnection().send(new ServerboundCustomPayloadPacket(BridgePayload.ID, payload.buffer()));
    }
}
