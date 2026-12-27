// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/** Packaged alone, with neither Voxitect nor WorldEdit on this client's mod path. */
public final class OrdinaryCheck {
    private final long deadline = System.nanoTime() + 120_000_000_000L;
    private int ticks;
    private volatile boolean saved;

    public Consumer<Minecraft> start(boolean voxitect, boolean worldEdit) {
        if (voxitect || worldEdit) {
            throw new AssertionError("An ordinary client must not load either editor mod");
        }
        return this::tick;
    }

    private void tick(Minecraft client) {
        if (!client.isRunning()) return;
        if (System.nanoTime() > deadline) throw new AssertionError("Ordinary client did not reach the world");
        if (client.player == null || client.level == null || !client.player.onGround() || client.screen != null) return;
        if (client.isLocalServer()) throw new AssertionError("Expected a server");
        if (!client.level.getBlockState(client.player.blockPosition().below()).is(Blocks.STONE)) return;
        if (++ticks == 20) {
            try (var image = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
                image.writeToFile(client.gameDirectory.toPath().resolve("ordinary.png"));
                saved = true;
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
        if (saved) {
            System.out.println("ORDINARY_JOIN PASS " + client.player.getUUID() + " voxitect=false worldedit=false");
            client.stop();
        }
    }
}
