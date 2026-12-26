package top.aihmc.voxitect.check;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.sdl.SDLVideo;
import top.aihmc.voxitect.client.VoxitectScreen;
import top.aihmc.voxitect.fabric.IntegratedWorldAccess;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Selections;
import top.aihmc.voxitect.world.MaterialCheck;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Opt-in test mod for the native client. Uses only its own new flat world. */
public final class GraphicsCheck implements ClientModInitializer {
    private enum Step {
        CREATE, SELECT, OPEN, READ, LOOK, DRAG, RELEASE, FOCUS, TYPE, SCALE, WIDE, CLOSE, VERIFY,
        COMMAND, PANEL, CAPTURE, ANALYSIS, SCROLL, RESULTS, TOP, ZOOM, PAN, PAN_END, RETURN, RESTORE,
        GRID, FILTER, CHOOSE, PICKED, PREVIEW, COMMITTED, FINISH
    }

    private static final String STORY = System.getProperty("voxitect.test.story", "workspace");

    private Step step = Step.CREATE;
    private long deadline;
    private int waitTicks;
    private IntegratedWorldAccess world;
    private CompletableFuture<?> operation = CompletableFuture.completedFuture(null);
    private int serverTick;
    private float yaw;
    private Vec3 playerPosition;
    private Vec3 cameraPosition;
    private int coordinateY;

    @Override
    public void onInitializeClient() {
        deadline = System.nanoTime() + 180_000_000_000L;
        ClientTickEvents.END_CLIENT_TICK.register(this::advance);
    }

    private void advance(Minecraft client) {
        // A frame can contain additional client ticks after the final input check.
        if (!client.isRunning()) {
            return;
        }
        if (System.nanoTime() > deadline) {
            throw new AssertionError("Timed out at " + step + ", screen=" + client.gui.screen());
        }
        if (!client.isGameLoadFinished() || client.gui.overlay() != null || !operation.isDone()) {
            return;
        }
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        operation.join();
        switch (step) {
            case CREATE -> {
                var device = RenderSystem.getDevice().getDeviceInfo();
                String expected = System.getProperty("voxitect.test.backend");
                require(device.backendName().equalsIgnoreCase(expected), "Unexpected backend " + device.backendName());
                System.out.println("GPU_CHECK " + device.backendName() + " " + device.name());
                String id = "Voxitect-" + UUID.randomUUID();
                var settings = new LevelSettings(id, GameType.CREATIVE,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                        true, WorldDataConfiguration.DEFAULT);
                step = Step.SELECT;
                client.createWorldOpenFlows().createFreshLevel(id, settings, new WorldOptions(4815L, false, false),
                        WorldPresets::createTestWorldDimensions, client.gui.screen());
            }
            case SELECT -> {
                if (client.player == null || client.gui.screen() != null || !client.player.onGround()) {
                    return;
                }
                if (STORY.equals("palette")) {
                    PaletteCheck.checkClient();
                }
                world = new IntegratedWorldAccess(client);
                var server = client.getSingleplayerServer();
                operation = world.submit(context -> {
                    require(server.isSameThread(), "Selection outside server thread");
                    switch (STORY) {
                        case "workspace" -> {
                            var selector = new CuboidRegionSelector(context.world(),
                                    BlockVector3.at(-42, 64, -18), BlockVector3.at(-40, 65, -15));
                            context.session().setRegionSelector(context.world(), selector);
                        }
                        case "camera" -> {
                            var foot = context.actor().getBlockIn().toVector().toBlockPoint();
                            var a = foot.add(2, -1, -4);
                            var b = foot.add(12, -1, 4);
                            Selections.apply(context, new Box(a, b));
                            try (var edit = context.open()) {
                                for (var p : context.session().getSelection(context.world())) {
                                    var tile = (p.x() + p.z()) % 2 == 0
                                            ? com.sk89q.worldedit.world.block.BlockTypes.OAK_PLANKS
                                            : com.sk89q.worldedit.world.block.BlockTypes.SPRUCE_PLANKS;
                                    edit.setBlock(p, tile.getDefaultState());
                                }
                            }
                        }
                        case "selection" -> SelectionCheck.run(context);
                        case "palette" -> PaletteCheck.checkServer(context);
                        case "clipboard" -> ClipboardCheck.run(context, server.overworld());
                        case "material" -> {
                            MaterialCheck.run(context);
                            var actor = server.getPlayerList().getPlayer(context.actor().getUniqueId());
                            server.getCommands().performPrefixedCommand(actor.createCommandSourceStack(), "//undo");
                        }
                        default -> throw new IllegalArgumentException("Unknown scenario " + STORY);
                    }
                    return server.getTickCount();
                }).thenAccept(tick -> {
                    require(client.isSameThread(), "Result outside game thread");
                    serverTick = tick;
                });
                step = STORY.equals("material") ? Step.COMMAND : Step.OPEN;
                waitTicks = 3;
            }
            case COMMAND -> {
                operation = world.submit(context -> {
                    MaterialCheck.afterCommand(context);
                    return null;
                });
                step = Step.OPEN;
            }
            case OPEN -> {
                operation = world.submit(context -> {
                    throw new IllegalStateException("test rejection");
                }).handle((ignored, error) -> {
                    require(client.isSameThread() && error instanceof IllegalStateException
                            && "test rejection".equals(error.getMessage()), "Error delivery");
                    return null;
                });
                client.player.setXRot(35);
                key(client, InputConstants.KEY_Y, 'y');
                step = STORY.equals("workspace") ? Step.READ : Step.PANEL;
                waitTicks = 16;
            }
            case PANEL -> {
                require(client.gui.screen() instanceof VoxitectScreen, "Editor not active");
                require(handsHidden(client), "Hands active inside editor");
                if (STORY.equals("camera")) {
                    playerPosition = client.player.position();
                    yaw = client.player.getYRot();
                    move(client, 556, 352);
                    key(client, InputConstants.KEY_B, 'b');
                    step = Step.TOP;
                } else {
                    int toolY = switch (STORY) {
                        case "material", "palette" -> 242;
                        case "clipboard" -> 318;
                        default -> 168;
                    };
                    click(client, 24, toolY);
                    step = Step.CAPTURE;
                }
                waitTicks = 8;
            }
            case TOP -> {
                var camera = client.gameRenderer.mainCamera();
                require(camera.xRot() == 90 && handsHidden(client), "Overhead pose failed");
                cameraPosition = camera.position();
                operation = screenshot(client, "overhead");
                client.mouseHandler.onScroll(client.getWindow().handle(), 0, 2);
                step = Step.ZOOM;
                waitTicks = 6;
            }
            case ZOOM -> {
                var eye = client.gameRenderer.mainCamera().position();
                require(eye.y < cameraPosition.y - 1 && Math.abs(eye.x - cameraPosition.x) > 0.1, "Cursor zoom failed");
                cameraPosition = eye;
                operation = screenshot(client, "zoom");
                client.mouseHandler.onButton(client.getWindow().handle(), new MouseButtonInfo(2, 0), 1);
                step = Step.PAN;
                waitTicks = 4;
            }
            case PAN -> {
                move(client, 641, 407);
                step = Step.PAN_END;
                waitTicks = 6;
            }
            case PAN_END -> {
                client.mouseHandler.onButton(client.getWindow().handle(), new MouseButtonInfo(2, 0), 0);
                var camera = client.gameRenderer.mainCamera();
                require(camera.position().distanceTo(cameraPosition) > 0.2, "No camera pan");
                require(handsHidden(client) && client.player.position().distanceTo(playerPosition) < 0.001
                        && client.player.getYRot() == yaw, "Hand or player leaked into camera movement");
                operation = screenshot(client, "pan");
                key(client, InputConstants.KEY_HOME, 0);
                step = Step.RETURN;
                waitTicks = 5;
            }
            case RETURN -> {
                require(client.gameRenderer.mainCamera().position().distanceTo(client.player.getEyePosition()) < 0.2,
                        "Home failed");
                key(client, InputConstants.KEY_ESCAPE, 27);
                step = Step.RESTORE;
                waitTicks = 6;
            }
            case RESTORE -> {
                require(client.gui.screen() == null && !handsHidden(client), "Hands did not return to vanilla");
                operation = screenshot(client, "play");
                System.out.println("CAMERA_CHECK PASS overhead, hands, cursor zoom, pan, player, Home and restore");
                step = Step.FINISH;
            }
            case CAPTURE -> {
                operation = screenshot(client, STORY);
                if (STORY.equals("palette")) {
                    click(client, 1048, 335);
                    step = Step.GRID;
                    waitTicks = 7;
                } else {
                    step = STORY.equals("selection") ? Step.ANALYSIS : Step.FINISH;
                }
            }
            case GRID -> {
                operation = screenshot(client, "grid");
                click(client, 818, 343);
                step = Step.FILTER;
                waitTicks = 6;
            }
            case FILTER -> {
                require(client.gui.screen().isInputCaptured(), "Block search lost focus");
                client.keyboardHandler.textInput(client.getWindow().handle(), "vxcheck:");
                step = Step.CHOOSE;
                waitTicks = 7;
            }
            case CHOOSE -> {
                operation = screenshot(client, "match");
                click(client, 680, 385);
                step = Step.PICKED;
                waitTicks = 6;
            }
            case PICKED -> {
                operation = screenshot(client, "picked");
                click(client, 1130, 430);
                step = Step.PREVIEW;
                waitTicks = 9;
            }
            case PREVIEW -> {
                operation = screenshot(client, "preview");
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.COMMITTED;
                waitTicks = 8;
            }
            case COMMITTED -> {
                operation = world.submit(ctx -> {
                    var actual = ctx.world().getBlock(BlockVector3.at(2, 8, 1)).getBlockType().id();
                    SelectionCheck.require(PaletteFixture.ID.equals(actual), "Wrong selected block " + actual);
                    SelectionCheck.require(ctx.edits().history(ctx, false).changes() == 1, "Expected one-step undo");
                    System.out.println("PALETTE_UI PASS search, click, confirm and shared undo");
                    return null;
                });
                step = Step.FINISH;
            }
            case ANALYSIS -> {
                click(client, 264, 45);
                step = Step.SCROLL;
                waitTicks = 6;
            }
            case SCROLL -> {
                move(client, 1140, 370);
                client.mouseHandler.onScroll(client.getWindow().handle(), 0, -12);
                step = Step.RESULTS;
                waitTicks = 8;
            }
            case RESULTS -> {
                operation = screenshot(client, "distribution");
                step = Step.FINISH;
            }
            case READ -> {
                require(client.gui.screen() instanceof VoxitectScreen && !client.isPaused(), "Editor not active");
                require(!client.mouseHandler.isMouseGrabbed(), "Editor did not release mouse");
                click(client, 640, 360);
                step = Step.LOOK;
                waitTicks = 8;
            }
            case LOOK -> {
                operation = screenshot(client, "world");
                key(client, InputConstants.KEY_RETURN, 13);
                yaw = client.player.getYRot();
                client.mouseHandler.onButton(client.getWindow().handle(), new MouseButtonInfo(3, 0), 1);
                step = Step.DRAG;
                waitTicks = 4;
            }
            case DRAG -> {
                move(client, 710, 370);
                step = Step.RELEASE;
                waitTicks = 6;
            }
            case RELEASE -> {
                client.mouseHandler.onButton(client.getWindow().handle(), new MouseButtonInfo(3, 0), 0);
                require(Math.abs(client.gameRenderer.mainCamera().yRot() - yaw) > 1
                        && client.player.getYRot() == yaw, "Right drag did not rotate independent camera");
                operation = screenshot(client, "rotated");
                step = Step.FOCUS;
                waitTicks = 4;
            }
            case FOCUS -> {
                require(coordinateY > 0, "Coordinate input not visible in inspector");
                click(client, 1158, coordinateY);
                step = Step.TYPE;
                waitTicks = 8;
            }
            case TYPE -> {
                require(client.gui.screen().isInputCaptured(), "Text input did not gain focus");
                key(client, InputConstants.KEY_W, 'w');
                require(!client.options.keyUp.isDown(), "Movement leaked into game");
                client.keyboardHandler.textInput(client.getWindow().handle(), "-42");
                step = Step.SCALE;
                waitTicks = 8;
            }
            case SCALE -> {
                operation = screenshot(client, "coordinates");
                key(client, InputConstants.KEY_RETURN, 13);
                client.options.guiScale().set(3);
                client.resizeGui();
                step = Step.WIDE;
                waitTicks = 12;
            }
            case WIDE -> {
                operation = screenshot(client, "scaled");
                key(client, InputConstants.KEY_RETURN, 13);
                require(SDLVideo.SDL_SetWindowSize(client.getWindow().handle(), 1920, 1080), "Window resize failed");
                client.options.guiScale().set(2);
                client.resizeGui();
                step = Step.CLOSE;
                waitTicks = 18;
            }
            case CLOSE -> {
                require(!client.gui.screen().isInputCaptured(), "Text input retained focus");
                operation = screenshot(client, "wide");
                key(client, InputConstants.KEY_ESCAPE, 27);
                step = Step.VERIFY;
                waitTicks = 10;
            }
            case VERIFY -> {
                require(client.gui.screen() == null && client.mouseHandler.isMouseGrabbed(), "Game input not restored");
                var server = client.getSingleplayerServer();
                operation = CompletableFuture.allOf(screenshot(client, "returned"), world.submit(context -> {
                    require(server.getTickCount() > serverTick, "Integrated server paused");
                    return context.inspect();
                }).thenAccept(info -> require(info.equals(new EditContext.Info("minecraft:overworld", true, 24)),
                        "Selection changed: " + info)));
                step = Step.FINISH;
            }
            case FINISH -> {
                System.out.println("GPU_CHECK PASS " + RenderSystem.getDevice().getDeviceInfo().backendName());
                client.stop();
            }
        }
    }

    private static boolean handsHidden(Minecraft client) {
        return client.gameRenderer.gameRenderState().levelRenderState.playerRenderState
                .firstPersonHandsAndItems.handRenderSelection == null;
    }

    private static void key(Minecraft client, int scanCode, int code) {
        var event = new KeyEvent(scanCode, code, 0, false);
        client.keyboardHandler.keyPress(client.getWindow().handle(), 1, event);
        client.keyboardHandler.keyPress(client.getWindow().handle(), 0, event);
    }

    private static void move(Minecraft client, double x, double y) {
        var window = client.getWindow();
        long handle = window.handle();
        client.mouseHandler.onMove(handle, x * window.getScreenWidth() / (2 * window.getGuiScaledWidth()),
                y * window.getScreenHeight() / (2 * window.getGuiScaledHeight()), 0, 0);
    }

    private static void click(Minecraft client, double x, double y) {
        move(client, x, y);
        long handle = client.getWindow().handle();
        var button = new MouseButtonInfo(1, 0);
        client.mouseHandler.onButton(handle, button, 1);
        client.mouseHandler.onButton(handle, button, 0);
    }

    // Locate the first wide input using the actual frame, independent of font metrics.
    private static int firstCoordinate(NativeImage image) {
        int run = 0;
        for (int y = 110; y < image.getHeight(); y++) {
            int width = image.getWidth();
            boolean field = (image.getPixel(width - 65, y) & 0xffffff) == 0x13151a
                    && (image.getPixel(width - 165, y) & 0xffffff) == 0x13151a;
            run = field ? run + 1 : 0;
            if (run >= 10) {
                return y;
            }
        }
        return -1;
    }

    private CompletableFuture<Void> screenshot(Minecraft client, String name) {
        var saved = new CompletableFuture<Void>();
        Path file = client.gameDirectory.toPath().resolve(name + ".png");
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(file);
                if (name.equals("rotated")) {
                    coordinateY = firstCoordinate(image);
                }
                saved.complete(null);
            } catch (IOException error) {
                saved.completeExceptionally(new UncheckedIOException(error));
            }
        });
        return saved;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
