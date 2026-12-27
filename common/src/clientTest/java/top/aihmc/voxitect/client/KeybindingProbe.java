// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import top.aihmc.voxitect.client.EditorKeybindings.Action;

/** Drives the editor menu and modal in an isolated 1280 x 720 SDK instance. */
public final class KeybindingProbe extends RemoteProbe {
    private static final int CONTROL = GLFW.GLFW_MOD_CONTROL;

    public boolean local(Minecraft client) {
        if (!saving.isDone()) return false;
        saving.join();
        return check(client, false);
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        return check(client, true);
    }

    private boolean check(Minecraft client, boolean remote) {
        var camera = ((EditorView) client.screen).camera();
        int menu = remote ? 118 : 229;
        switch (step) {
            case 0 -> {
                require(!camera.design.open && "V".equals(Action.DESIGN.key()), "Expected initial bindings");
                move(client, new GizmoProjection.Point(menu, 13));
            }
            case 1, 4, 7, 13 -> button(client, true);
            case 2, 5, 8, 14 -> button(client, false);
            case 3 -> move(client, new GizmoProjection.Point(menu + 24, 40));
            case 6 -> {
                capture(client, "keybindings");
                move(client, new GizmoProjection.Point(630, 252));
            }
            case 9 -> key(client, InputConstants.KEY_B, 'b', 0);
            case 10 -> {
                capture(client, "key-conflict");
                key(client, InputConstants.KEY_K, 'k', CONTROL);
            }
            case 11 -> {
                require("V".equals(Action.DESIGN.key()) && !camera.design.open, "Draft leaked into editor");
                move(client, new GizmoProjection.Point(862, 557));
            }
            case 12 -> capture(client, "key-draft");
            case 15 -> {
                require("Ctrl+K".equals(Action.DESIGN.key()), "Conflict or save did not respect the new binding");
                require("B".equals(Action.OVERHEAD.key()), "Conflicting binding was overwritten");
                try {
                    var path = client.gameDirectory.toPath().resolve("config/voxitect/keybindings.json");
                    require(Files.readString(path).contains("Ctrl+K"), "Binding not persisted");
                } catch (IOException e) {
                    throw new AssertionError(e);
                }
                key(client, InputConstants.KEY_V, 'v', 0);
            }
            case 16 -> {
                require(!camera.design.open, "Old binding still active");
                key(client, InputConstants.KEY_K, 'k', CONTROL);
            }
            case 17 -> {
                require(camera.design.open, "New binding did not open architectural tools");
                capture(client, "key-applied");
            }
            default -> {
                System.out.println("KEYBINDINGS PASS menu conflict draft save rebind");
                return true;
            }
        }
        next(3);
        return false;
    }
}
