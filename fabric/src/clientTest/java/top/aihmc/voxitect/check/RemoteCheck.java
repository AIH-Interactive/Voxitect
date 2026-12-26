package top.aihmc.voxitect.check;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.client.RemoteScreen;

final class RemoteCheck {
    private final long deadline = System.nanoTime() + 180_000_000_000L;
    private boolean done;

    static void start() {
        if (FabricLoader.getInstance().isModLoaded("worldedit")) {
            throw new AssertionError("Expected no WorldEdit on client");
        }
        ClientTickEvents.END_CLIENT_TICK.register(new RemoteCheck()::tick);
    }

    private void tick(Minecraft client) {
        if (done || !client.isRunning()) return;
        if (System.nanoTime() > deadline) throw new AssertionError("Remote login timed out");
        if (client.player == null || client.gui.screen() != null || !client.player.onGround()) return;
        if (client.hasSingleplayerServer() || !client.isMultiplayerServer()) {
            throw new AssertionError("A real remote server connection is required");
        }
        // Resolve the complete UI entry signature on an installation with no WE classes.
        if (RemoteScreen.class.getConstructors().length == 0) throw new AssertionError("Missing editor");
        RemoteScreen.class.getDeclaredMethods();
        System.out.println("REMOTE_LINK PASS " + client.player.getUUID());
        done = true;
        client.stop();
    }
}
