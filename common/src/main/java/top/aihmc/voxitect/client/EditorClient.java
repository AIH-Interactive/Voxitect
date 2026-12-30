// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.world.WorldAccess;

import java.io.IOException;
import java.nio.file.Path;

/** The loader supplies channel registration and the local WorldEdit adapter. */
public abstract class EditorClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(EditorClient.class);
    protected final KeyMapping open = new KeyMapping("key.voxitect.open", InputConstants.KEY_Y, KeyMapping.CATEGORY_MISC);
    private final RemoteLink remote = new RemoteLink(this);
    private final boolean installed;
    private final Path nativeRoot;
    private final Path config;
    private ImGuiRenderer renderer;

    protected EditorClient(boolean installed, Path nativeRoot, Path config) {
        this.installed = installed;
        this.nativeRoot = nativeRoot;
        this.config = config;
    }

    protected abstract WorldAccess localWorld(Minecraft client);

    protected abstract boolean canSend(ClientPacketListener connection);

    protected abstract void send(BridgePayload payload);

    final Path blueprintRoot() {
        return installed ? LocalEditor.schematics() : config.resolve("voxitect/blueprints");
    }

    final void show(Minecraft client, RemoteEditor editor) {
        if (initRenderer(client)) client.setScreen(VoxitectScreen.remote(renderer, editor));
    }

    public final void connected(ClientPacketListener connection) {
        remote.reset(connection);
    }

    public final void receive(Minecraft client, BridgePayload payload) {
        remote.accept(client, payload);
    }

    public final void tick(Minecraft client) {
        remote.tick(client);
        while (open.consumeClick()) {
            if (client.screen == null && client.player != null) openEditor(client);
        }
    }

    public final void close() {
        if (renderer != null) renderer.close();
    }

    private void openEditor(Minecraft client) {
        if (!client.hasSingleplayerServer() || client.getSingleplayerServer().isPublished()) {
            remote.open(client);
            return;
        }
        if (!installed) {
            client.gui.getChat().addMessage(Component.translatable("voxitect.requires_worldedit"));
            return;
        }
        if (initRenderer(client)) LocalEditor.open(client, renderer, localWorld(client), this);
    }

    private boolean initRenderer(Minecraft client) {
        if (renderer == null) {
            try {
                var font = NativeBundle.prepare(nativeRoot);
                LOGGER.info("Voxitect native platform {}", NativeBundle.platform());
                renderer = new ImGuiRenderer(client, font);
            } catch (IOException | LinkageError unavailable) {
                LOGGER.error("Cannot initialize Voxitect native UI", unavailable);
                client.gui.getChat().addMessage(
                        Component.translatable("voxitect.native_unavailable", unavailable.getMessage()));
                return false;
            }
        }
        return true;
    }

    // Class verification of the actual editor is deferred until the optional mod has been checked.
    private static final class LocalEditor {
        static Path schematics() {
            var we = com.sk89q.worldedit.WorldEdit.getInstance();
            return we.getWorkingDirectoryPath(we.getConfiguration().saveDir);
        }

        static void open(Minecraft client, ImGuiRenderer renderer, WorldAccess world, EditorClient platform) {
            var session = new LocalSession(world);
            session.extensions.sender = message -> platform.send(new BridgePayload(message.encode()));
            client.setScreen(new VoxitectScreen(renderer, session));
        }
    }
}
