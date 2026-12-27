// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.List;

import static top.aihmc.voxitect.world.BrushOps.Mode;

public final class BrushCheck {
    private static final BlockVector3 UP = BlockVector3.at(0, 1, 0);
    public static volatile BlockVector3 biome;
    public static volatile String targetBiome;

    private BrushCheck() {}

    private static void check(boolean ok, Object message) {
        if (!ok) {
            throw new IllegalStateException("F9 " + message);
        }
    }

    private static Edits.Preview preview(EditContext ctx, Mode mode, int radius, int amount, int threshold,
                                         BlockVector3... path) throws Exception {
        var stroke = new BrushOps.Stroke(List.of(path), radius, 100, 0, 1, 98, 4, true, ShapeOps.Filter.ANY);
        var palette = new BrushOps.Palette("red_concrete", "blue_concrete", targetBiome, true, false,
                false, BrushOps.Interpolation.BEZIER, mode == Mode.CRACK, true);
        var shape = new BrushOps.Shape(amount, threshold, 512, true, false, UP, BlockVector3.at(1, 1, 1), false);
        return BrushOps.preview(ctx, Selections.read(ctx), new BrushOps.Request(mode, stroke, palette, shape));
    }

    private static void commit(EditContext ctx, Edits.Preview preview) throws Exception {
        check(preview.changes() > 0, preview);
        var result = ctx.edits().confirm(ctx, preview.id());
        check(!result.partial() && result.changes() == preview.changes(), result);
        for (var cell : preview.samples()) {
            check(ctx.world().getBlock(cell.point()).getAsString().equals(cell.state()), cell);
        }
    }

    private static void undo(EditContext ctx, Edits.Preview preview) {
        var result = ctx.edits().history(ctx, false);
        check(result.changes() == preview.changes(), preview.name() + " undo " + result + " " + preview.changes());
        System.out.println("BRUSH_CASE " + preview.name() + " " + preview.changes() + " " + preview.note());
    }

    private static void verify(EditContext ctx, Edits.Preview preview) throws Exception {
        commit(ctx, preview);
        undo(ctx, preview);
    }

    private static void island(EditContext ctx, BlockVector3 p) throws Exception {
        var world = ctx.world();
        var island = Selections.apply(ctx, new Box(p.add(-5, -2, -5), p.add(5, 0, 5)));
        try (var edit = ctx.open()) {
            edit.setBlocks(Selections.require(ctx, island), BlockTypes.STONE.getDefaultState());
        }
        Selections.apply(ctx, new Box(p.add(-5, -2, -5), p.add(5, 8, 5)));
        var paint = preview(ctx, Mode.PAINT, 2, 0, 50, p);
        check(paint.changes() == 13 && paint.samples().stream().allMatch(s -> s.point().getY() == p.getY()),
                "surface " + paint);
        verify(ctx, paint);
        var noise = preview(ctx, Mode.NOISE, 4, 0, 50, p);
        check(noise.samples().stream().map(Edits.Sample::state).distinct().count() == 2, "noise palette");
        check(noise.samples().equals(preview(ctx, Mode.NOISE, 4, 0, 50, p).samples()), "unstable noise");
        var fixed = preview(ctx, Mode.NOISE, 4, 0, 50, p);
        verify(ctx, fixed);
        var left = p.add(-4, 0, 0);
        var right = p.add(4, 0, 0);
        var gradient = preview(ctx, Mode.GRADIENT, 1, 0, 50, left, right);
        commit(ctx, gradient);
        check(world.getBlock(left).getBlockType() == BlockTypes.RED_CONCRETE
                && world.getBlock(right).getBlockType() == BlockTypes.BLUE_CONCRETE, "gradient");
        undo(ctx, gradient);
        var fill = preview(ctx, Mode.FILL, 1, 0, 50, p);
        check(fill.changes() == 363, "flood " + fill.changes());
        verify(ctx, fill);
        verify(ctx, preview(ctx, Mode.CRACK, 4, 0, 30, p));
        var raised = preview(ctx, Mode.RAISE, 2, 1, 50, p);
        check(raised.changes() == 13, raised);
        verify(ctx, raised);
        verify(ctx, preview(ctx, Mode.LEVEL, 2, 2, 50, p));
        var ramp = preview(ctx, Mode.SLOPE, 1, 3, 50, left, right);
        commit(ctx, ramp);
        check(world.getBlock(right.add(0, 3, 0)).getBlockType() == BlockTypes.STONE
                && world.getBlock(left.add(UP)).getBlockType() == BlockTypes.AIR, "slope");
        undo(ctx, ramp);
        verify(ctx, preview(ctx, Mode.SCULPT, 2, 2, 50, p));
        verify(ctx, preview(ctx, Mode.ROCK, 3, 0, 50, p));
        verify(ctx, preview(ctx, Mode.WELD, 2, 0, 29, p));
        verify(ctx, preview(ctx, Mode.MELT, 2, 0, 30, p));
        verify(ctx, preview(ctx, Mode.ROUGH, 2, 0, 15, p));
        verify(ctx, preview(ctx, Mode.DISTORT, 3, 4, 50, p));
        world.setBlock(p, BlockTypes.GOLD_BLOCK.getDefaultState());
        verify(ctx, preview(ctx, Mode.BLEND, 2, 0, 50, p));
        world.setBlock(p, BlockTypes.STONE.getDefaultState());
        world.setBlock(p.add(UP), BlockTypes.STONE.getDefaultState());
        var smooth = preview(ctx, Mode.HEIGHT_SMOOTH, 2, 0, 50, p.add(UP));
        commit(ctx, smooth);
        check(world.getBlock(p.add(UP)).getBlockType() == BlockTypes.AIR, "height smoothing");
        undo(ctx, smooth);
    }

    private static void cave(EditContext ctx, BlockVector3 p) throws Exception {
        var roof = p.add(0, 2, 0);
        var fin = p.add(-1, 0, 0);
        var world = ctx.world();
        try (var edit = ctx.open()) {
            for (int z = -3; z <= 3; z++) {
                for (int x = -3; x <= 3; x++) {
                    edit.setBlock(roof.add(x, 0, z), BlockTypes.GOLD_BLOCK.getDefaultState());
                    edit.setBlock(p.add(x, -3, z), BlockTypes.DEEPSLATE.getDefaultState());
                }
                for (int y = -2; y < 2; y++) {
                    edit.setBlock(p.add(-2, y, z), BlockTypes.STONE.getDefaultState());
                }
            }
            edit.setBlock(fin, BlockTypes.STONE.getDefaultState());
            edit.setBlock(fin.add(0, -1, 0), BlockTypes.STONE.getDefaultState());
        }
        Selections.apply(ctx, new Box(p.add(-2, -2, -2), p.add(2, 2, 2)));
        var height = preview(ctx, Mode.HEIGHT_SMOOTH, 2, 0, 50, p);
        check(height.changes() == 0, "height map touched cave " + height);
        var volume = preview(ctx, Mode.SMOOTH, 2, 0, 50, p);
        commit(ctx, volume);
        check(world.getBlock(fin).getBlockType() == BlockTypes.AIR, "missed cave wall");
        check(world.getBlock(roof).getBlockType() == BlockTypes.GOLD_BLOCK, "roof breached");
        check(world.getBlock(p).getBlockType() == BlockTypes.AIR
                && world.getBlock(p.add(UP)).getBlockType() == BlockTypes.AIR, "sealed passage");
        check(volume.samples().stream().noneMatch(s -> s.state().contains("gold")), "roof material leaked");
        undo(ctx, volume);
        check(world.getBlock(fin).getBlockType() == BlockTypes.STONE, "restore cave");
        System.out.println("CAVE_CHECK PASS height=0 volume=" + volume.changes() + " roof and passage intact");
    }

    private static void biomes(EditContext ctx, BlockVector3 p) throws Exception {
        biome = BiomeCell.origin(p);
        var other = biome.add(4, 0, 0);
        var world = ctx.world();
        var before = world.getBiome(biome);
        Selections.apply(ctx, new Box(biome, biome.add(2, 3, 3)));
        targetBiome = "minecraft:plains";
        var clipped = preview(ctx, Mode.BIOME, 0, 0, 50, biome);
        check(clipped.matched() == 0 && clipped.changes() == 0, "partial cell accepted " + clipped);
        var selection = Selections.apply(ctx, new Box(biome, other.add(3, 3, 3)));
        targetBiome = before.getId();
        var unchanged = preview(ctx, Mode.BIOME, 0, 0, 50, biome);
        check(unchanged.matched() == 1 && unchanged.changes() == 0, "no-op " + unchanged);
        targetBiome = before.getId().equals("minecraft:desert") ? "minecraft:plains" : "minecraft:desert";
        var changed = preview(ctx, Mode.BIOME, 0, 0, 50, biome);
        check(changed.changes() == 1 && changed.biomeCells().equals(List.of(biome)), changed);
        commit(ctx, changed);
        check(world.getBiome(biome).getId().equals(targetBiome) && world.getBiome(other).equals(before)
                && world.getBiome(biome.add(3, 3, 3)).getId().equals(targetBiome), "adjacent biome affected");
        var jungle = com.sk89q.worldedit.world.biome.BiomeTypes.get("minecraft:jungle");
        world.setBiome(BiomeCell.writePoint(other), jungle);
        var place = new Placement(biome.add(8, 0, 0), 0, false, false);
        var copy = new ClipboardOps.Request(ClipboardOps.Mode.CLONE, biome, place,
                new ClipboardOps.Options(false, false, true), "air");
        var result = ClipboardOps.preview(ctx, selection, copy);
        check(result.changes() == 2, "collapsed biomes " + result);
        commit(ctx, result);
        check(world.getBiome(place.target()).getId().equals(targetBiome)
                && world.getBiome(place.target().add(4, 0, 0)).equals(jungle), "lost biome pair");
        undo(ctx, result);
        check(world.getBiome(place.target()).equals(before) && world.getBiome(place.target().add(4, 0, 0)).equals(before),
                "biome paste residual");
        world.setBiome(BiomeCell.writePoint(other), before);
        System.out.println("BIOME_CHECK PASS partial cell excluded, two adjacent quart cells copied and restored");
    }

    public static void run(EditContext ctx) throws Exception {
        var p = ctx.actor().getBlockIn().toVector().toBlockPoint();
        island(ctx, p.add(-9, 7, -12));
        cave(ctx, p.add(6, 7, -12));
        biomes(ctx, p.add(0, 4, 0));
        Selections.apply(ctx, new Box(p.add(-6, -1, 8), p.add(10, -1, 20)));
    }
}
