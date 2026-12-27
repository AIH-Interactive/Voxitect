// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PlacementCheck {
    private static final ClipboardOps.Options SOLID = new ClipboardOps.Options(true, false, false);
    private static ClipboardHolder shared;
    private static Placement placement;
    private static BlueprintLibrary.Model model;
    private static final Map<BlockVector3, String> expected = new LinkedHashMap<>();

    private PlacementCheck() {}

    private static void require(boolean ok, String reason) {
        if (!ok) {
            throw new IllegalStateException(reason);
        }
    }

    public static void setup(EditContext ctx) throws Exception {
        var foot = ctx.actor().getBlockIn().toVector().toBlockPoint();
        var landing = foot.add(0, 0, -12);
        placement = new Placement(landing, 1, true, false);
        var base = foot.add(20, 0, 10);
        var source = LibraryCheck.cabin(ctx, base);
        var pivot = base.add(4, 0, 5);
        ClipboardOps.copy(ctx, source, base, SOLID);
        shared = ctx.session().getClipboard();
        String path = "cabin.schem";
        var prior = BlueprintLibrary.index(ctx).files().stream().filter(f -> f.path().equals(path)).findFirst().orElse(null);
        var file = BlueprintLibrary.save(ctx, source, pivot, SOLID, path, prior);
        model = BlueprintLibrary.inspect(ctx, file);
        for (var voxel : model.voxels()) {
            expected.put(placement.project(voxel.point(), model.origin()), voxel.state());
        }
        require(expected.size() == 164, "Unexpected fixture size");
        var street = new Box(landing.add(-8, -1, -8), landing.add(8, -1, 8));
        var selected = Selections.apply(ctx, street);
        try (var writer = ctx.open()) {
            for (var point : ctx.session().getSelection(ctx.world())) {
                int distance = landing.getX() - point.getX();
                var type = distance == 2 ? BlockTypes.WHITE_CONCRETE
                        : distance > 0 ? BlockTypes.GRAY_CONCRETE : BlockTypes.SMOOTH_STONE;
                writer.setBlock(point, type.getDefaultState());
            }
            writer.setBlock(landing.add(2, 1, 0), BlockTypes.GOLD_BLOCK.getDefaultState());
        }
        var filePreview = BlueprintLibrary.preview(ctx, selected, model.revision(), pivot, placement, SOLID);
        require(filePreview.changes() == 164, "Ignored-air difference " + filePreview.changes());
        var changed = SchematicFiles.resolve(BlueprintLibrary.root(), file);
        var previousTime = Files.getLastModifiedTime(changed);
        var bytes = Files.readAllBytes(changed);
        // Change one gzip header byte while keeping size and modification time unchanged.
        bytes[4] ^= 1;
        Files.write(changed, bytes);
        Files.setLastModifiedTime(changed, previousTime);
        try {
            ctx.edits().confirm(ctx, filePreview.id());
            throw new IllegalStateException("Content change accepted");
        } catch (IOException rejected) {
            require(rejected.getMessage().contains("内容"), rejected.getMessage());
        } finally {
            bytes[4] ^= 1;
            Files.write(changed, bytes);
            Files.setLastModifiedTime(changed, previousTime);
        }
        var stale = BlueprintLibrary.preview(ctx, selected, model.revision(), pivot, placement, SOLID);
        Selections.apply(ctx, street.shift(BlockVector3.ONE));
        try {
            ctx.edits().confirm(ctx, stale.id());
            throw new IllegalStateException("Selection change accepted");
        } catch (IllegalStateException rejected) {
            require(rejected.getMessage().contains("失效"), rejected.getMessage());
        }
        Selections.apply(ctx, street);
        var all = new ClipboardOps.Options(false, false, false);
        var clearing = BlueprintLibrary.preview(ctx, selected, model.revision(), pivot, placement, all);
        require(clearing.changes() == 165, "Include-air difference " + clearing.changes());
        ctx.edits().cancel(clearing.id());
        int limit = ctx.session().getBlockChangeLimit();
        try {
            ctx.session().setBlockChangeLimit(12);
            BlueprintLibrary.preview(ctx, selected, model.revision(), pivot, placement, SOLID);
            throw new IllegalStateException("Invalid allowance");
        } catch (IllegalArgumentException rejected) {
            require(rejected.getMessage().contains("限制"), rejected.getMessage());
        } finally {
            ctx.session().setBlockChangeLimit(limit);
        }
        verify(ctx, false);
        System.out.println("FILE_PREVIEW PASS file revision, selection, limit, cancel, 164 solid / 165 include air, anchor " + landing);
    }

    private static void verify(EditContext ctx, boolean placed) throws Exception {
        require(ctx.session().getClipboard() == shared, "Shared clipboard changed");
        for (var e : expected.entrySet()) {
            var actual = ctx.world().getBlock(e.getKey());
            require(placed ? actual.getAsString().equals(e.getValue()) : actual.getBlockType().getMaterial().isAir(),
                    e.getKey() + " expected " + (placed ? e.getValue() : "air") + " got " + actual);
        }
        require(ctx.world().getBlock(placement.target().add(2, 1, 0)).getBlockType() == BlockTypes.GOLD_BLOCK,
                "Air option lost");
    }

    public static void before(EditContext ctx) throws Exception {
        verify(ctx, false);
    }

    public static void after(EditContext ctx) throws Exception {
        verify(ctx, true);
        require(ctx.edits().history(ctx, false).changes() == expected.size(), "Unexpected history size");
        verify(ctx, false);
        System.out.println("PLACEMENT_CHECK PASS 164 exact block states, street anchor, air, clipboard, undo 0 residual");
    }
}
