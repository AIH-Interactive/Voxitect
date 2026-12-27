// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import top.aihmc.voxitect.check.mixin.ChatMessages;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;
import java.util.UUID;

/** The optional-dependency scenario must itself be loadable without any WorldEdit classes. */
public final class NativeCheck {
    private enum Step { CREATE, OPEN, CHAT, CAPTURE }

    private Step step = Step.CREATE;
    private long deadline;
    private int waitTicks;
    private volatile boolean saved;

    public Consumer<Minecraft> start(boolean installed) {
        if (Boolean.getBoolean("voxitect.test.remote")) {
            return RemoteCheck.start(installed);
        }
        if (!"optional".equals(System.getProperty("voxitect.test.story"))) {
            return new GraphicsCheck().start();
        }
        if (installed) {
            throw new AssertionError("This check requires a real client without WorldEdit");
        }
        deadline = System.nanoTime() + 180_000_000_000L;
        return this::advance;
    }

    private void advance(Minecraft client) {
        if (!client.isRunning()) {
            return;
        }
        if (System.nanoTime() > deadline) {
            throw new AssertionError("Timeout at " + step);
        }
        if (!client.isGameLoadFinished() || client.getOverlay() != null || waitTicks-- > 0) {
            return;
        }
        switch (step) {
            case CREATE -> {
                var backend = GameInput.backend();
                if (!backend.equalsIgnoreCase(System.getProperty("voxitect.test.backend"))) {
                    throw new AssertionError(backend);
                }
                var id = "Voxitect-optional-" + UUID.randomUUID();
                var settings = new LevelSettings(id, GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new net.minecraft.world.level.GameRules(),
                        WorldDataConfiguration.DEFAULT);
                step = Step.OPEN;
                client.createWorldOpenFlows().createFreshLevel(id, settings, new WorldOptions(4815L, false, false),
                        registries -> registries.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), client.screen);
            }
            case OPEN -> {
                if (client.player == null || client.screen != null || !client.player.onGround()) {
                    return;
                }
                GameInput.keyboard(client).press(client.getWindow().getWindow(), InputConstants.KEY_Y, 'y', 1, 0);
                GameInput.keyboard(client).press(client.getWindow().getWindow(), InputConstants.KEY_Y, 'y', 0, 0);
                step = Step.CHAT;
                waitTicks = 8;
            }
            case CHAT -> {
                if (client.screen != null || !client.mouseHandler.isMouseGrabbed() || !hasMessage(client)) {
                    throw new AssertionError("Expected chat feedback with game input preserved");
                }
                step = Step.CAPTURE;
                try (var image = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
                    image.writeToFile(client.gameDirectory.toPath().resolve("optional.png"));
                    saved = true;
                } catch (IOException error) {
                    throw new UncheckedIOException(error);
                }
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
        var chat = (ChatMessages) (Object) client.gui.getChat();
        return chat.voxitectCheck$messages().stream()
                .anyMatch(line -> line.content().getString().contains(expected));
    }
}
