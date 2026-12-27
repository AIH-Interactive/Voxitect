// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction.Plane;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Selections;
import top.aihmc.voxitect.world.WorldAccess;

/** One integrated-world gesture, readback and undo. No window or level cycling. */
public final class ArchitectureProbe {
    private int step;
    private Cell a;
    private Cell.Bounds box;
    private Vec3 player;
    private double span;
    private float fov;
    private int navigation;
    private ReferencePlan paper;

    private void paper(Minecraft client, Drafting design) {
        try {
            var screen = (VoxitectScreen) client.screen;
            var panel = VoxitectScreen.class.getDeclaredField("architecture");
            panel.setAccessible(true);
            var reference = DraftPanel.class.getDeclaredField("plan");
            reference.setAccessible(true);
            paper = (ReferencePlan) reference.get(panel.get(screen));
            var renderer = VoxitectScreen.class.getDeclaredField("renderer");
            renderer.setAccessible(true);
            var path = client.gameDirectory.toPath().resolve("config/voxitect/images");
            java.nio.file.Files.createDirectories(path);
            var grid = new java.awt.image.BufferedImage(100, 80, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int x = 0; x < 100; x++) {
                for (int y = 0; y < 80; y++) {
                    boolean line = x % 10 == 0 || y % 10 == 0 || x == 99 || y == 79;
                    grid.setRGB(x, y, line ? 0xff00eaff : 0x700c3069);
                }
            }
            String name = "design-grid.png";
            javax.imageio.ImageIO.write(grid, "png", path.resolve(name).toFile());
            paper.select(name, design, (ImGuiRenderer) renderer.get(screen));
            require(paper.visible(), design.message);
            paper.calibrate(design, a, a.offset(10, 0, 0));
        } catch (ReflectiveOperationException | java.io.IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private CompletableFuture<Void> navigation(Minecraft client, EditorCamera camera, Drafting d,
                                                Function<String, CompletableFuture<Void>> capture) {
        float[][] views = {{180, 90}, {180, -90}, {180, 0}, {0, 0}, {-90, 0}, {90, 0}, {135, 35.26439f}};
        if (navigation < views.length) {
            float[] view = views[navigation++];
            var ray = ViewRay.from(ViewRay.matrix(client), ViewRay.eye(client), 640, 360, 1280, 720);
            require(ray.direction().dot(EditorCamera.forward(view[0], view[1])) > 0.99999, "View " + navigation);
            require(d.points.size() == 4, "Navigation changed points");
            if (navigation <= 6) {
                Plane axis = navigation <= 2 ? Plane.Y : navigation <= 4 ? Plane.Z : Plane.X;
                var plane = new Drafting();
                plane.locked = true;
                plane.plane = axis;
                plane.layer = axis.layer(a);
                var p = Drafting.center(a).subtract(ViewRay.eye(client));
                var matrix = ViewRay.matrix(client);
                var clip = matrix.transform(new Vector4f((float) p.x, (float) p.y, (float) p.z, 1));
                var pixel = ViewRay.from(matrix, ViewRay.eye(client),
                        (1 + clip.x) * 640, (1 - clip.y) * 360, 1280, 720);
                var target = pixel.pick(client, plane, false);
                require(target != null && a.equals(target.block()), "Workplane " + axis + " missed " + a);
            }
            if (navigation < views.length) {
                camera.orient(views[navigation][0], views[navigation][1], box, true);
            } else {
                var matrix = ViewRay.matrix(client);
                double x = Math.hypot(matrix.m00() * 640, matrix.m01() * 360);
                double y = Math.hypot(matrix.m10() * 640, matrix.m11() * 360);
                double z = Math.hypot(matrix.m20() * 640, matrix.m21() * 360);
                require(Math.abs(x - y) + Math.abs(y - z) < 0.002, "Isometric scale");
                camera.orient(180, 90, box, true);
            }
        } else if (navigation == 7) {
            navigation++;
            paper(client, d);
            d.clear();
            Vec3 p = Drafting.center(a).subtract(ViewRay.eye(client));
            var clip = ViewRay.matrix(client).transform(new Vector4f((float) p.x, (float) p.y, (float) p.z, 1));
            RemoteProbe.move(client, new GizmoProjection.Point((1 + clip.x) * 640, (1 - clip.y) * 360));
        } else if (navigation == 8) {
            navigation++;
            RemoteProbe.button(client, true);
        } else if (navigation == 9) {
            navigation++;
            RemoteProbe.button(client, false);
            require(d.points.equals(java.util.List.of(a)), "Pointer did not select the first grid corner " + d.points);
            d.point(a.offset(9, 0, 0));
            d.point(a.offset(9, 0, 7));
            d.point(a.offset(0, 0, 7));
            System.out.println("ARCHITECTURE_INPUT PASS orthographic=6 isometric=true pointer=" + a);
            return capture.apply("design-grid");
        } else if (navigation == 10) {
            navigation++;
            paper.hide();
            // The SDK fixture uses a 1280 x 720 editor and the default panel position.
            RemoteProbe.move(client, new GizmoProjection.Point(1100, 110));
        } else if (navigation == 11 || navigation == 12) {
            RemoteProbe.button(client, navigation++ == 11);
        } else {
            navigation++;
            require(d.points.size() == 4 && !EditorProbe.state(client).hasDraft(), "Tab click entered the world");
            return capture.apply("design-tools");
        }
        return CompletableFuture.completedFuture(null);
    }

    public void prepare(EditContext context) throws Exception {
        var foot = context.actor().getBlockIn().toVector().toBlockPoint();
        a = new Cell(foot.getX() - 5, 64, foot.getZ() - 4);
        box = a.to(a.offset(9, 4, 7));
        Selections.apply(context, new Box(vector(a), vector(box.max())));
        try (var edit = context.open()) {
            for (int x = 0; x < 10; x++) {
                for (int z = 0; z < 8; z++) {
                    for (int y = 0; y < 5; y++) {
                        edit.setBlock(vector(a.offset(x, y, z)), BlockTypes.AIR.getDefaultState());
                    }
                    edit.setBlock(vector(a.offset(x, 5, z)), BlockTypes.GLASS.getDefaultState());
                }
            }
            edit.setBlock(vector(a.offset(1, 1, 1)), BlockTypes.OAK_STAIRS.getDefaultState());
            edit.setBlock(vector(a.offset(2, 1, 1)), BlockTypes.OAK_SLAB.getDefaultState());
            edit.setBlock(vector(a.offset(3, 1, 1)), BlockTypes.CHEST.getDefaultState());
        }
    }

    private static BlockVector3 vector(Cell p) {
        return BlockVector3.at(p.x(), p.y(), p.z());
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public boolean starting() {
        return step == 0;
    }

    public boolean done() {
        return step == 13;
    }

    public void restored(Minecraft client) {
        require(FloorSlice.current() == null && EditorCamera.active() == null, "Editor leaked");
        require(client.options.fov().get() == fov && player.distanceTo(client.player.position()) < 0.01,
                "Player or FOV changed");
        require(client.screen == null && client.gameRenderer.getProjectionMatrix(fov).m33() == 0, "Editor did not close");
        System.out.println("ARCHITECTURE PASS floor=80 wall=128 undo=128 ortho=true slice=63..65");
    }

    private void rays(Minecraft client, Drafting design) {
        var matrix = ViewRay.matrix(client);
        var eye = ViewRay.eye(client);
        require(matrix.m33() == 1, "World picker is not orthographic");
        var center = ViewRay.from(matrix, eye, 640, 360, 1280, 720);
        for (var cell : design.points) {
            Vec3 p = Drafting.center(cell).subtract(eye);
            var clip = matrix.transform(new Vector4f((float) p.x, (float) p.y, (float) p.z, 1));
            var ray = ViewRay.from(matrix, eye, (1 + clip.x / clip.w) * 640,
                    (1 - clip.y / clip.w) * 360, 1280, 720);
            var hit = ray.pick(client, design, false);
            require(hit != null && cell.equals(hit.block()), "Workplane missed " + cell + " " + design.miss);
            require(ray.direction().distanceTo(center.direction()) < 1e-6, "Divergent orthographic rays");
            require(hit.position().distanceTo(Drafting.center(cell)) < 0.001, "Screen reprojection drift");
        }
        require(center.intersect(Plane.X, a.x()) == null, "Parallel pick produced a block");
        var roof = center.pick(client, design, true);
        require(roof != null && roof.block().y() == 69, "Expected glass roof before slicing");
    }

    private void check(EditContext context, boolean walls) {
        int floor = 0, wall = 0;
        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 8; z++) {
                for (int y = 0; y < 5; y++) {
                    var block = context.world().getBlock(vector(a.offset(x, y, z))).getBlockType();
                    if (y == 0 && block == BlockTypes.SMOOTH_STONE) floor++;
                    if (y > 0 && block == BlockTypes.BRICKS) wall++;
                }
            }
        }
        require(floor == 80 && wall == (walls ? 128 : 0), "Unexpected structure " + floor + " / " + wall);
        require(context.world().getBlock(vector(a.offset(5, 5, 4))).getBlockType() == BlockTypes.GLASS,
                "Slice changed real roof");
    }

    public CompletableFuture<?> advance(Minecraft client, WorldAccess world,
                                         Function<String, CompletableFuture<Void>> capture) {
        var editor = EditorProbe.state(client);
        var camera = editor.camera;
        var d = camera.design;
        if (step == 1 && navigation <= 13) return navigation(client, camera, d, capture);
        System.out.println("ARCHITECTURE_STEP " + step + " " + editor.status);
        switch (step++) {
            case 0 -> {
                player = client.player.position();
                fov = client.options.fov().get();
                require(d.open && box.equals(editor.designBounds()), "View shortcut or selection failed");
                require(ViewRay.matrix(client).m33() == 0, "Expected initial perspective");
                d.begin(Drafting.Mode.PRISM);
                d.height = 1;
                d.point(a);
                d.point(a.offset(9, 0, 0));
                d.point(a.offset(9, 0, 7));
                d.point(a.offset(0, 0, 7));
                require(d.area() == 63 && d.length(true) == 32, "Grid centres and spans differ");
                var reference = new ReferencePlan();
                reference.calibrate(d, a, a.offset(0, 0, 10));
                require(Math.abs(reference.scale - 0.1) < 1e-6
                        && reference.world(100, 0).distanceTo(Drafting.center(a.offset(0, 0, 10))) < 1e-6,
                        "100 px / 10 block calibration at 90 degrees");
                camera.projection(true, box);
                camera.orient(180, 90, box, true);
            }
            case 1 -> {
                rays(client, d);
                span = camera.span;
                camera.zoom(EditorCamera.center(box), 8);
                require(camera.span < 8, "Narrow orthographic view");
            }
            case 2 -> {
                require(ViewRay.matrix(client).m33() == 1, "Narrow orthographic render");
                camera.focus(box);
                require(Math.abs(camera.span - span) < 0.001, "Focus changed span");
                camera.slice(new FloorSlice(64, 64));
                editor.construct(d.shape(), "minecraft:smooth_stone");
            }
            case 3 -> {
                require(editor.building() && editor.preview.changes() == 80, "Floor preview " + editor.status);
                require(client.level.getBlockState(new BlockPos(a.x(), 64, a.z())).isAir(), "Premature write");
                return capture.apply("design-floor");
            }
            case 4 -> editor.confirm();
            case 5 -> {
                require(!editor.hasDraft() && d.points.size() == 4 && box.equals(editor.designBounds()), "State lost");
                var ray = ViewRay.from(ViewRay.matrix(client), ViewRay.eye(client), 640, 360, 1280, 720);
                var hit = ray.pick(client, d, true);
                require(hit != null && hit.block().y() == 64, "Hidden roof intercepted pick");
                d.begin(Drafting.Mode.WALL);
                d.closed = true;
                d.height = 4;
                d.layer = 65;
                d.moveToLayer();
                camera.slice(new FloorSlice(64, 68));
                camera.orient(135, 35.26439f, box, true);
                editor.construct(d.shape(), "minecraft:bricks");
            }
            case 6 -> {
                require(editor.building() && editor.preview.changes() == 128, "Wall preview " + editor.status);
                var id = editor.preview.id();
                camera.orbitAround(box);
                camera.look(10, -4);
                camera.projection(false, box);
                require(id == editor.preview.id() && d.points.size() == 4, "Projection discarded draft");
                return capture.apply("design-wall-preview");
            }
            case 7 -> {
                require(ViewRay.matrix(client).m33() == 0, "Perspective did not return");
                camera.projection(true, box);
                camera.orient(135, 35.26439f, box, true);
                d.begin(Drafting.Mode.NONE);
                editor.confirm();
            }
            case 8 -> {
                require(client.level.getBlockState(new BlockPos(a.x(), 68, a.z())).is(Blocks.BRICKS), "Wall sync");
                return world.submit(context -> {
                    check(context, true);
                    return null;
                });
            }
            case 9 -> {
                return capture.apply("design-villa");
            }
            case 10 -> {
                camera.slice(new FloorSlice(63, 65));
                camera.orient(180, 90, box, true);
            }
            case 11 -> {
                editor.history(false);
                return capture.apply("design-slice");
            }
            case 12 -> {
                var result = world.submit(context -> {
                    check(context, false);
                    return null;
                });
                return result.thenRun(() -> {
                    camera.reset();
                    ((VoxitectScreen) client.screen).onClose();
                });
            }
            default -> throw new AssertionError(step);
        }
        return CompletableFuture.completedFuture(null);
    }
}
