// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import top.aihmc.voxitect.client.PairProbe;
import top.aihmc.voxitect.client.PermissionProbe;
import top.aihmc.voxitect.client.ProxyProbe;
import top.aihmc.voxitect.client.ReloadProbe;
import top.aihmc.voxitect.client.RemoteProbe;
import top.aihmc.voxitect.client.VoxitectScreen;

import java.io.IOException;
import java.io.UncheckedIOException;

final class RemoteCheck {
    private final long deadline = System.nanoTime() + 180_000_000_000L;
    private final String story = System.getProperty("voxitect.test.story");
    private final RemoteProbe probe = RemoteProbe.scenario(story);
    private final String refusal = switch (story) {
        case "absent" -> "该服务器未提供 Voxitect Bridge";
        case "denied" -> "没有 voxitect.use 权限";
        default -> null;
    };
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
        if (requested && !saved && probe instanceof PermissionProbe permissions && client.gui.screen() == null
                && permissions.reopen()) {
            requested = false;
        }
        if (requested && !saved && probe instanceof ReloadProbe reload && client.gui.screen() == null
                && reload.reopen()) {
            requested = false;
        }
        if (requested && !saved && probe instanceof ProxyProbe proxy && client.gui.screen() == null
                && proxy.reopen(client)) {
            requested = false;
        }
        if (!saved && !client.player.onGround()) return;
        if (requested) {
            if (refusal != null && !captured) {
                if (client.gui.screen() != null) throw new AssertionError("Unauthorized screen opened");
                if (story.equals("absent") ? !overlayMatches(client) : !NativeCheck.chatContains(client, refusal)) {
                    throw new AssertionError("Missing feedback: " + refusal);
                }
                System.out.println("REFUSAL PASS " + story + " " + refusal);
                capture(client);
                return;
            }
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
                capture(client);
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
        var key = new KeyEvent(InputConstants.KEY_Y, 'y', 0);
        GameInput.keyboard(client).press(client.getWindow().handle(), 1, key);
        GameInput.keyboard(client).press(client.getWindow().handle(), 0, key);
        requested = true;
        waitTicks = refusal != null ? 20 : switch (story) {
            case "pairone", "pairtwo", "languest", "transfer", "permissions", "remotereload" -> 35;
            default -> 250;
        };
    }

    private boolean overlayMatches(Minecraft client) {
        var hud = client.gui.hud;
        try {
            var field = hud.getClass().getDeclaredField("overlayMessageString");
            field.setAccessible(true);
            return field.get(hud) instanceof Component message && message.getString().equals(refusal);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot inspect the in-game message", failure);
        }
    }

    private void capture(Minecraft client) {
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
}
