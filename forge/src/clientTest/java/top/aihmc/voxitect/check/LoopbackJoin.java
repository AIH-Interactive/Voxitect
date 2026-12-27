// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.util.function.Consumer;

/** Route the SDK through the game's regular Connect screen after Forge has finished loading. */
final class LoopbackJoin {
    private final int port = Integer.getInteger("voxitect.test.port", 0);
    private final Consumer<Minecraft> tick;
    private boolean started;

    LoopbackJoin(Consumer<Minecraft> tick) {
        this.tick = tick;
    }

    void accept(Minecraft client) {
        if (port != 0 && !started && client.getOverlay() == null && client.screen instanceof TitleScreen title) {
            started = true;
            var address = "127.0.0.1:" + port;
            System.out.println("SDK_JOIN " + address);
            ConnectScreen.startConnecting(title, client, ServerAddress.parseString(address),
                    new ServerData("Voxitect SDK", address, false), false);
            return;
        }
        if (started && client.screen instanceof DisconnectedScreen disconnected) {
            throw new AssertionError("SDK connection closed: " + disconnected.getNarrationMessage().getString());
        }
        tick.accept(client);
    }
}
