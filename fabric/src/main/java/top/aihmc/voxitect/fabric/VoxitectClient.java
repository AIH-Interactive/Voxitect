// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.C2SPlayChannelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import top.aihmc.voxitect.client.EditorClient;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.platform.IntegratedWorldAccess;
import top.aihmc.voxitect.world.WorldAccess;

public final class VoxitectClient extends EditorClient implements ClientModInitializer {
    public VoxitectClient() {
        super(FabricLoader.getInstance().isModLoaded("worldedit"),
                FabricLoader.getInstance().getGameDir().resolve(".fabric/voxitect"),
                FabricLoader.getInstance().getConfigDir());
    }

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(open);
        ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> connected(listener));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> connected(null));
        C2SPlayChannelEvents.UNREGISTER.register((listener, sender, client, ids) -> {
            if (ids.contains(BridgePayload.TYPE.id())) connected(listener);
        });
        ClientPlayNetworking.registerGlobalReceiver(BridgePayload.TYPE,
                (payload, context) -> receive(context.client(), payload));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> close());
    }

    @Override
    protected WorldAccess localWorld(Minecraft client) {
        return new IntegratedWorldAccess(client);
    }

    @Override
    protected boolean canSend(ClientPacketListener connection) {
        return ClientPlayNetworking.canSend(BridgePayload.TYPE);
    }

    @Override
    protected void send(BridgePayload payload) {
        ClientPlayNetworking.send(payload);
    }
}
