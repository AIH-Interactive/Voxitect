// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RoadCheck {
    public static volatile BlockVector3 start;
    public static volatile BlueprintLibrary.Model model;
    private static final Map<BlockVector3, BaseBlock> before = new LinkedHashMap<>();
    private static final ClipboardOps.Options SOLID = new ClipboardOps.Options(true, false, false);

    private RoadCheck() {}

    private static void check(boolean ok, Object message) {
        if (!ok) {
            throw new IllegalStateException("F10 " + message);
        }
    }

    private static BlueprintLibrary.Model save(EditContext ctx, BlockVector3 p, int length) throws Exception {
        var selection = Selections.apply(ctx, new Box(p.add(-4, 0, 0), p.add(4, 0, length - 1)));
        try (var edit = ctx.open()) {
            for (var q : Selections.require(ctx, selection)) {
                var type = q.getX() == p.getX() ? BlockTypes.WHITE_CONCRETE : BlockTypes.GRAY_CONCRETE;
                edit.setBlock(q, type.getDefaultState());
            }
        }
        Files.createDirectories(BlueprintLibrary.root().resolve("roads"));
        String name = "roads/concrete-road-9x" + length + ".schem";
        var prior = BlueprintLibrary.index(ctx).files().stream().filter(e -> e.path().equals(name)).findFirst().orElse(null);
        var file = BlueprintLibrary.save(ctx, selection, p, SOLID, name, prior);
        var inspected = BlueprintLibrary.inspect(ctx, file);
        var origin = inspected.origin();
        check(inspected.format().equals("Sponge v2") && inspected.blocks() == 9 * length
                && inspected.bounds().min().add(4, 0, 0).equals(origin), "profile dimensions/origin " + inspected);
        int white = 0;
        for (var voxel : inspected.voxels()) {
            if (voxel.point().getX() == origin.getX()) {
                check(voxel.state().equals("minecraft:white_concrete"), "wrong center");
                white++;
            } else {
                check(voxel.state().equals("minecraft:gray_concrete"), "wrong lane");
            }
        }
        check(white == length, "stripe count");
        System.out.println("ROAD_FILE PASS " + BlueprintLibrary.root().resolve(name)
                + " white=" + white + " gray=" + (8 * length) + " origin=" + origin);
        return inspected;
    }

    private static PathCurve.Node node(BlockVector3 p, int radius, int roll, String override) {
        return new PathCurve.Node(p, radius, roll, override);
    }

    private static Edits.Preview prepare(EditContext ctx, PathOps.Mode mode, List<PathCurve.Node> nodes,
                                         int degrees, int support, BlueprintLibrary.Revision profile) throws Exception {
        var options = new PathOps.Options(PathCurve.Kind.BEZIER, false, mode == PathOps.Mode.PIPE, 10, 2,
                degrees, 3, 20, support, false);
        var text = new PathOps.Lettering("路 A", "Noto Sans SC", 12, 1, false);
        var request = new PathOps.Request(mode, nodes, options, "gray_concrete", "white_concrete", "stone",
                profile, text, ShapeOps.Filter.ANY);
        return PathOps.preview(ctx, Selections.read(ctx), request);
    }

    private static void roundTrip(EditContext ctx, Edits.Preview preview) throws Exception {
        check(preview.changes() > 0 && preview.changes() == preview.samples().size(), preview.name());
        var originals = new LinkedHashMap<BlockVector3, BaseBlock>();
        for (var sample : preview.samples()) {
            originals.put(sample.point(), ctx.world().getFullBlock(sample.point()));
        }
        var actual = ctx.edits().confirm(ctx, preview.id());
        check(actual.changes() == preview.changes() && !actual.partial(), actual);
        for (var sample : preview.samples()) {
            check(ctx.world().getBlock(sample.point()).getAsString().equals(sample.state()), sample);
        }
        check(ctx.edits().history(ctx, false).changes() >= actual.changes(), "undo " + actual);
        for (var entry : originals.entrySet()) {
            check(ctx.world().getFullBlock(entry.getKey()).equals(entry.getValue()), entry);
        }
        System.out.println("PATH_CASE " + preview.name() + " " + actual.changes() + " " + preview.note());
    }

    private static void modeling(EditContext ctx, BlockVector3 a, BlueprintLibrary.Model deck) throws Exception {
        var b = a.add(0, 1, 10);
        var c = a.add(12, 2, 12);
        var d = a.add(12, 3, 23);
        var straight = List.of(node(a, 4, 0, ""), node(a.add(0, 0, 15), 4, 0, ""));
        var road = prepare(ctx, PathOps.Mode.ROAD, straight, 0, 2, deck.revision());
        check(road.changes() == 144 && road.note().contains("144 列未探到地面"), "unexpected supports " + road.note());
        check(road.samples().stream().filter(s -> s.state().endsWith("white_concrete")).count() == 16, "straight line");
        roundTrip(ctx, road);
        var nodes = List.of(node(a, 3, 0, ""), node(b, 4, 9, "red_concrete"),
                node(c, 5, -9, "black_concrete"), node(d, 4, 0, ""));
        var curve = prepare(ctx, PathOps.Mode.ROAD, nodes, 0, 0, deck.revision());
        check(curve.samples().stream().map(Edits.Sample::state).distinct().count() == 4, "per point materials");
        roundTrip(ctx, curve);
        var small = List.of(node(a, 2, 0, ""), node(a.add(0, 1, 6), 3, 15, ""));
        for (var mode : List.of(PathOps.Mode.PIPE, PathOps.Mode.BOX, PathOps.Mode.STRIP, PathOps.Mode.SUPER)) {
            roundTrip(ctx, prepare(ctx, mode, small, 0, 0, null));
        }
        var net = List.of(node(a, 1, 0, ""), node(a.add(4, 0, 0), 1, 0, ""),
                node(a.add(0, 0, 5), 1, 0, ""), node(a.add(4, 1, 5), 1, 0, ""));
        for (var mode : List.of(PathOps.Mode.PATCH, PathOps.Mode.FAN, PathOps.Mode.MESH, PathOps.Mode.LATHE)) {
            roundTrip(ctx, prepare(ctx, mode, net, 360, 0, null));
        }
        var lettering = prepare(ctx, PathOps.Mode.TEXT, List.of(net.get(0)), 0, 0, null);
        check(lettering.samples().stream().allMatch(s -> s.point().getX() == a.getX() && s.point().getY() >= a.getY()
                && s.point().getZ() >= a.getZ()), "letter bounds");
        roundTrip(ctx, lettering);

        var corner = a.add(2, 0, 0);
        Selections.apply(ctx, new Box(corner, corner.add(0, 1, 0)));
        try (var edit = ctx.open()) {
            edit.setBlock(corner, BlockTypes.STONE.getDefaultState());
            edit.setBlock(corner.add(0, 1, 0), BlockTypes.GOLD_BLOCK.getDefaultState());
        }
        var axis = List.of(net.get(0));
        var array = prepare(ctx, PathOps.Mode.ARRAY, axis, 90, 0, null);
        check(array.changes() == 6, "rotational copies " + array.changes());
        roundTrip(ctx, array);
        var twist = prepare(ctx, PathOps.Mode.TWIST, axis, 90, 0, null);
        check(twist.changes() == 2, "twist " + twist.changes());
        roundTrip(ctx, twist);
    }

    public static boolean hand() {
        return !"roadbezier".equals(System.getProperty("voxitect.test.story"));
    }

    public static void run(EditContext ctx) throws Exception {
        var foot = ctx.actor().getBlockIn().toVector().toBlockPoint();
        start = foot.add(-7, -1, 5);
        var full = save(ctx, foot.add(20, -1, -18), 16);
        var shortRoad = save(ctx, start.add(0, 0, -2), 3);
        model = hand() ? shortRoad : full;
        modeling(ctx, foot.add(-20, 18, -27), full);
        Selections.apply(ctx, new Box(foot.add(-17, -1, -1), foot.add(17, -1, 35)));
        check(ClipboardOps.inspect(ctx) == null, "Road import replaced the shared clipboard");
    }

    public static void remember(EditContext ctx, Edits.Preview draft, List<PathCurve.Node> nodes) {
        check(draft.changes() >= 180 && draft.changes() == draft.samples().size(), draft.name() + draft.changes());
        var rows = new java.util.TreeMap<Integer, java.util.TreeSet<Integer>>();
        var stripes = new java.util.HashSet<BlockVector3>();
        for (int x = -4; x <= 4; x++) {
            var p = start.add(x, 0, 0);
            check(ctx.world().getBlock(p).getBlockType() == (x == 0 ? BlockTypes.WHITE_CONCRETE
                    : BlockTypes.GRAY_CONCRETE), "broken joint " + p);
            rows.computeIfAbsent(p.getZ(), z -> new java.util.TreeSet<>()).add(p.getX());
        }
        stripes.add(start);
        for (var sample : draft.samples()) {
            var p = sample.point();
            before.put(p, ctx.world().getFullBlock(p));
            check(rows.computeIfAbsent(p.getZ(), z -> new java.util.TreeSet<>()).add(p.getX()), "stacked deck " + p);
            if (sample.state().equals("minecraft:white_concrete")) {
                stripes.add(p);
            } else {
                check(sample.state().equals("minecraft:gray_concrete"), sample);
            }
        }
        var last = nodes.get(nodes.size() - 1).position();
        check(stripes.contains(last) && last.getY() == start.getY() + 3, "wrong end " + last);
        check(rows.firstKey() == start.getZ() && rows.lastKey() == last.getZ()
                && rows.size() == last.getZ() - start.getZ() + 1, "missing row " + rows.keySet());
        for (var row : rows.entrySet()) {
            var xs = row.getValue();
            check(xs.size() == xs.last() - xs.first() + 1, "seam " + row);
        }
        var curve = PathCurve.sample(nodes, hand() ? PathCurve.Kind.CATMULL : PathCurve.Kind.BEZIER, false, 15);
        for (var point : curve) {
            var p = point.block();
            check(stripes.stream().anyMatch(q -> p.getX() == q.getX() && p.getZ() == q.getZ() && Math.abs(p.getY() - q.getY()) <= 1),
                    "stripe gap " + p);
        }
        check(rows.get(start.getZ()).size() == 9 && rows.get(last.getZ()).size() == 9, "width " + rows);
        System.out.println("ROAD_GEOMETRY PASS hand=" + hand() + " nodes=" + nodes.size()
                + " changed=" + draft.changes() + " stripe=" + stripes.size() + " rows=" + rows.size());
    }

    public static void verify(EditContext ctx, Edits.Preview draft, boolean undone) {
        for (var sample : draft.samples()) {
            var p = sample.point();
            var actual = ctx.world().getFullBlock(p);
            check(undone ? actual.equals(before.get(p)) : actual.toImmutableState().getAsString().equals(sample.state()),
                    "world mismatch " + p + " " + actual);
        }
        for (int row = -2; row <= 0; row++) {
            for (int x = -4; x <= 4; x++) {
                var p = start.add(x, 0, row);
                check(ctx.world().getBlock(p).getBlockType() == (x == 0 ? BlockTypes.WHITE_CONCRETE
                        : BlockTypes.GRAY_CONCRETE), "source changed " + p);
            }
        }
        System.out.println("ROAD_READBACK PASS undone=" + undone + " changed=" + draft.changes() + " preserved=27");
    }
}
