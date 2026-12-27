// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;

/** The optional-dependency scenario must itself be loadable without any WorldEdit classes. */
public final class NativeCheck implements ClientModInitializer {
    private enum Step { CREATE, OPEN, CHAT, CAPTURE }

    private Step step = Step.CREATE;
    private long deadline;
    private int waitTicks;
    private volatile boolean saved;

    @Override
    public void onInitializeClient() {
        if (Boolean.getBoolean("voxitect.test.remote")) {
            RemoteCheck.start();
            return;
        }
        if (!"optional".equals(System.getProperty("voxitect.test.story"))) {
            new GraphicsCheck().onInitializeClient();
            return;
        }
        if (FabricLoader.getInstance().isModLoaded("worldedit")) {
            throw new AssertionError("This check requires a real client without WorldEdit");
        }
        deadline = System.nanoTime() + 180_000_000_000L;
        ClientTickEvents.END_CLIENT_TICK.register(this::advance);
    }

    private void advance(Minecraft client) {
        if (!client.isRunning()) {
            return;
        }
        if (System.nanoTime() > deadline) {
            throw new AssertionError("Timeout at " + step);
        }
        if (!client.isGameLoadFinished() || client.gui.overlay() != null || waitTicks-- > 0) {
            return;
        }
        switch (step) {
            case CREATE -> {
                var backend = RenderSystem.getDevice().getDeviceInfo().backendName();
                if (!backend.equalsIgnoreCase(System.getProperty("voxitect.test.backend"))) {
                    throw new AssertionError(backend);
                }
                var id = "Voxitect-optional-" + UUID.randomUUID();
                var settings = new LevelSettings(id, GameType.CREATIVE,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                        true, WorldDataConfiguration.DEFAULT);
                step = Step.OPEN;
                client.createWorldOpenFlows().createFreshLevel(id, settings, new WorldOptions(4815L, false, false),
                        WorldPresets::createTestWorldDimensions, client.gui.screen());
            }
            case OPEN -> {
                if (client.player == null || client.gui.screen() != null || !client.player.onGround()) {
                    return;
                }
                var key = new KeyEvent(InputConstants.KEY_Y, 'y', 0);
                GameInput.keyboard(client).press(client.getWindow().handle(), 1, key);
                GameInput.keyboard(client).press(client.getWindow().handle(), 0, key);
                step = Step.CHAT;
                waitTicks = 8;
            }
            case CHAT -> {
                if (client.gui.screen() != null || !client.mouseHandler.isMouseGrabbed() || !hasMessage(client)) {
                    throw new AssertionError("Expected chat feedback with game input preserved");
                }
                step = Step.CAPTURE;
                Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
                    try (image) {
                        image.writeToFile(client.gameDirectory.toPath().resolve("optional.png"));
                        saved = true;
                    } catch (IOException error) {
                        throw new UncheckedIOException(error);
                    }
                });
            }
            case CAPTURE -> {
                if (saved) {
                    System.out.println("OPTIONAL_CHECK PASS WorldEdit absent, chat visible, no editor, game input preserved");
                    client.stop();
                }
            }
        }
    }

    private static boolean hasMessage(Minecraft client) {
        String expected = Component.translatable("voxitect.requires_worldedit").getString();
        return expected.contains("WorldEdit") && chatContains(client, expected);
    }

    static boolean chatContains(Minecraft client, String expected) {
        var snapshot = client.gui.hud.getChat().storeState();
        try {
            var messages = snapshot.getClass().getDeclaredField("messages");
            messages.setAccessible(true);
            return ((List<?>) messages.get(snapshot)).stream()
                    .anyMatch(item -> item instanceof GuiMessage line && line.content().getString().contains(expected));
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Cannot inspect native chat snapshot", error);
        }
    }
}
