package top.aihmc.voxitect.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.client.EditorView;
import top.aihmc.voxitect.client.ImGuiRenderer;
import top.aihmc.voxitect.client.NativeBundle;
import top.aihmc.voxitect.client.VoxitectScreen;
import top.aihmc.voxitect.client.LocalSession;

import java.io.IOException;

public final class VoxitectClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger(VoxitectClient.class);
    private static final RenderStateDataKey<EditorView.Layer> PREVIEW = RenderStateDataKey.create();
    private ImGuiRenderer renderer;
    private final RemoteLink remote = new RemoteLink();

    @Override
    public void onInitializeClient() {
        remote.register((client, editor) -> {
            if (initRenderer(client)) client.gui.setScreen(VoxitectScreen.remote(renderer, editor));
        });
        KeyMapping open = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.voxitect.open", InputConstants.KEY_Y, KeyMapping.Category.MISC));
        // Vanilla targets the player's line of sight. Only show the viewport hit while editing.
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> !editing());
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            var screen = Minecraft.getInstance().gui.screen();
            context.levelState().setData(PREVIEW, screen instanceof EditorView editor ? editor.layer() : null);
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            var layer = context.levelState().getData(PREVIEW);
            if (layer != null) {
                layer.submit(context.poseStack(), context.submitNodeCollector(), context.levelState().cameraRenderState.pos);
            }
        });
        hideInEditor(VanillaHudElements.CROSSHAIR);
        hideInEditor(VanillaHudElements.HOTBAR);
        hideInEditor(VanillaHudElements.HELD_ITEM_TOOLTIP);
        hideInEditor(VanillaHudElements.SPECTATOR_MENU);
        hideInEditor(VanillaHudElements.SPECTATOR_TOOLTIP);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            remote.tick(client);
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

    private static void hideInEditor(Identifier layer) {
        HudElementRegistry.replaceElement(layer, original -> new HudElement() {
            @Override
            public void update(DeltaTracker delta) {
                original.update(delta);
            }

            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics) {
                if (!editing()) {
                    original.extractRenderState(graphics);
                }
            }
        });
    }

    private static boolean editing() {
        return Minecraft.getInstance().gui.screen() instanceof EditorView;
    }

    private void openEditor(Minecraft client) {
        if (!client.hasSingleplayerServer() || client.isMultiplayerServer()) {
            remote.open(client);
            return;
        }
        var loader = FabricLoader.getInstance();
        var worldEdit = loader.getModContainer("worldedit");
        if (worldEdit.isEmpty()) {
            client.gui.hud.getChat().addClientSystemMessage(Component.translatable("voxitect.requires_worldedit"));
            return;
        }
        var version = worldEdit.get().getMetadata().getVersion();
        var requirements = loader.getModContainer("voxitect").orElseThrow().getMetadata().getDependencies();
        if (requirements.stream().anyMatch(dep -> dep.getModId().equals("worldedit") && !dep.matches(version))) {
            client.gui.hud.getChat().addClientSystemMessage(Component.translatable("voxitect.incompatible_worldedit"));
            return;
        }
        if (initRenderer(client)) LocalEditor.open(client, renderer);
    }

    private boolean initRenderer(Minecraft client) {
        if (renderer == null) {
            var loader = FabricLoader.getInstance();
            try {
                var font = NativeBundle.prepare(loader.getGameDir().resolve(".fabric/voxitect"));
                LOGGER.info("Voxitect native platform {}", NativeBundle.platform());
                renderer = new ImGuiRenderer(client, font);
            } catch (IOException | LinkageError unavailable) {
                LOGGER.error("Cannot initialize Voxitect native UI", unavailable);
                client.gui.hud.getChat().addClientSystemMessage(
                        Component.translatable("voxitect.native_unavailable", unavailable.getMessage()));
                return false;
            }
        }
        return true;
    }

    // Class verification of the actual editor is deferred until the optional mod has been checked.
    private static final class LocalEditor {
        static void open(Minecraft client, ImGuiRenderer renderer) {
            client.gui.setScreen(new VoxitectScreen(renderer, new LocalSession(new IntegratedWorldAccess(client))));
        }
    }
}
