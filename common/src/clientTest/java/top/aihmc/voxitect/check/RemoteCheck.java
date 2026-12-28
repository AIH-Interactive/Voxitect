// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import top.aihmc.voxitect.client.ModPermissionProbe;
import top.aihmc.voxitect.client.PairProbe;
import top.aihmc.voxitect.client.PermissionProbe;
import top.aihmc.voxitect.client.ProxyProbe;
import top.aihmc.voxitect.client.ReloadProbe;
import top.aihmc.voxitect.client.RemoteProbe;
import top.aihmc.voxitect.client.VoxitectScreen;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

final class RemoteCheck {
    private final long deadline = System.nanoTime() + 180_000_000_000L;
    private final String story = System.getProperty("voxitect.test.story");
    private RemoteProbe probe = RemoteProbe.scenario(story);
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

    static Consumer<Minecraft> start(boolean installed) {
        if (installed) {
            throw new AssertionError("Expected no WorldEdit on client");
        }
        return new RemoteCheck()::tick;
    }

    private void tick(Minecraft client) {
        if (done || !client.isRunning()) return;
        if (System.nanoTime() > deadline) throw new AssertionError("Remote login timed out");
        if (client.player == null || waitTicks-- > 0) return;
        if (requested && !saved && probe instanceof PairProbe pair && client.screen == null) {
            if (pair.reopen()) requested = false;
            else if (pair.changedWorld(client)) saved = true;
        }
        if (requested && !saved && probe instanceof PermissionProbe permissions && client.screen == null
                && permissions.reopen()) {
            requested = false;
        }
        if (requested && !saved && probe instanceof ModPermissionProbe permissions && client.screen == null
                && permissions.reopen()) {
            requested = false;
        }
        if (requested && !saved && probe instanceof ReloadProbe reload && client.screen == null
                && reload.reopen()) {
            requested = false;
        }
        if (requested && !saved && probe instanceof ProxyProbe proxy && client.screen == null
                && proxy.reopen(client)) {
            requested = false;
        }
        if (!saved && !client.player.onGround()) return;
        if (requested) {
            if (refusal != null && !captured) {
                if (client.screen != null) throw new AssertionError("Unauthorized screen opened");
                if (story.equals("absent") ? !overlayMatches(client) : !NativeCheck.chatContains(client, refusal)) {
                    throw new AssertionError("Missing feedback: " + refusal);
                }
                System.out.println("REFUSAL PASS " + story + " " + refusal);
                capture(client);
                return;
            }
            if (story.equals("bridgematrix") && client.screen == null && !saved) {
                System.out.println("BRIDGE_CLIENT refused: no editor opened");
                done = true;
                client.stop();
                return;
            }
            if (saved) {
                System.out.println("REMOTE_UI PASS " + story);
                done = true;
                client.stop();
            } else if (client.screen instanceof VoxitectScreen screen && screen.isRemote() && !captured) {
                if (!screen.hideSelf()) throw new AssertionError("Remote editor should hide local player");
                if (probe != null) {
                    saved = probe.tick(client, screen);
                    if (saved && probe instanceof PairProbe && story.equals("pairone")
                            && "1".equals(System.getenv("VOXITECT_REVIEW_PAIR"))) {
                        probe = ReloadProbe.afterPair(screen);
                        saved = false;
                    }
                    return;
                }
                capture(client);
            }
            return;
        }
        if (client.screen != null) return;
        if (client.isLocalServer()) {
            throw new AssertionError("A real remote server connection is required");
        }
        // Resolve the complete UI entry signature on an installation with no WE classes.
        if (VoxitectScreen.class.getConstructors().length == 0) throw new AssertionError("Missing editor");
        VoxitectScreen.class.getDeclaredMethods();
        System.out.println("REMOTE_LINK PASS " + client.player.getUUID());
        GameInput.keyboard(client).press(client.getWindow().getWindow(), InputConstants.KEY_Y, 'y', 1, 0);
        GameInput.keyboard(client).press(client.getWindow().getWindow(), InputConstants.KEY_Y, 'y', 0, 0);
        requested = true;
        waitTicks = refusal != null ? 20 : switch (story) {
            case "pairone", "pairtwo", "languest", "transfer", "permissions", "remotereload" -> 35;
            default -> 250;
        };
    }

    private boolean overlayMatches(Minecraft client) {
        var hud = (top.aihmc.voxitect.check.mixin.OverlayMessage) (Object) client.gui;
        Component message = hud.voxitectCheck$message();
        return message != null && message.getString().equals(refusal);
    }

    private void capture(Minecraft client) {
        captured = true;
        try (var image = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
            image.writeToFile(client.gameDirectory.toPath().resolve(story + ".png"));
            saved = true;
        } catch (IOException io) {
            throw new UncheckedIOException(io);
        }
    }
}
