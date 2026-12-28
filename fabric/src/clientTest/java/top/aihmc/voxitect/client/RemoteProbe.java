// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import top.aihmc.voxitect.protocol.Cell;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/** Client-only functional checks. Every world edit goes through the production connection. */
public class RemoteProbe {
    protected int step;
    private int delay;
    private int reported = -1;
    protected CompletableFuture<Void> saving = CompletableFuture.completedFuture(null);
    private Cell a;
    private Cell b;
    private GizmoProjection.Point handle;
    private GizmoProjection.Point offset;

    public static RemoteProbe scenario(String story) {
        return switch (story) {
            case "remotedesign" -> new RemoteDesignProbe(true, false);
            case "remotekeys" -> new KeybindingProbe();
            case "remoteedit" -> new RemoteProbe();
            case "remoteroad" -> new RemoteRoadProbe();
            case "remotelibrary", "crosslibrary" -> new RemoteLibraryProbe();
            case "remoteadvanced" -> new RemoteAdvancedProbe();
            case "bridgematrix" -> new BridgeMatrixProbe();
            case "transfer" -> new ProxyProbe();
            case "permissions" -> new PermissionProbe();
            case "remotereload" -> new ReloadProbe();
            case "languest" -> new LanProbe();
            case "pairone", "pairtwo" -> "1".equals(System.getenv("VOXITECT_DESIGN_PAIR"))
                    ? new RemoteDesignProbe(story.equals("pairone"), true) : new PairProbe(story.equals("pairone"));
            default -> null;
        };
    }

    public final boolean tick(Minecraft client, VoxitectScreen screen) {
        var editor = screen.session().remote();
        if (editor.busy || delay-- > 0 || !saving.isDone()) return false;
        saving.join();
        if (reported != step) {
            reported = step;
            System.out.println("REMOTE_STEP " + step + " " + editor.status);
        }
        if (step == 0) {
            String backend = RenderSystem.getDevice().getDeviceInfo().backendName();
            require(backend.equalsIgnoreCase(System.getProperty("voxitect.test.backend")), backend);
        }
        return advance(client, editor);
    }

    protected boolean advance(Minecraft client, RemoteEditor editor) {
        switch (step) {
            case 0 -> {
                require(editor.materialsReady && editor.materials.contains("minecraft:stone"), "Missing server catalog");
                var p = client.player.blockPosition();
                a = new Cell(p.getX() - 5, p.getY() - 1, p.getZ() - 3);
                b = a.offset(8, 0, 6);
                key(client, InputConstants.KEY_B, 'b', 0);
                editor.select(a, b, "box");
                next(10);
            }
            case 1 -> {
                require(a.to(b).equals(editor.box) && editor.volume == 63, "Selection not synchronized");
                require(editor.gizmo.layout != null && editor.gizmo.layout.axes().size() == 3, "Missing gizmo");
                var axis = editor.gizmo.layout.axes().getFirst();
                handle = axis.start().plus(axis.direction().times(30));
                offset = handle.plus(axis.offset(1));
                move(client, handle);
                capture(client, "gizmo");
                next(3);
            }
            case 2 -> {
                button(client, true);
                next(3);
            }
            case 3 -> {
                require(editor.gizmo.active == GizmoProjection.Part.X, "Missing X drag");
                move(client, offset);
                next(3);
            }
            case 4 -> {
                button(client, false);
                next(6);
            }
            case 5 -> {
                a = a.offset(1, 0, 0);
                b = b.offset(1, 0, 0);
                require(a.to(b).equals(editor.box), "Gizmo did not shift by one block: " + editor.box);
                editor.analyze();
                next(3);
            }
            case 6 -> {
                require(editor.distribution.contains("minecraft:stone × 63"), editor.distribution);
                editor.block = "minecraft:blue_concrete";
                editor.from = "minecraft:stone";
                editor.fill(true);
                next(6);
            }
            case 7 -> {
                require(editor.changes == 63 && editor.samples.size() == 63, "Expected 63 samples");
                require(client.level.getBlockState(pos(a)).is(Blocks.STONE), "Unexpected write before confirm");
                capture(client, "preview");
                next(2);
            }
            case 8 -> {
                key(client, InputConstants.KEY_RETURN, 13, 0);
                next(10);
            }
            case 9 -> {
                require(!editor.hasDraft() && block(client, a).equals("minecraft:blue_concrete"),
                        "Confirmation not reflected in the client world");
                capture(client, "confirmed");
                next(2);
            }
            case 10 -> {
                key(client, InputConstants.KEY_Z, 'z', InputConstants.MOD_CONTROL);
                next(7);
            }
            case 11 -> {
                require(client.level.getBlockState(pos(b)).is(Blocks.STONE), "Undo not visible");
                key(client, InputConstants.KEY_Y, 'y', InputConstants.MOD_CONTROL);
                next(7);
            }
            case 12 -> {
                require(block(client, b).equals("minecraft:blue_concrete"), "Redo not visible");
                key(client, InputConstants.KEY_D, 'd', InputConstants.MOD_CONTROL);
                next(4);
            }
            case 13 -> {
                require(editor.box == null, "Ctrl+D did not clear server selection");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }

    protected static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    protected static String block(Minecraft client, Cell cell) {
        return BuiltInRegistries.BLOCK.getKey(client.level.getBlockState(pos(cell)).getBlock()).toString();
    }

    protected static BlockPos pos(Cell cell) {
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }

    protected void next(int ticks) {
        delay = ticks;
        step++;
    }

    protected static void key(Minecraft client, int scanCode, int code, int modifiers) {
        long window = client.getWindow().handle();
        client.keyboardHandler.keyPress(window, 1, new KeyEvent(scanCode, code, modifiers));
        client.keyboardHandler.keyPress(window, 0, new KeyEvent(scanCode, code, 0));
    }

    protected static void move(Minecraft client, GizmoProjection.Point point) {
        var window = client.getWindow();
        client.mouseHandler.onMove(window.handle(), point.x() * window.getScreenWidth() / (2 * window.getGuiScaledWidth()),
                point.y() * window.getScreenHeight() / (2 * window.getGuiScaledHeight()), 0, 0);
    }

    protected static void button(Minecraft client, boolean down) {
        client.mouseHandler.onButton(client.getWindow().handle(), new MouseButtonInfo(1, 0), down ? 1 : 0);
    }

    protected void capture(Minecraft client, String name) {
        saving = new CompletableFuture<>();
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(client.gameDirectory.toPath().resolve(name + ".png"));
                saving.complete(null);
            } catch (IOException io) {
                saving.completeExceptionally(io);
            }
        });
    }
}
