package top.aihmc.voxitect.check;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.KeyEvent;
import top.aihmc.voxitect.client.PairProbe;
import top.aihmc.voxitect.client.ProxyProbe;
import top.aihmc.voxitect.client.RemoteProbe;
import top.aihmc.voxitect.client.VoxitectScreen;

import java.io.IOException;
import java.io.UncheckedIOException;

final class RemoteCheck {
    private final long deadline = System.nanoTime() + 180_000_000_000L;
    private final String story = System.getProperty("voxitect.test.story");
    private final RemoteProbe probe = RemoteProbe.scenario(story);
    private boolean done;
    private int waitTicks = 15;
    private boolean requested;
    private boolean captured;
    private volatile boolean saved;

    static void start() {
        if (FabricLoader.getInstance().isModLoaded("worldedit")) {
            throw new AssertionError("Expected no WorldEdit on client");
        }
        ClientTickEvents.END_CLIENT_TICK.register(new RemoteCheck()::tick);
    }

    private void tick(Minecraft client) {
        if (done || !client.isRunning()) return;
        if (System.nanoTime() > deadline) throw new AssertionError("Remote login timed out");
        if (client.player == null || waitTicks-- > 0) return;
        if (requested && !saved && probe instanceof PairProbe pair && client.gui.screen() == null) {
            if (pair.reopen()) requested = false;
            else if (pair.changedWorld(client)) saved = true;
        }
        if (requested && !saved && probe instanceof ProxyProbe proxy && client.gui.screen() == null
                && proxy.reopen(client)) {
            requested = false;
        }
        if (!saved && !client.player.onGround()) return;
        if (requested) {
            if (story.equals("bridgematrix") && client.gui.screen() == null && !saved) {
                System.out.println("BRIDGE_CLIENT refused: no editor opened");
                done = true;
                client.stop();
                return;
            }
            if (saved) {
                System.out.println("REMOTE_UI PASS " + story);
                done = true;
                client.stop();
            } else if (client.gui.screen() instanceof VoxitectScreen screen && screen.isRemote() && !captured) {
                if (!screen.hideSelf()) throw new AssertionError("Remote editor should hide local player");
                if (probe != null) {
                    saved = probe.tick(client, screen);
                    return;
                }
                captured = true;
                Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
                    try (image) {
                        image.writeToFile(client.gameDirectory.toPath().resolve(story + ".png"));
                        saved = true;
                    } catch (IOException io) {
                        throw new UncheckedIOException(io);
                    }
                });
            }
            return;
        }
        if (client.gui.screen() != null) return;
        if (client.hasSingleplayerServer() || !client.isMultiplayerServer()) {
            throw new AssertionError("A real remote server connection is required");
        }
        // Resolve the complete UI entry signature on an installation with no WE classes.
        if (VoxitectScreen.class.getConstructors().length == 0) throw new AssertionError("Missing editor");
        VoxitectScreen.class.getDeclaredMethods();
        System.out.println("REMOTE_LINK PASS " + client.player.getUUID());
        if (!story.equals("link")) {
            var key = new KeyEvent(InputConstants.KEY_Y, 'y', 0, false);
            client.keyboardHandler.keyPress(client.getWindow().handle(), 1, key);
            client.keyboardHandler.keyPress(client.getWindow().handle(), 0, key);
            requested = true;
            waitTicks = probe instanceof PairProbe || probe instanceof ProxyProbe ? 35 : 250;
            return;
        }
        done = true;
        client.stop();
    }
}
