// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Packaged alone, with neither Voxitect nor WorldEdit on this client's mod path. */
public final class OrdinaryCheck implements ClientModInitializer {
    private final long deadline = System.nanoTime() + 120_000_000_000L;
    private int ticks;
    private volatile boolean saved;

    @Override
    public void onInitializeClient() {
        var loader = FabricLoader.getInstance();
        if (loader.isModLoaded("voxitect") || loader.isModLoaded("worldedit")) {
            throw new AssertionError("An ordinary client must not load either editor mod");
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (!client.isRunning()) return;
        if (System.nanoTime() > deadline) throw new AssertionError("Ordinary client did not reach the world");
        if (client.player == null || client.level == null || !client.player.onGround() || client.gui.screen() != null) return;
        if (!client.isMultiplayerServer() || client.hasSingleplayerServer()) throw new AssertionError("Expected a server");
        if (!client.level.getBlockState(client.player.blockPosition().below()).is(Blocks.STONE)) return;
        if (++ticks == 20) {
            Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
                try (image) {
                    image.writeToFile(client.gameDirectory.toPath().resolve("ordinary.png"));
                    saved = true;
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            });
        }
        if (saved) {
            System.out.println("ORDINARY_JOIN PASS " + client.player.getUUID() + " voxitect=false worldedit=false");
            client.stop();
        }
    }
}
