// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.extension.platform.permission.ActorSelectorLimits;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.world.Cells;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.HistoryBook;
import top.aihmc.voxitect.world.Selections;
import top.aihmc.voxitect.world.ShapeOps;

import java.util.List;

import static top.aihmc.voxitect.check.SelectionCheck.*;

public final class DeselectProbe {
    private static HistoryBook.Timeline before;
    private static int hiddenCount;

    private DeselectProbe() {}

    public static boolean menu() {
        return "deselectmenu".equals(System.getProperty("voxitect.test.story"));
    }

    public static void prepare(EditContext ctx) throws Exception {
        var selector = new CuboidRegionSelector(ctx.world());
        selector.selectSecondary(B, ActorSelectorLimits.forActor(ctx.actor()));
        ctx.session().setRegionSelector(ctx.world(), selector);
        var single = Selections.read(ctx);
        require(B.equals(single.partial()), "Missing secondary point");
        require(!Selections.deselect(ctx, single).hasSelection(), "Partial selection remained");
        require(ctx.session().getRegionSelector(ctx.world()) == selector, "Selector type changed");

        var box = Selections.apply(ctx, BOX);
        try {
            Selections.deselect(ctx, single);
            throw new AssertionError("Stale request removed a newer selection");
        } catch (IllegalStateException stale) {
            require(stale.getMessage().contains("选区已改变") && box.equals(Selections.read(ctx)), stale.getMessage());
        }
        if (menu()) {
            var cut = new ShapeOps.Request(ShapeOps.Mode.DRAW, Cells.Combine.SUBTRACT, List.of(B),
                    0, 0, false, 0, 100, false, ShapeOps.Filter.ANY, false, null);
            ShapeOps.apply(ctx, box, cut, ShapeOps.preview(ctx, box, cut));
        }
        var edit = ctx.open();
        try (edit) {
            edit.setBlock(A, BlockTypes.GOLD_BLOCK.getDefaultState());
        }
        ctx.session().remember(edit);
        before = ctx.edits().book().read(ctx);
        require(!before.rows().isEmpty(), "History fixture missing");
        System.out.println("DESELECT_SERVER PASS partial point, retained selector, refused stale snapshot");
    }

    public static void analyze(Minecraft client) {
        var editor = EditorProbe.state(client);
        require(editor.tool == EditorState.Tool.SELECT, "Selection panel not active");
        require(editor.info.selectedVolume() == (menu() ? 23 : 24), "Existing selection lost");
        editor.analyze();
    }

    public static void selected(Minecraft client) {
        var editor = EditorProbe.state(client);
        require(editor.selection.hasSelection() && editor.stats != null && editor.canDeselect(), editor.status);
    }

    public static void cleared(Minecraft client) {
        var editor = EditorProbe.state(client);
        require(editor.hideSelf, "Self must be hidden by default");
        editor.camera.overhead(client.player.position(), 12);
        require(!editor.selection.hasSelection() && editor.info.selectedVolume() == 0 && editor.stats == null
                && editor.frame() == null && editor.gizmo.layout == null && !editor.canDeselect(), editor.status);
    }

    public static void paint(Minecraft client, boolean white) {
        var editor = EditorProbe.state(client);
        // LevelRenderer clears the list after rendering but keeps the extracted count.
        int count = client.gameRenderer.getGameRenderState().levelRenderState.lastEntityRenderStateCount;
        if (!white) {
            hiddenCount = count;
        } else {
            require(count == hiddenCount + 1, "Visible entities " + hiddenCount + " -> " + count);
            System.out.println("SELF_CHECK PASS " + hiddenCount + " -> " + count);
        }
        editor.hideSelf = false;
        editor.select(EditorState.Tool.BUILD);
        editor.build.onFace = false;
        editor.build.material = white ? "minecraft:white_concrete" : "minecraft:gray_concrete";
        editor.point(A, true);
        editor.point(A.add(white ? 0 : 1, 0, white ? 1 : 0), false);
        editor.releasePoint();
    }

    public static void checkPreview(Minecraft client, boolean white) {
        var editor = EditorProbe.state(client);
        require(editor.preview != null && editor.preview.changes() == (white ? 3 : 2)
                && editor.preview.samples().stream().anyMatch(sample -> sample.point().equals(A)
                && sample.state().contains(white ? "white_concrete" : "gray_concrete")), editor.status);
    }

    public static void verifyPaint(EditContext ctx) {
        require(ctx.world().getBlock(A).getBlockType() == BlockTypes.WHITE_CONCRETE
                && ctx.world().getBlock(A.add(1, 0, 0)).getBlockType() == BlockTypes.GRAY_CONCRETE, "Merged paint");
        ctx.edits().history(ctx, false);
        require(ctx.world().getBlock(A).getBlockType() == BlockTypes.GOLD_BLOCK
                && ctx.world().getBlock(A.add(1, 0, 0)).getBlockType() != BlockTypes.GRAY_CONCRETE, "Batch undo");
        System.out.println("PAINT_CHECK PASS overlap, undo, redo, batch commit and WorldEdit undo");
    }

    public static void verify(EditContext ctx) throws Exception {
        var now = ctx.edits().book().read(ctx);
        require(now.cursor() == before.cursor() && now.rows().equals(before.rows()), "WorldEdit history changed");
        require(ctx.world().getBlock(A).getBlockType() == BlockTypes.GOLD_BLOCK, "Block was modified");
        require(!Selections.read(ctx).hasSelection() && !ctx.session().isSelectionDefined(ctx.world()),
                "WorldEdit selection remained");
        System.out.println("DESELECT_CHECK PASS " + (menu() ? "menu, composite" : "Ctrl+D, cuboid")
                + ", no selection, unchanged world and history");
    }
}
