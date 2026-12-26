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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.sdl.SDLVideo;
import top.aihmc.voxitect.client.VoxitectScreen;
import top.aihmc.voxitect.fabric.IntegratedWorldAccess;
import top.aihmc.voxitect.world.EditContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Opt-in test mod for the native client. Uses only its own new flat world. */
public final class GraphicsCheck implements ClientModInitializer {
    private enum Step { CREATE, SELECT, OPEN, READ, LOOK, DRAG, RELEASE, FOCUS, TYPE, SCALE, WIDE, CLOSE, VERIFY, FINISH }

    private Step step = Step.CREATE;
    private long deadline;
    private int waitTicks;
    private IntegratedWorldAccess world;
    private CompletableFuture<?> operation = CompletableFuture.completedFuture(null);
    private int serverTick;
    private float yaw;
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
                world = new IntegratedWorldAccess(client);
                var server = client.getSingleplayerServer();
                operation = world.submit(context -> {
                    require(server.isSameThread(), "Selection outside server thread");
                    var selector = new CuboidRegionSelector(context.world(),
                            BlockVector3.at(-42, 64, -18), BlockVector3.at(-40, 65, -15));
                    context.session().setRegionSelector(context.world(), selector);
                    return server.getTickCount();
                }).thenAccept(tick -> {
                    require(client.isSameThread(), "Result outside game thread");
                    serverTick = tick;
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
                step = Step.READ;
                waitTicks = 16;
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
                require(Math.abs(client.player.getYRot() - yaw) > 1, "Right drag did not rotate camera");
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
