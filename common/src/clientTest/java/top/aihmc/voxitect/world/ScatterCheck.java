// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ScatterCheck {
    public static volatile List<BlueprintLibrary.Model> models;
    public static volatile List<BlockVector3> sites;
    private static final Map<BlockVector3, BaseBlock> before = new LinkedHashMap<>();
    // ScatterLayout mixes world Y into the seed. Match the reference hillside on every flat-world preset.
    private static final int BASE_Y = 7;

    private ScatterCheck() {}

    private static void check(boolean ok, Object message) {
        if (!ok) {
            throw new IllegalStateException("F11 " + message);
        }
    }

    private static int height(int z) {
        return BASE_Y + Math.floorDiv(z - 4, 6);
    }

    public static boolean draw() {
        return !"scatterseed".equals(System.getProperty("voxitect.test.story"));
    }

    private static BlueprintLibrary.Model sample(EditContext ctx, int x, int halfX, int halfZ, String name)
            throws Exception {
        var center = BlockVector3.at(x, BASE_Y + 2, -15);
        var selection = Selections.apply(ctx, new Box(center.add(-halfX, 0, -halfZ), center.add(halfX, 3, halfZ)));
        try (var edit = ctx.open()) {
            for (var p : Selections.require(ctx, selection)) {
                var delta = p.subtract(center);
                boolean corner = Math.abs(delta.getX()) == halfX && Math.abs(delta.getZ()) == halfZ;
                var type = switch (delta.getY()) {
                    case 0 -> BlockTypes.SMOOTH_STONE;
                    case 3 -> delta.getX() == 0 && delta.getZ() == -halfZ ? BlockTypes.CARVED_PUMPKIN
                            : halfX == 1 ? BlockTypes.ORANGE_CONCRETE : BlockTypes.CYAN_CONCRETE;
                    default -> corner ? BlockTypes.DARK_OAK_LOG : delta.getX() == 0 && delta.getZ() == 0
                            ? BlockTypes.SHROOMLIGHT : BlockTypes.AIR;
                };
                edit.setBlock(p, type.getDefaultState());
            }
        }
        var existing = BlueprintLibrary.index(ctx).files().stream().filter(f -> f.path().equals(name))
                .findFirst().orElse(null);
        var file = BlueprintLibrary.save(ctx, selection, center, new ClipboardOps.Options(true, false, false), name, existing);
        return BlueprintLibrary.inspect(ctx, file);
    }

    private static ScatterOps.Result generate(EditContext ctx, List<BlockVector3> points, int chance,
                                               boolean ground, int fall, int lift, int support) throws Exception {
        var options = new ScatterOps.Options(9, chance, 2, 50, 1, 10, ground, 3, lift, fall, support, "stone");
        var pool = List.of(new ScatterOps.Source(models.get(0).revision(), 0),
                new ScatterOps.Source(models.get(models.size() - 1).revision(), 5));
        return ScatterOps.preview(ctx, Selections.read(ctx), new ScatterOps.Request(pool, options, List.of(),
                points, false, ShapeOps.Filter.ANY));
    }

    public static void run(EditContext ctx) throws Exception {
        models = List.of(sample(ctx, -11, 1, 1, "orange-3x3.schem"), sample(ctx, 10, 3, 2, "cyan-7x5.schem"));
        try (var edit = ctx.open()) {
            for (int z = 1; z <= 41; z++) {
                for (int x = -22; x <= 22; x++) {
                    edit.setBlock(BlockVector3.at(x, height(z), z), BlockTypes.MOSS_BLOCK.getDefaultState());
                }
            }
        }
        var points = new ArrayList<BlockVector3>();
        for (int z : List.of(9, 21, 33)) {
            for (int x : List.of(-11, 0, 11)) {
                points.add(BlockVector3.at(x, height(z), z));
            }
        }
        sites = List.copyOf(points);
        Selections.apply(ctx, new Box(BlockVector3.at(-18, BASE_Y, 4), BlockVector3.at(18, BASE_Y + 10, 38)));
        var options = new ScatterOps.Options(42, 72, 2, 40, -1, 10, true, 64, 2, 0, 6, "stone");
        var pool = List.of(new ScatterOps.Source(models.get(0).revision(), 3),
                new ScatterOps.Source(models.get(models.size() - 1).revision(), 2));
        var scatter = ScatterOps.preview(ctx, Selections.read(ctx), new ScatterOps.Request(pool, options,
                List.of(), List.of(), true, ShapeOps.Filter.ANY));
        check(scatter.stamps().size() == 10 && scatter.preview().changes() == 877,
                "seeded slope changes=" + scatter.preview().changes() + " " + scatter.preview().note());
        System.out.println("SCATTER_SEED PASS height=" + BASE_Y + " stamps=10 changes=877");
        var center = sites.get(1);
        var sky = center.add(0, 24, 0);
        var none = generate(ctx, sites, 0, true, 0, 0, 0);
        check(none.absent() == sites.size() && none.preview().changes() == 0, "chance");
        var missing = generate(ctx, List.of(sky), 100, true, 0, 0, 0);
        check(missing.missed() == 1 && missing.stamps().isEmpty() && missing.preview().changes() == 0, "snap miss");
        var fallMiss = generate(ctx, List.of(sky), 100, false, 2, 0, 0);
        check(fallMiss.missed() == 1 && fallMiss.stamps().isEmpty(), "gravity miss");
        var unsupported = generate(ctx, List.of(sky), 100, false, 0, 0, 2);
        check(unsupported.unsupported() == 35 && unsupported.foundations() == 0, "missed support");
        var fall = generate(ctx, List.of(center, center.add(2, 0, 0)), 100, true, 5, 4, 0);
        var stamp = fall.stamps().get(0);
        check(fall.stamps().size() == 1 && fall.rejected() == 1 && stamp.source() == 1, "weighted placement");
        check(stamp.placement().target().getY() == center.getY() + 2, "fall through slope " + stamp.placement());
        check(stamp.bounds().size().equals(BlockVector3.at(5, 4, 7)), "rotated dimensions");
        var stale = generate(ctx, List.of(center), 100, true, 0, 2, 5);
        var file = SchematicFiles.resolve(BlueprintLibrary.root(), models.get(models.size() - 1).revision().entry());
        var time = Files.getLastModifiedTime(file);
        var bytes = Files.readAllBytes(file);
        try {
            bytes[4] ^= 1;
            Files.write(file, bytes);
            Files.setLastModifiedTime(file, time);
            ctx.edits().confirm(ctx, stale.preview().id());
            throw new IllegalStateException("stale scatter accepted");
        } catch (IOException error) {
            check(error.getMessage().contains("内容"), error);
        } finally {
            bytes[4] ^= 1;
            Files.write(file, bytes);
            Files.setLastModifiedTime(file, time);
        }
        check(ctx.world().getBlock(center.add(0, 3, 0)).getBlockType().getMaterial().isAir(), "partial stale paste");
        var draft = generate(ctx, List.of(center), 100, true, 0, 2, 5);
        try (var edit = ctx.open()) {
            edit.setBlock(center, BlockTypes.GOLD_BLOCK.getDefaultState());
        }
        var markers = ctx.edits().review(ctx, draft.preview().id());
        check(markers.points().contains(Edits.point(center)), "Missing support conflict " + markers);
        try {
            ctx.edits().confirm(ctx, draft.preview().id());
            throw new IllegalStateException("ground changed after preview");
        } catch (IllegalStateException rejected) {
            check(rejected.getMessage().contains("失效"), rejected);
        }
        try (var edit = ctx.open()) {
            edit.setBlock(center, BlockTypes.MOSS_BLOCK.getDefaultState());
        }
        check(ClipboardOps.inspect(ctx) == null, "scatter replaced clipboard");
        System.out.println("SCATTER_RULES PASS chance=0 weight=0 slopeFall=3 missedGround=1 missedFall=1 "
                + "unsupported=35 rotated=5x7 staleFile=reject staleFloor=reject");
    }

    public static void remember(EditContext ctx, List<ScatterOps.Stamp> stamps, Edits.Preview preview) {
        check(stamps.size() >= 3 && stamps.stream().map(ScatterOps.Stamp::source).distinct().count() == 2, stamps);
        check(preview.changes() == preview.samples().size(), "truncated preview");
        var actual = new LinkedHashMap<BlockVector3, String>();
        for (var sample : preview.samples()) {
            actual.put(sample.point(), sample.state());
            before.put(sample.point(), ctx.world().getFullBlock(sample.point()));
        }
        int expected = 0;
        int foundation = 0;
        for (int i = 0; i < stamps.size(); i++) {
            var stamp = stamps.get(i);
            for (int j = 0; j < i; j++) {
                check(ScatterLayout.separated(stamp.bounds(), stamps.get(j).bounds(), 2, 40), "spacing " + i);
            }
            var model = models.get(stamp.source());
            var target = stamp.placement().target();
            check(target.getY() == height(target.getZ()) + 3 || target.getY() == height(target.getZ()) + 4, "snap " + target);
            for (var voxel : model.voxels()) {
                var p = stamp.placement().project(voxel.point(), model.origin());
                String state = actual.get(p);
                check(state != null, "missing transformed block " + p);
                if (voxel.state().contains("carved_pumpkin")) {
                    var facing = List.of("north", "east", "south", "west").get(stamp.placement().turns());
                    check(state.contains("facing=" + facing), state + " expected " + facing);
                } else {
                    check(state.equals(voxel.state()), p + " " + state + " vs " + voxel.state());
                }
                expected++;
                if (voxel.point().getY() == model.bounds().min().getY()) {
                    for (int y = height(p.getZ()) + 1; y < p.getY(); y++) {
                        check("minecraft:stone".equals(actual.get(p.withY(y))), "support gap " + p.withY(y));
                        foundation++;
                    }
                }
            }
            System.out.println("SCATTER_ITEM #" + i + " " + model.revision().entry().name() + " " + stamp.placement());
        }
        check(expected + foundation == preview.changes() && foundation > 0, preview.note());
        System.out.println("SCATTER_LAYOUT PASS count=" + stamps.size() + " buildings=" + expected
                + " supports=" + foundation + " " + preview.note());
    }

    public static void verify(EditContext ctx, Edits.Preview draft, boolean undo) {
        for (var sample : draft.samples()) {
            var now = ctx.world().getFullBlock(sample.point());
            check(undo ? before.get(sample.point()).equals(now) : now.toImmutableState().getAsString().equals(sample.state()),
                    "readback " + sample.point());
        }
        check(ClipboardOps.inspect(ctx) == null, "shared clipboard");
        System.out.println("SCATTER_READBACK PASS undo=" + undo + " changes=" + draft.changes());
    }
}
