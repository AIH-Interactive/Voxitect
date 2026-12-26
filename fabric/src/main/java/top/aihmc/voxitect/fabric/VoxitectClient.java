package top.aihmc.voxitect.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import top.aihmc.voxitect.client.ImGuiRenderer;
import top.aihmc.voxitect.client.VoxitectScreen;

public final class VoxitectClient implements ClientModInitializer {
    private ImGuiRenderer renderer;

    @Override
    public void onInitializeClient() {
        KeyMapping open = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.voxitect.open", InputConstants.KEY_Y, KeyMapping.Category.MISC));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (open.consumeClick()) {
                if (client.gui.screen() == null && client.player != null) {
                    openEditor(client);
                }
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (renderer != null) {
                renderer.close();
            }
        });
    }

    private void openEditor(Minecraft client) {
        if (!client.hasSingleplayerServer() || client.isMultiplayerServer()) {
            client.player.sendOverlayMessage(Component.translatable("voxitect.singleplayer_only"));
            return;
        }
        if (renderer == null) {
            renderer = new ImGuiRenderer(client);
        }
        client.gui.setScreen(new VoxitectScreen(renderer, new IntegratedWorldAccess(client)));
    }
}
