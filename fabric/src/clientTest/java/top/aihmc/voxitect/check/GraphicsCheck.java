// SPDX-License-Identifier: GPL-3.0-or-later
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;
import top.aihmc.voxitect.client.AdvancedProbe;
import top.aihmc.voxitect.client.DeselectProbe;
import top.aihmc.voxitect.client.EditorProbe;
import top.aihmc.voxitect.client.GizmoProbe;
import top.aihmc.voxitect.client.LanProbe;
import top.aihmc.voxitect.client.KeybindingProbe;
import top.aihmc.voxitect.client.RemoteProbe;
import top.aihmc.voxitect.client.RemoteScreen;
import top.aihmc.voxitect.client.RoadProbe;
import top.aihmc.voxitect.client.ScatterProbe;
import top.aihmc.voxitect.client.VoxitectScreen;
import top.aihmc.voxitect.fabric.IntegratedWorldAccess;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Selections;
import top.aihmc.voxitect.world.LibraryCheck;
import top.aihmc.voxitect.world.PlacementCheck;
import top.aihmc.voxitect.world.ShapeCheck;
import top.aihmc.voxitect.world.AdvancedCheck;
import top.aihmc.voxitect.world.ComparisonCheck;
import top.aihmc.voxitect.world.ScatterCheck;
import top.aihmc.voxitect.world.RoadCheck;
import top.aihmc.voxitect.world.BrushCheck;
import top.aihmc.voxitect.world.BuildCheck;
import top.aihmc.voxitect.world.MaterialCheck;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Opt-in test mod for the native client. Uses only its own new flat world. */
public final class GraphicsCheck implements ClientModInitializer {
    private enum Step {
        ARCHITECTURE, KEYBINDINGS,
        CREATE, SELECT, OPEN, READ, LOOK, DRAG, RELEASE, FOCUS, TYPE, SCALE, WIDE, CLOSE, VERIFY,
        COMMAND, PANEL, CAPTURE, ANALYSIS, SCROLL, RESULTS, TOP, ZOOM, PAN, PAN_END, RETURN, RESTORE,
        GRID, FILTER, CHOOSE, PICKED, PREVIEW, COMMITTED, FINISH,
        TILES, DETAIL, ORBIT, MAGNIFY, DETAIL_END, FOLDERS, HOUSES, LOFT, NESTED, HOTBAR, HUD_RETURN,
        PLACE_BUTTON, SET_TRANSFORM, LAND, ROTATE_FILE, MIRROR_FILE, GHOST, WRITE_FILE, BEFORE_UNDO, UNDONE,
        HANDLES, AIM, PRESS, SLIDE, DROP, VERIFY_GRIP, CLIP_TOOL, CLIP_LANDING, FILE_LANDING, HANDLE_DONE,
        DESELECT_START, DESELECT_READY, DESELECT_MENU, DESELECT_DONE, PAINT, OVERPAINT, UNDO_PAINT,
        REDO_PAINT, APPLY_PAINT, VERIFY_PAINT,
        SHAPE, WAND, MEMBERS,
        COMPARE, TRACE, TRACE_END, TRACE_READY, TRACE_DONE,
        BUILD, PEN_DOWN, PEN_DRAG, PEN_RELEASE, PEN_GHOST, PEN_APPLY, PEN_COMMIT,
        ROAD, ROAD_INPUT, ROAD_RELEASE, ROAD_ARM, ROAD_AIM, ROAD_HOLD, ROAD_MOVE, ROAD_DROP, ROAD_VERIFY,
        ROAD_CONFIRM, ROAD_APPLIED, ROAD_UNDO, ROAD_RESTORE, ROAD_RESTORED,
        BIOME, BRUSH,
        SCATTER, SCATTER_PAINT, SCATTER_END, SCATTER_PICK, SCATTER_GRAB, SCATTER_HOLD, SCATTER_DRAG,
        SCATTER_RELEASE, SCATTER_MOVED, SCATTER_REMOVE, SCATTER_READY, SCATTER_CONFIRM, SCATTER_APPLIED,
        SCATTER_UNDO, SCATTER_UNDONE,
        ADVANCED, EXPR_DOWN, EXPR_MOVE, EXPR_UP, RULER_START, RULER_SECOND,
        RULER_LAST, RULER_READY, RULER_BOX, IMAGE_CREATE, IMAGE_AIM, IMAGE_SAVE,
        PIN_AIM, PIN_SAVE, PIN_MOVE, PIN_MOVED, NOTE_DRAW, NOTE_ERASE,
        NOTE_REMOVE, NOTE_PATH, SAVE_TOOL, RELOAD_TOOL, RELOADED_TOOL, EXPR_CONFIRM,
        EXPR_APPLIED, HISTORY_TAB, HISTORY_MARK, HISTORY_MOVE, SEEK, SOUGHT,
        HISTORY_REDO, HISTORY_REDONE, INVERT, INVERTED, WATER_POINT, WATER_READY,
        WATER_CANCEL, LAN_ACCESS, LAN_EDIT, LAN_FINISH
    }

    private static final String SCENARIO = System.getProperty("voxitect.test.story", "workspace");
    private static final String STORY = switch (SCENARIO) {
        case "roadbezier" -> "road";
        case "scatterseed" -> "scatter";
        case "deselectmenu" -> "deselect";
        default -> SCENARIO;
    };

    private Step step = Step.CREATE;
    private final KeybindingProbe shortcuts = new KeybindingProbe();
    private final top.aihmc.voxitect.client.ArchitectureProbe architecture =
            new top.aihmc.voxitect.client.ArchitectureProbe();
    private long deadline;
    private int waitTicks;
    private boolean requestedFocus;
    private IntegratedWorldAccess world;
    private RemoteProbe lan;
    private CompletableFuture<?> operation = CompletableFuture.completedFuture(null);
    private int serverTick;
    private float yaw;
    private Vec3 playerPosition;
    private Vec3 cameraPosition;
    private int coordinateY;
    private int undoX;
    private int gestureIndex;
    private top.aihmc.voxitect.world.Edits.Preview pen;
    private GizmoProbe.Gesture gesture;

    @Override
    public void onInitializeClient() {
        deadline = System.nanoTime() + 180_000_000_000L;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                advance(client);
            } catch (RuntimeException | AssertionError failure) {
                System.err.println("GRAPHICS_CHECK FAIL step=" + step + " " + failure);
                // Let Minecraft pump window events while it flushes the isolated test world's region files.
                if (client.hasSingleplayerServer()) {
                    client.disconnectWithSavingScreen();
                }
                throw failure;
            }
        });
    }

    private void advance(Minecraft client) {
        // A frame can contain additional client ticks after the final input check.
        if (!client.isRunning()) {
            return;
        }
        if (System.nanoTime() > deadline) {
            throw new AssertionError("Timed out at " + step + ", screen=" + client.screen);
        }
        if (!client.isGameLoadFinished() || client.getOverlay() != null || !operation.isDone()) {
            return;
        }
        // SDK gestures need a focused window. Never advance a drag while the game ignores movement.
        if ((STORY.equals("scatter") || STORY.equals("brush"))
                && client.screen instanceof VoxitectScreen && !client.isWindowActive()) {
            if (!requestedFocus) {
                requestedFocus = true;
                System.out.println("GPU_INPUT waiting for game window focus at " + step);
                GLFW.glfwFocusWindow(client.getWindow().handle());
            }
            return;
        }
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        operation.join();
        switch (step) {
            case CREATE -> {
                var device = RenderSystem.getDevice();
                String expected = System.getProperty("voxitect.test.backend");
                require(device.getBackendName().equalsIgnoreCase(expected), "Unexpected backend " + device.getBackendName());
                System.out.println("GPU_CHECK " + device.getBackendName() + " " + device.getRenderer());
                String id = "Voxitect-" + UUID.randomUUID();
                var settings = new LevelSettings(id, GameType.CREATIVE,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                        true, WorldDataConfiguration.DEFAULT);
                step = Step.SELECT;
                client.createWorldOpenFlows().createFreshLevel(id, settings, new WorldOptions(4815L, false, false),
                        WorldPresets::createFlatWorldDimensions, client.screen);
            }
            case SELECT -> {
                if (client.player == null || client.screen != null || !client.player.onGround()) {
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
                        case "keybindings" -> { }
                        case "architecture" -> architecture.prepare(context);
                        case "workspace" -> {
                            var selector = new CuboidRegionSelector(context.world(),
                                    BlockVector3.at(-42, 64, -18), BlockVector3.at(-40, 65, -15));
                            context.session().setRegionSelector(context.world(), selector);
                        }
                        case "lanhost" -> {
                            var foot = context.actor().getBlockIn().toVector().toBlockPoint();
                            try (var edit = context.open()) {
                                for (int x = -5; x <= 4; x++) {
                                    for (int z = -3; z <= 3; z++) {
                                        edit.setBlock(foot.add(x, -1, z),
                                                com.sk89q.worldedit.world.block.BlockTypes.STONE.getDefaultState());
                                    }
                                }
                            }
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
                        case "hotbar" -> {
                            var player = server.getPlayerList().getPlayer(context.actor().getUniqueId());
                            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_BLOCK));
                            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.GOLD_BLOCK));
                        }
                        case "deselect" -> DeselectProbe.prepare(context);
                        case "selection" -> SelectionCheck.run(context);
                        case "shape" -> ShapeCheck.run(context);
                        case "advanced" -> AdvancedCheck.run(context);
                        case "compare" -> ComparisonCheck.run(context, server.overworld());
                        case "scatter" -> ScatterCheck.run(context);
                        case "road" -> RoadCheck.run(context);
                        case "brush" -> BrushCheck.run(context);
                        case "build" -> BuildCheck.run(context);
                        case "library" -> LibraryCheck.run(context);
                        case "placement", "gizmo" -> PlacementCheck.setup(context);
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
                if (STORY.equals("architecture") || STORY.equals("keybindings")) {
                    key(client, InputConstants.KEY_Y, 'y');
                    step = STORY.equals("architecture") ? Step.ARCHITECTURE : Step.KEYBINDINGS;
                    waitTicks = 14;
                    return;
                }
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
            case KEYBINDINGS -> {
                require(client.screen instanceof VoxitectScreen, "Keybinding editor did not open");
                if (!EditorProbe.ready(client)) return;
                if (shortcuts.local(client)) step = Step.FINISH;
                waitTicks = 4;
            }
            case ARCHITECTURE -> {
                if (architecture.done()) {
                    architecture.restored(client);
                    step = Step.FINISH;
                    return;
                }
                require(client.screen instanceof VoxitectScreen, "Architecture editor did not open");
                if (!EditorProbe.ready(client)) return;
                if (architecture.starting()) key(client, InputConstants.KEY_V, 'v');
                operation = architecture.advance(client, world, name -> screenshot(client, name));
                waitTicks = 8;
            }
            case PANEL -> {
                require(client.screen instanceof VoxitectScreen, "Editor not active");
                require(handsHidden(client), "Hands active inside editor");
                if (STORY.equals("lanhost")) {
                    var server = client.getSingleplayerServer();
                    require(world.isCurrent() && !server.isPublished(), "Expected a private world");
                    int port = LanProbe.port();
                    if (port > 0) server.setUsesAuthentication(false);
                    require(server.publishServer(null, false, port), "LAN publish failed");
                    System.out.println("LAN_READY " + port);
                    step = Step.LAN_ACCESS;
                } else if (STORY.equals("hotbar")) {
                    checkItems(client);
                    operation = screenshot(client, "editing");
                    key(client, InputConstants.KEY_B, 'b');
                    step = Step.HOTBAR;
                } else if (STORY.equals("camera")) {
                    playerPosition = client.player.position();
                    yaw = client.player.getYRot();
                    move(client, 556, 352);
                    key(client, InputConstants.KEY_B, 'b');
                    step = Step.TOP;
                } else {
                    int toolY = switch (STORY) {
                        case "material", "palette" -> 242;
                        case "clipboard" -> 318;
                        case "library", "placement" -> 356;
                        case "shape", "compare" -> 394;
                        case "advanced" -> 584;
                        case "scatter" -> 546;
                        case "road" -> 508;
                        case "brush" -> 470;
                        case "build" -> 432;
                        default -> 168;
                    };
                    click(client, 24, toolY);
                    step = switch (STORY) {
                        case "library", "placement" -> Step.TILES;
                        case "deselect" -> Step.DESELECT_START;
                        case "gizmo" -> Step.HANDLES;
                        case "shape" -> Step.SHAPE;
                        case "compare" -> Step.COMPARE;
                        case "advanced" -> Step.ADVANCED;
                        case "scatter" -> Step.SCATTER;
                        case "road" -> Step.ROAD;
                        case "brush" -> Step.BIOME;
                        case "build" -> Step.BUILD;
                        default -> Step.CAPTURE;
                    };
                }
                waitTicks = 8;
            }
            case LAN_ACCESS -> {
                require(client.screen == null && !world.isCurrent(), "Singleplayer editor survived publication");
                require(world.submit(context -> true).isCompletedExceptionally(), "Stale local access was accepted");
                require(client.hasSingleplayerServer() && !client.isSingleplayer(), "Expected a LAN host");
                lan = new RemoteProbe();
                key(client, InputConstants.KEY_Y, 'y');
                step = Step.LAN_EDIT;
                waitTicks = 24;
            }
            case LAN_EDIT -> {
                require(client.screen instanceof RemoteScreen, "Host did not authenticate with Fabric");
                if (!LanProbe.ready(client)) return;
                if (lan.tick(client, (RemoteScreen) client.screen)) {
                    LanProbe.finished();
                    step = Step.LAN_FINISH;
                }
            }
            case LAN_FINISH -> {
                if (!LanProbe.acknowledged()) return;
                System.out.println("LAN_HOST PASS local=invalid remote=Fabric gizmo=1 changes=63 undo=63 redo=63");
                step = Step.FINISH;
            }
            case BUILD -> {
                key(client, InputConstants.KEY_B, 'b');
                move(client, 400, 315);
                step = Step.PEN_DOWN;
                waitTicks = 8;
            }
            case PEN_DOWN -> {
                move(client, 400, 315);
                checkGesture(client, "pen start", 400, 315);
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                step = Step.PEN_DRAG;
                waitTicks = 4;
            }
            case PEN_DRAG -> {
                move(client, 825, 451);
                step = Step.PEN_RELEASE;
                waitTicks = 6;
            }
            case PEN_RELEASE -> {
                checkGesture(client, "pen end", 825, 451);
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                step = Step.PEN_GHOST;
                waitTicks = 10;
            }
            case PEN_GHOST -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                pen = EditorProbe.pen(client);
                operation = screenshot(client, "stroke");
                if (STORY.equals("build") && "OpenGL".equals(System.getProperty("voxitect.test.backend"))) {
                    click(client, 1044, 501);
                }
                step = Step.PEN_APPLY;
                waitTicks = 9;
            }
            case PEN_APPLY -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                var actual = EditorProbe.pen(client);
                if (STORY.equals("build") && "OpenGL".equals(System.getProperty("voxitect.test.backend"))) {
                    require(actual.id() != pen.id() && actual.changes() == pen.changes()
                            && pen.samples().stream().allMatch(original -> actual.samples().stream().anyMatch(updated ->
                            updated.point().equals(original.point().add(0, -1, 0)) && updated.state().equals(original.state()))),
                            "Changing contact mode must reproject the same stroke without leaving an extra layer");
                }
                pen = actual;
                key(client, InputConstants.KEY_RETURN, 13);
                waitTicks = 9;
                step = Step.PEN_COMMIT;
            }
            case PEN_COMMIT -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = CompletableFuture.allOf(screenshot(client, "drawn"), world.submit(ctx -> {
                    for (var sample : pen.samples()) {
                        require(ctx.world().getBlock(sample.point()).getAsString().equals(sample.state()), sample.toString());
                    }
                    require(ctx.edits().history(ctx, false).changes() == pen.changes(), "One stroke undo");
                    System.out.println("PEN_CHECK PASS " + pen.name() + " changes=" + pen.changes());
                    return null;
                }));
                step = Step.CAPTURE;
                waitTicks = 8;
            }
            case BIOME -> {
                var p = BrushCheck.biome;
                require(client.level.getNoiseBiome(p.x() >> 2, p.y() >> 2, p.z() >> 2).is(net.minecraft.resources.Identifier.parse(BrushCheck.targetBiome)),
                        "Client biome did not update " + client.level.getNoiseBiome(p.x() >> 2, p.y() >> 2, p.z() >> 2));
                operation = world.submit(ctx -> {
                    require(ctx.edits().history(ctx, false).changes() == 1, "Biome undo size");
                    require(!ctx.world().getBiome(p).id().equals(BrushCheck.targetBiome), "Biome undo");
                    return null;
                });
                key(client, InputConstants.KEY_B, 'b');
                move(client, 400, 315);
                waitTicks = 15;
                step = Step.BRUSH;
            }
            case BRUSH -> {
                var p = BrushCheck.biome;
                require(!client.level.getNoiseBiome(p.x() >> 2, p.y() >> 2, p.z() >> 2).is(net.minecraft.resources.Identifier.parse(BrushCheck.targetBiome)),
                        "Client biome undo was not refreshed");
                System.out.println("BIOME_CLIENT_CHECK PASS write and undo");
                operation = screenshot(client, "brush-ring");
                waitTicks = 4;
                step = Step.PEN_DOWN;
            }
            case ROAD -> {
                RoadProbe.start(client);
                step = Step.ROAD_INPUT;
                waitTicks = 9;
            }
            case ROAD_INPUT -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = RoadProbe.point(client, gestureIndex);
                if (RoadCheck.hand()) {
                    move(client, gesture.x(), gesture.y());
                    if (gestureIndex == 0) {
                        GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                    }
                } else {
                    click(client, gesture.x(), gesture.y());
                }
                if (++gestureIndex == RoadProbe.count()) {
                    gestureIndex = 0;
                    step = Step.ROAD_RELEASE;
                }
                waitTicks = 6;
            }
            case ROAD_RELEASE -> {
                if (RoadCheck.hand()) {
                    GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                }
                step = Step.ROAD_ARM;
                waitTicks = 10;
            }
            case ROAD_ARM -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                RoadProbe.local(client, true);
                operation = screenshot(client, RoadCheck.hand() ? "freehand" : "bezier");
                step = Step.ROAD_AIM;
                waitTicks = 6;
            }
            case ROAD_AIM -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = RoadProbe.gesture(client, gestureIndex);
                move(client, gesture.x(), gesture.y());
                step = Step.ROAD_HOLD;
                waitTicks = 3;
            }
            case ROAD_HOLD -> {
                operation = screenshot(client, gesture.name());
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                step = Step.ROAD_MOVE;
                waitTicks = 3;
            }
            case ROAD_MOVE -> {
                if (!RoadProbe.captured(client)) {
                    return;
                }
                move(client, gesture.endX(), gesture.endY());
                step = Step.ROAD_DROP;
                waitTicks = 5;
            }
            case ROAD_DROP -> {
                if (!RoadProbe.held(client)) {
                    return;
                }
                if (gestureIndex == 1) {
                    key(client, InputConstants.KEY_ESCAPE, 27);
                }
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                step = Step.ROAD_VERIFY;
                waitTicks = 8;
            }
            case ROAD_VERIFY -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                RoadProbe.dropped(client, gestureIndex);
                RoadProbe.local(client, false);
                if (++gestureIndex < 3) {
                    step = Step.ROAD_AIM;
                    waitTicks = 4;
                    return;
                }
                pen = EditorProbe.pen(client);
                var nodes = RoadProbe.remember(client);
                operation = CompletableFuture.allOf(screenshot(client, "road-preview"), world.submit(ctx -> {
                    RoadCheck.remember(ctx, pen, nodes);
                    return null;
                }));
                step = Step.ROAD_CONFIRM;
            }
            case ROAD_CONFIRM -> {
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.ROAD_APPLIED;
                waitTicks = 12;
            }
            case ROAD_APPLIED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                RoadProbe.committed(client);
                operation = CompletableFuture.allOf(screenshot(client, "road-placed"), world.submit(ctx -> {
                    RoadCheck.verify(ctx, pen, false);
                    return null;
                }));
                step = Step.ROAD_UNDO;
            }
            case ROAD_UNDO -> {
                clickUndo(client);
                step = Step.ROAD_RESTORE;
                waitTicks = 10;
            }
            case ROAD_RESTORE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "road-undone");
                RoadProbe.restore(client);
                step = Step.ROAD_RESTORED;
                waitTicks = 12;
            }
            case ROAD_RESTORED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                RoadProbe.verify(client, pen);
                operation = CompletableFuture.allOf(screenshot(client, "road-restored"), world.submit(ctx -> {
                    RoadCheck.verify(ctx, pen, true);
                    return null;
                }));
                step = Step.FINISH;
            }
            case SCATTER -> {
                ScatterProbe.start(client);
                step = ScatterCheck.draw() ? Step.SCATTER_PAINT : Step.SCATTER_PICK;
                waitTicks = 12;
            }
            case SCATTER_PAINT -> {
                if (gestureIndex > 0) checkGesture(client, "scatter " + gestureIndex, gesture.x(), gesture.y());
                gesture = ScatterProbe.site(client, gestureIndex);
                move(client, gesture.x(), gesture.y());
                if (gestureIndex == 0) {
                    GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                }
                if (++gestureIndex == ScatterCheck.sites.size()) {
                    step = Step.SCATTER_END;
                }
                waitTicks = 4;
            }
            case SCATTER_END -> {
                checkGesture(client, "scatter end", gesture.x(), gesture.y());
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                step = Step.SCATTER_PICK;
                waitTicks = 12;
            }
            case SCATTER_PICK -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "scatter");
                gesture = ScatterProbe.choose(client);
                click(client, gesture.x(), gesture.y());
                step = Step.SCATTER_GRAB;
                waitTicks = 6;
            }
            case SCATTER_GRAB -> {
                gesture = ScatterProbe.raise(client);
                move(client, gesture.x(), gesture.y());
                step = Step.SCATTER_HOLD;
                waitTicks = 3;
            }
            case SCATTER_HOLD -> {
                operation = screenshot(client, gesture.name());
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                step = Step.SCATTER_DRAG;
                waitTicks = 3;
            }
            case SCATTER_DRAG -> {
                move(client, gesture.endX(), gesture.endY());
                step = Step.SCATTER_RELEASE;
                waitTicks = 5;
            }
            case SCATTER_RELEASE -> {
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                step = Step.SCATTER_MOVED;
                waitTicks = 10;
            }
            case SCATTER_MOVED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                ScatterProbe.moved(client);
                step = Step.SCATTER_REMOVE;
                waitTicks = 8;
            }
            case SCATTER_REMOVE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                ScatterProbe.remove(client);
                step = Step.SCATTER_READY;
                waitTicks = 8;
            }
            case SCATTER_READY -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                pen = EditorProbe.pen(client);
                var stamps = ScatterProbe.verify(client);
                operation = CompletableFuture.allOf(screenshot(client, "scatter-adjusted"), world.submit(ctx -> {
                    ScatterCheck.remember(ctx, stamps, pen);
                    return null;
                }));
                step = Step.SCATTER_CONFIRM;
            }
            case SCATTER_CONFIRM -> {
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.SCATTER_APPLIED;
                waitTicks = 12;
            }
            case SCATTER_APPLIED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                ScatterProbe.committed(client, false);
                operation = CompletableFuture.allOf(screenshot(client, "scatter-placed"), world.submit(ctx -> {
                    ScatterCheck.verify(ctx, pen, false);
                    return null;
                }));
                step = Step.SCATTER_UNDO;
            }
            case SCATTER_UNDO -> {
                clickUndo(client);
                step = Step.SCATTER_UNDONE;
                waitTicks = 12;
            }
            case SCATTER_UNDONE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                ScatterProbe.committed(client, true);
                operation = CompletableFuture.allOf(screenshot(client, "scatter-undone"), world.submit(ctx -> {
                    ScatterCheck.verify(ctx, pen, true);
                    return null;
                }));
                step = Step.FINISH;
            }
            case COMPARE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.lasso(client);
                gestureIndex = 0;
                step = Step.TRACE;
                waitTicks = 10;
            }
            case TRACE -> {
                int x = gestureIndex == 0 || gestureIndex == 3 ? -4 : 4;
                int z = gestureIndex < 2 ? -3 : 3;
                gesture = AdvancedProbe.aim(client, x, z);
                move(client, gesture.x(), gesture.y());
                if (gestureIndex == 0) {
                    GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                }
                if (++gestureIndex == 4) {
                    step = Step.TRACE_END;
                }
                waitTicks = 5;
            }
            case TRACE_END -> {
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                step = Step.TRACE_READY;
                waitTicks = 8;
            }
            case TRACE_READY -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.outline(client, false);
                operation = screenshot(client, "lasso");
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.TRACE_DONE;
                waitTicks = 9;
            }
            case TRACE_DONE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.outline(client, true);
                operation = screenshot(client, "selection");
                step = Step.FINISH;
            }
            case ADVANCED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.start(client);
                step = AdvancedProbe.notes() ? Step.RULER_START : Step.EXPR_DOWN;
                waitTicks = 10;
            }
            case EXPR_DOWN -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = AdvancedProbe.aim(client, -7, -3);
                move(client, gesture.x(), gesture.y());
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                step = Step.EXPR_MOVE;
                waitTicks = 7;
            }
            case EXPR_MOVE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = AdvancedProbe.aim(client, 7, -3);
                move(client, gesture.x(), gesture.y());
                step = Step.EXPR_UP;
                waitTicks = 7;
            }
            case EXPR_UP -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                step = Step.SAVE_TOOL;
                waitTicks = 12;
            }
            case RULER_START -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = AdvancedProbe.aim(client, -8, -5);
                click(client, gesture.x(), gesture.y());
                step = Step.RULER_SECOND;
                waitTicks = 7;
            }
            case RULER_SECOND -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = AdvancedProbe.aim(client, -8, 5);
                click(client, gesture.x(), gesture.y());
                step = Step.RULER_LAST;
                waitTicks = 7;
            }
            case RULER_LAST -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = AdvancedProbe.aim(client, 6, 5);
                click(client, gesture.x(), gesture.y());
                step = Step.RULER_READY;
                waitTicks = 7;
            }
            case RULER_READY -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.ruler(client);
                operation = screenshot(client, "ruler");
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.RULER_BOX;
                waitTicks = 7;
            }
            case RULER_BOX -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.box(client);
                step = Step.IMAGE_CREATE;
                waitTicks = 7;
            }
            case IMAGE_CREATE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "ruler-box");
                key(client, InputConstants.KEY_ESCAPE, 27);
                AdvancedProbe.image(client);
                step = Step.IMAGE_AIM;
                waitTicks = 7;
            }
            case IMAGE_AIM -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = AdvancedProbe.aim(client, -2, -4);
                click(client, gesture.x(), gesture.y());
                step = Step.IMAGE_SAVE;
                waitTicks = 7;
            }
            case IMAGE_SAVE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.PIN_AIM;
                waitTicks = 7;
            }
            case PIN_AIM -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.pin(client);
                gesture = AdvancedProbe.aim(client, 8, 6);
                click(client, gesture.x(), gesture.y());
                step = Step.PIN_SAVE;
                waitTicks = 7;
            }
            case PIN_SAVE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.PIN_MOVE;
                waitTicks = 7;
            }
            case PIN_MOVE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.moveNote(client);
                gesture = AdvancedProbe.aim(client, 8, -4);
                click(client, gesture.x(), gesture.y());
                step = Step.PIN_MOVED;
                waitTicks = 7;
            }
            case PIN_MOVED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.NOTE_DRAW;
                waitTicks = 7;
            }
            case NOTE_DRAW -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.shapes(client);
                step = Step.NOTE_ERASE;
                waitTicks = 7;
            }
            case NOTE_ERASE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "annotations");
                AdvancedProbe.erase(client);
                step = Step.NOTE_REMOVE;
                waitTicks = 7;
            }
            case NOTE_REMOVE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.NOTE_PATH;
                waitTicks = 7;
            }
            case NOTE_PATH -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.path(client);
                step = Step.SAVE_TOOL;
                waitTicks = 11;
            }
            case SAVE_TOOL -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, AdvancedProbe.notes() ? "path-draft" : "expression");
                AdvancedProbe.save(client);
                step = Step.RELOAD_TOOL;
                waitTicks = 7;
            }
            case RELOAD_TOOL -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "shelf");
                AdvancedProbe.restore(client);
                step = Step.RELOADED_TOOL;
                waitTicks = 12;
            }
            case RELOADED_TOOL -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                pen = AdvancedProbe.restored(client);
                if (AdvancedProbe.notes()) {
                    operation = screenshot(client, "path-recovered");
                    step = Step.FINISH;
                } else {
                    operation = world.submit(ctx -> {
                        AdvancedCheck.remember(ctx, pen);
                        return null;
                    });
                    step = Step.EXPR_CONFIRM;
                }
            }
            case EXPR_CONFIRM -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.EXPR_APPLIED;
                waitTicks = 10;
            }
            case EXPR_APPLIED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.committed(client);
                operation = CompletableFuture.allOf(screenshot(client, "expression-written"), world.submit(ctx -> {
                    AdvancedCheck.verify(ctx, pen, false);
                    return null;
                }));
                step = Step.HISTORY_TAB;
                waitTicks = 7;
            }
            case HISTORY_TAB -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                click(client, 24, 280);
                step = Step.HISTORY_MARK;
                waitTicks = 7;
            }
            case HISTORY_MARK -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.mark(client);
                step = Step.HISTORY_MOVE;
                waitTicks = 7;
            }
            case HISTORY_MOVE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "history");
                AdvancedProbe.seek(client, false);
                step = Step.SEEK;
                waitTicks = 7;
            }
            case SEEK -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "history-pending");
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.SOUGHT;
                waitTicks = 10;
            }
            case SOUGHT -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = CompletableFuture.allOf(screenshot(client, "history-undone"), world.submit(ctx -> {
                    AdvancedCheck.verify(ctx, pen, true);
                    return null;
                }));
                AdvancedProbe.seek(client, true);
                step = Step.HISTORY_REDO;
                waitTicks = 7;
            }
            case HISTORY_REDO -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.HISTORY_REDONE;
                waitTicks = 10;
            }
            case HISTORY_REDONE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = CompletableFuture.allOf(screenshot(client, "history-redone"), world.submit(ctx -> {
                    AdvancedCheck.verify(ctx, pen, false);
                    return null;
                }));
                AdvancedProbe.inverse(client);
                step = Step.INVERT;
                waitTicks = 7;
            }
            case INVERT -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "inverse");
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.INVERTED;
                waitTicks = 10;
            }
            case INVERTED -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = CompletableFuture.allOf(screenshot(client, "inverse-result"), world.submit(ctx -> {
                    AdvancedCheck.verify(ctx, pen, true);
                    return null;
                }));
                AdvancedProbe.fluid(client);
                step = Step.WATER_POINT;
                waitTicks = 7;
            }
            case WATER_POINT -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = AdvancedProbe.aim(client, 0, 0);
                click(client, gesture.x(), gesture.y());
                step = Step.WATER_READY;
                waitTicks = 10;
            }
            case WATER_READY -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.water(client, false);
                operation = screenshot(client, "water");
                key(client, InputConstants.KEY_ESCAPE, 27);
                step = Step.WATER_CANCEL;
                waitTicks = 7;
            }
            case WATER_CANCEL -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                AdvancedProbe.water(client, true);
                operation = CompletableFuture.allOf(screenshot(client, "water-cancelled"), world.submit(ctx -> {
                    AdvancedCheck.verify(ctx, pen, true);
                    return null;
                }));
                step = Step.FINISH;
            }
            case SHAPE -> {
                EditorProbe.shape(client, false);
                key(client, InputConstants.KEY_B, 'b');
                move(client, 640, 360);
                step = Step.WAND;
                waitTicks = 8;
            }
            case WAND -> {
                operation = screenshot(client, "concave");
                click(client, 640, 360);
                step = Step.MEMBERS;
                waitTicks = 10;
            }
            case MEMBERS -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                EditorProbe.shape(client, true);
                operation = screenshot(client, "wand");
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.CAPTURE;
                waitTicks = 10;
            }
            case DESELECT_START -> {
                if (!EditorProbe.ready(client)) return;
                DeselectProbe.analyze(client);
                step = Step.DESELECT_READY;
                waitTicks = 8;
            }
            case DESELECT_READY -> {
                if (!EditorProbe.ready(client)) return;
                DeselectProbe.selected(client);
                operation = screenshot(client, "deselect-before");
                if (DeselectProbe.menu()) {
                    click(client, 104, 14);
                    step = Step.DESELECT_MENU;
                } else {
                    control(client, InputConstants.KEY_D, 'd');
                    step = Step.DESELECT_DONE;
                }
                waitTicks = 8;
            }
            case DESELECT_MENU -> {
                DeselectProbe.selected(client);
                operation = screenshot(client, "menu");
                click(client, 130, 42);
                step = Step.DESELECT_DONE;
                waitTicks = 12;
            }
            case DESELECT_DONE -> {
                if (!EditorProbe.ready(client)) return;
                DeselectProbe.cleared(client);
                operation = world.submit(ctx -> {
                    DeselectProbe.verify(ctx);
                    return null;
                });
                step = Step.PAINT;
                waitTicks = 10;
            }
            case PAINT -> {
                operation = screenshot(client, "hidden");
                DeselectProbe.paint(client, false);
                step = Step.OVERPAINT;
                waitTicks = 10;
            }
            case OVERPAINT -> {
                if (!EditorProbe.ready(client)) return;
                DeselectProbe.checkPreview(client, false);
                operation = screenshot(client, "visible");
                DeselectProbe.paint(client, true);
                step = Step.UNDO_PAINT;
                waitTicks = 10;
            }
            case UNDO_PAINT -> {
                if (!EditorProbe.ready(client)) return;
                DeselectProbe.checkPreview(client, true);
                control(client, InputConstants.KEY_Z, 'z');
                step = Step.REDO_PAINT;
                waitTicks = 8;
            }
            case REDO_PAINT -> {
                if (!EditorProbe.ready(client)) return;
                DeselectProbe.checkPreview(client, false);
                control(client, InputConstants.KEY_Y, 'y');
                step = Step.APPLY_PAINT;
                waitTicks = 8;
            }
            case APPLY_PAINT -> {
                if (!EditorProbe.ready(client)) return;
                DeselectProbe.checkPreview(client, true);
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.VERIFY_PAINT;
                waitTicks = 12;
            }
            case VERIFY_PAINT -> {
                if (!EditorProbe.ready(client)) return;
                operation = world.submit(ctx -> {
                    DeselectProbe.verifyPaint(ctx);
                    return null;
                });
                waitTicks = 40;
                step = Step.FINISH;
            }
            case HANDLES -> {
                GizmoProbe.start(client, "OpenGL".equals(System.getProperty("voxitect.test.backend")));
                step = Step.AIM;
                waitTicks = 6;
            }
            case AIM -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                gesture = GizmoProbe.gesture(client, gestureIndex);
                move(client, gesture.x(), gesture.y());
                step = Step.PRESS;
                waitTicks = 3;
            }
            case PRESS -> {
                operation = screenshot(client, gesture.name());
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                step = Step.SLIDE;
                waitTicks = 3;
            }
            case SLIDE -> {
                move(client, gesture.endX(), gesture.endY());
                step = Step.DROP;
                waitTicks = 4;
            }
            case DROP -> {
                GizmoProbe.held(client, gestureIndex);
                if (gestureIndex == 1) {
                    operation = screenshot(client, "height");
                    key(client, InputConstants.KEY_ESCAPE, 27);
                }
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                step = Step.VERIFY_GRIP;
                waitTicks = 5;
            }
            case VERIFY_GRIP -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                GizmoProbe.verify(client, gestureIndex);
                switch (gestureIndex++) {
                    case 2 -> {
                        key(client, InputConstants.KEY_RETURN, 13);
                        step = Step.CLIP_TOOL;
                    }
                    case 4 -> {
                        key(client, InputConstants.KEY_ESCAPE, 27);
                        click(client, 24, 356);
                        step = Step.FILE_LANDING;
                    }
                    case 6 -> {
                        operation = screenshot(client, "transformed");
                        key(client, InputConstants.KEY_RETURN, 13);
                        step = Step.HANDLE_DONE;
                    }
                    default -> step = Step.AIM;
                }
                waitTicks = 7;
            }
            case CLIP_TOOL -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                click(client, 24, 318);
                step = Step.CLIP_LANDING;
                waitTicks = 6;
            }
            case CLIP_LANDING -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                GizmoProbe.clipboard(client);
                step = Step.AIM;
                waitTicks = 6;
            }
            case FILE_LANDING -> {
                if (!EditorProbe.loaded(client)) {
                    return;
                }
                GizmoProbe.file(client);
                step = Step.AIM;
                waitTicks = 6;
            }
            case HANDLE_DONE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = world.submit(ctx -> {
                    PlacementCheck.after(ctx);
                    return null;
                });
                System.out.println("GIZMO_CHECK PASS selection, escape while dragging, resize, clipboard, blueprint");
                step = Step.FINISH;
            }
            case HOTBAR -> {
                checkItems(client);
                operation = screenshot(client, "overhead");
                key(client, InputConstants.KEY_ESCAPE, 27);
                step = Step.HUD_RETURN;
                waitTicks = 8;
            }
            case HUD_RETURN -> {
                checkItems(client);
                require(client.screen == null && !handsHidden(client), "Failed to return from editor");
                operation = screenshot(client, "restored");
                System.out.println("HOTBAR_CHECK PASS same items in both hands and selected slot 0");
                step = Step.FINISH;
            }
            case TILES -> {
                if (!EditorProbe.loaded(client)) {
                    return;
                }
                step = Step.DETAIL;
                waitTicks = 18;
            }
            case DETAIL -> {
                operation = screenshot(client, "catalog");
                click(client, 160, 195);
                step = STORY.equals("placement") ? Step.PLACE_BUTTON : Step.ORBIT;
                waitTicks = 5;
            }
            case PLACE_BUTTON -> {
                operation = screenshot(client, "selected");
                click(client, 1155, 303);
                step = Step.SET_TRANSFORM;
                waitTicks = 6;
            }
            case SET_TRANSFORM -> {
                key(client, InputConstants.KEY_B, 'b');
                move(client, 640, 360);
                step = Step.LAND;
                waitTicks = 7;
            }
            case LAND -> {
                operation = screenshot(client, "hover");
                click(client, 640, 360);
                step = Step.ROTATE_FILE;
                waitTicks = 8;
            }
            case ROTATE_FILE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "initial");
                click(client, 1110, 498);
                step = Step.MIRROR_FILE;
                waitTicks = 6;
            }
            case MIRROR_FILE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                click(client, 1080, 531);
                step = Step.GHOST;
                waitTicks = 7;
            }
            case GHOST -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = screenshot(client, "aligned");
                EditorProbe.checkGhost(client);
                step = Step.WRITE_FILE;
                waitTicks = 7;
            }
            case WRITE_FILE -> {
                operation = CompletableFuture.allOf(screenshot(client, "ghost"), world.submit(ctx -> {
                    PlacementCheck.before(ctx);
                    return null;
                }));
                step = Step.BEFORE_UNDO;
            }
            case BEFORE_UNDO -> {
                key(client, InputConstants.KEY_RETURN, 13);
                step = Step.UNDONE;
                waitTicks = 15;
            }
            case UNDONE -> {
                if (!EditorProbe.ready(client)) {
                    return;
                }
                operation = CompletableFuture.allOf(screenshot(client, "placed"), world.submit(ctx -> {
                    PlacementCheck.after(ctx);
                    return null;
                }));
                step = Step.CAPTURE;
                waitTicks = 9;
            }
            case ORBIT -> {
                operation = screenshot(client, "detail");
                EditorProbe.detail(client, false);
                move(client, 1098, 373);
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 1);
                step = Step.MAGNIFY;
                waitTicks = 5;
            }
            case MAGNIFY -> {
                move(client, 1176, 403);
                GameInput.mouse(client).scroll(client.getWindow().handle(), 0, 1);
                step = Step.DETAIL_END;
                waitTicks = 5;
            }
            case DETAIL_END -> {
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), 0);
                operation = screenshot(client, "orbit");
                EditorProbe.detail(client, true);
                click(client, 188, 88);
                step = Step.FOLDERS;
                waitTicks = 8;
            }
            case FOLDERS -> {
                EditorProbe.folder(client);
                operation = screenshot(client, "folders");
                click(client, 1182, 558);
                step = Step.HOUSES;
                waitTicks = 4;
            }
            case HOUSES -> {
                click(client, 241, 152);
                step = Step.LOFT;
                waitTicks = 4;
            }
            case LOFT -> {
                click(client, 103, 152);
                step = Step.NESTED;
                waitTicks = 5;
            }
            case NESTED -> {
                EditorProbe.nested(client);
                operation = CompletableFuture.allOf(screenshot(client, "nested"), world.submit(context -> {
                    LibraryCheck.verify(context);
                    return null;
                }));
                step = Step.FINISH;
            }
            case TOP -> {
                var camera = client.gameRenderer.getMainCamera();
                require(camera.xRot() == 90 && handsHidden(client), "Overhead pose failed");
                cameraPosition = camera.position();
                operation = screenshot(client, "overhead");
                GameInput.mouse(client).scroll(client.getWindow().handle(), 0, 2);
                step = Step.ZOOM;
                waitTicks = 6;
            }
            case ZOOM -> {
                var eye = client.gameRenderer.getMainCamera().position();
                require(eye.y < cameraPosition.y - 1 && Math.abs(eye.x - cameraPosition.x) > 0.1, "Cursor zoom failed");
                cameraPosition = eye;
                operation = screenshot(client, "zoom");
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_MIDDLE, 0), 1);
                step = Step.PAN;
                waitTicks = 4;
            }
            case PAN -> {
                move(client, 641, 407);
                step = Step.PAN_END;
                waitTicks = 6;
            }
            case PAN_END -> {
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_MIDDLE, 0), 0);
                var camera = client.gameRenderer.getMainCamera();
                require(camera.position().distanceTo(cameraPosition) > 0.2, "No camera pan");
                require(handsHidden(client) && client.player.position().distanceTo(playerPosition) < 0.001
                        && client.player.getYRot() == yaw, "Hand or player leaked into camera movement");
                operation = screenshot(client, "pan");
                key(client, InputConstants.KEY_HOME, 0);
                step = Step.RETURN;
                waitTicks = 5;
            }
            case RETURN -> {
                require(client.gameRenderer.getMainCamera().position().distanceTo(client.player.getEyePosition()) < 0.2,
                        "Home failed");
                key(client, InputConstants.KEY_ESCAPE, 27);
                step = Step.RESTORE;
                waitTicks = 6;
            }
            case RESTORE -> {
                require(client.screen == null && !handsHidden(client), "Hands did not return to vanilla");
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
                require(((VoxitectScreen) client.screen).isInputCaptured(), "Block search lost focus");
                GameInput.type(client, "紫梅砖");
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
                GameInput.mouse(client).scroll(client.getWindow().handle(), 0, -12);
                step = Step.RESULTS;
                waitTicks = 8;
            }
            case RESULTS -> {
                operation = screenshot(client, "distribution");
                step = Step.FINISH;
            }
            case READ -> {
                require(client.screen instanceof VoxitectScreen && !client.isPaused(), "Editor not active");
                require(!client.mouseHandler.isMouseGrabbed(), "Editor did not release mouse");
                click(client, 640, 360);
                step = Step.LOOK;
                waitTicks = 8;
            }
            case LOOK -> {
                operation = screenshot(client, "world");
                key(client, InputConstants.KEY_RETURN, 13);
                yaw = client.player.getYRot();
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0), 1);
                step = Step.DRAG;
                waitTicks = 4;
            }
            case DRAG -> {
                move(client, 710, 370);
                step = Step.RELEASE;
                waitTicks = 6;
            }
            case RELEASE -> {
                GameInput.mouse(client).button(client.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0), 0);
                require(Math.abs(client.gameRenderer.getMainCamera().yRot() - yaw) > 1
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
                require(((VoxitectScreen) client.screen).isInputCaptured(), "Text input did not gain focus");
                key(client, InputConstants.KEY_W, 'w');
                require(!client.options.keyUp.isDown(), "Movement leaked into game");
                GameInput.type(client, "-42");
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
                GLFW.glfwSetWindowSize(client.getWindow().handle(), 1920, 1080);
                client.options.guiScale().set(2);
                client.resizeGui();
                step = Step.CLOSE;
                waitTicks = 18;
            }
            case CLOSE -> {
                require(!((VoxitectScreen) client.screen).isInputCaptured(), "Text input retained focus");
                operation = screenshot(client, "wide");
                key(client, InputConstants.KEY_ESCAPE, 27);
                step = Step.VERIFY;
                waitTicks = 10;
            }
            case VERIFY -> {
                require(client.screen == null && client.mouseHandler.isMouseGrabbed(), "Game input not restored");
                var server = client.getSingleplayerServer();
                operation = CompletableFuture.allOf(screenshot(client, "returned"), world.submit(context -> {
                    require(server.getTickCount() > serverTick, "Integrated server paused");
                    return context.inspect();
                }).thenAccept(info -> require(info.equals(new EditContext.Info("minecraft:overworld", true, 24)),
                        "Selection changed: " + info)));
                step = Step.FINISH;
            }
            case FINISH -> {
                System.out.println("GPU_CHECK PASS " + RenderSystem.getDevice().getBackendName());
                client.disconnectWithSavingScreen();
                client.stop();
            }
        }
    }

    private static void checkItems(Minecraft client) {
        var player = client.player;
        require(player.getInventory().getSelectedSlot() == 0
                && player.getMainHandItem().is(Items.DIAMOND_BLOCK)
                && player.getOffhandItem().is(Items.GOLD_BLOCK), "Selected slot or held items changed");
    }

    private static boolean handsHidden(Minecraft client) {
        return client.gameRenderer.getGameRenderState().optionsRenderState.hideGui;
    }

    private static void control(Minecraft client, int key, int code) {
        long window = client.getWindow().handle();
        GameInput.keyboard(client).press(window, 1, new KeyEvent(key, code, InputConstants.MOD_CONTROL));
        GameInput.keyboard(client).press(window, 0, new KeyEvent(key, code, 0));
    }

    private static void key(Minecraft client, int scanCode, int code) {
        var event = new KeyEvent(scanCode, code, 0);
        GameInput.keyboard(client).press(client.getWindow().handle(), 1, event);
        GameInput.keyboard(client).press(client.getWindow().handle(), 0, event);
    }

    private static void checkGesture(Minecraft client, String phase, double x, double y) {
        var window = client.getWindow();
        double actualX = client.mouseHandler.xpos() * 2 * window.getGuiScaledWidth() / window.getScreenWidth();
        double actualY = client.mouseHandler.ypos() * 2 * window.getGuiScaledHeight() / window.getScreenHeight();
        String evidence = "GPU_INPUT " + phase + " target=" + x + "," + y + " actual=" + actualX + "," + actualY
                + " focused=" + client.isWindowActive();
        System.out.println(evidence);
        require(client.isWindowActive() && Math.abs(actualX - x) < 1 && Math.abs(actualY - y) < 1, evidence);
    }

    private static void move(Minecraft client, double x, double y) {
        var window = client.getWindow();
        long handle = window.handle();
        GameInput.mouse(client).move(handle, x * window.getScreenWidth() / (2 * window.getGuiScaledWidth()),
                y * window.getScreenHeight() / (2 * window.getGuiScaledHeight()));
    }

    private static void click(Minecraft client, double x, double y) {
        move(client, x, y);
        long handle = client.getWindow().handle();
        var button = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        GameInput.mouse(client).button(handle, button, 1);
        GameInput.mouse(client).button(handle, button, 0);
    }

    private void clickUndo(Minecraft client) {
        require(undoX > 0, "Undo button missing from toolbar");
        click(client, undoX, 45);
    }

    // Tool label widths vary with the font. Find the first raised button above its icon.
    private static int firstToolbarButton(NativeImage image) {
        int run = 0;
        for (int x = 0; x < image.getWidth() / 2; x++) {
            run = (image.getPixel(x, 35) & 0xffffff) == 0x272b33 ? run + 1 : 0;
            if (run == 32) {
                return x - 15;
            }
        }
        return -1;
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
        Screenshot.takeScreenshot(client.getMainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(file);
                if (name.equals("rotated")) {
                    coordinateY = firstCoordinate(image);
                } else if (name.equals("road-placed") || name.equals("scatter-placed")) {
                    undoX = firstToolbarButton(image);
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
