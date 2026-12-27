// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.transform.BlockTransformExtent;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PathOps {
    public enum Mode {
        ROAD("公路", 2), STRIP("带状路径", 2), PIPE("圆形管道", 2), BOX("方形管道", 2),
        PATCH("贝塞尔曲面", 4), FAN("三角扇", 3), MESH("三角带", 3),
        LATHE("绕轴回转", 3), SUPER("超二次曲面", 2), TEXT("文字建造", 1),
        ARRAY("旋转阵列", 1), TWIST("扭转选区", 1);

        public final String label;
        public final int minimum;

        Mode(String label, int minimum) {
            this.label = label;
            this.minimum = minimum;
        }

        public boolean sweep() {
            return this == ROAD || this == STRIP || this == PIPE || this == BOX;
        }

        public boolean transform() {
            return this == ARRAY || this == TWIST;
        }
    }

    public record Lettering(String value, String font, int size, int turns, boolean flat) {}

    public record Options(PathCurve.Kind curve, boolean closed, boolean hollow, int sag, int columns,
                          int degrees, int copies, int exponent, int supportDepth, boolean keepExisting) {
        public Options {
            if (degrees < -1440 || degrees > 1440 || copies < 1 || copies > 256
                    || supportDepth < 0 || supportDepth > 128) {
                throw new IllegalArgumentException("角度 ±1440°，副本 1–256，向下支撑 0–128 格");
            }
        }
    }

    public record Request(Mode mode, List<PathCurve.Node> nodes, Options options, String material,
                          String stripe, String foundation, BlueprintLibrary.Revision profile, Lettering text,
                          ShapeOps.Filter filter) {
        public Request {
            nodes = List.copyOf(nodes);
            if (nodes.isEmpty() || nodes.size() > 1024) {
                throw new IllegalArgumentException(mode.label + "需要 " + mode.minimum + "–1024 个点");
            }
            if (profile != null && mode != Mode.ROAD) {
                throw new IllegalArgumentException("仅公路支持蓝图截面");
            }
        }
    }

    private PathOps() {}

    public static Edits.Preview preview(EditContext ctx, Selections.Snapshot selection, Request request)
            throws Exception {
        var mode = request.mode;
        if (request.nodes.size() < mode.minimum) {
            throw new IllegalArgumentException(mode.label + "至少需要 " + mode.minimum + " 个点");
        }
        try (var edit = ctx.open()) {
            var plan = new BlockPlan(ctx, edit, selection, request.filter);
            if (mode.transform()) {
                var region = Selections.require(ctx, selection);
                return transform(plan, region, request);
            }
            plan.require("region.set");
            String note;
            if (mode.sweep()) {
                note = sweep(ctx, plan, request);
            } else {
                note = surface(plan, request);
            }
            return plan.offer(mode.label, note, (current, writer) -> {
                if (request.profile != null) {
                    BlueprintLibrary.check(current, request.profile);
                }
            });
        }
    }

    private static String surface(BlockPlan plan, Request r) throws Exception {
        var nodes = r.nodes;
        var options = r.options;
        var points = switch (r.mode) {
            case PATCH -> PathSurface.patch(nodes, options.columns);
            case MESH, FAN -> PathSurface.triangles(nodes, r.mode == Mode.FAN, options.closed);
            case LATHE -> PathSurface.lathe(nodes, options.degrees);
            case SUPER -> PathSurface.superquadric(nodes.get(0), nodes.get(1), options.exponent, options.hollow);
            case TEXT -> PathSurface.text(nodes.get(0).position(), r.text);
            default -> throw new IllegalArgumentException("请选择曲面或形体");
        };
        var material = plan.pattern(r.material);
        for (var p : points) {
            if (!options.keepExisting || plan.read(p).getBlockType().getMaterial().isAir()) {
                plan.put(p, material.applyBlock(p));
            }
        }
        return "控制点 " + nodes.size() + " · 栅格化 " + points.size() + " 格";
    }

    private record Road(Clipboard clipboard, int width, int length) {
        static Road load(EditContext ctx, BlueprintLibrary.Revision file) throws Exception {
            var clip = BlueprintLibrary.load(ctx, file);
            var size = clip.getDimensions();
            if (size.getY() != 1 || size.getX() % 2 == 0 || size.getX() > 65) {
                throw new IllegalArgumentException("路面蓝图需单层，X 为奇数宽度（至多 65），Z 为行进方向");
            }
            return new Road(clip, size.getX(), size.getZ());
        }

        BaseBlock block(PathMesh.Cell c) {
            var p = clipboard.getMinimumPoint().add(c.column(width), 0, c.row(length));
            return clipboard.getFullBlock(p);
        }
    }

    private static String sweep(EditContext ctx, BlockPlan plan, Request r) throws Exception {
        var options = r.options;
        var line = PathCurve.sample(r.nodes, options.curve, options.closed, options.sag);
        boolean deck = r.mode == Mode.ROAD || r.mode == Mode.STRIP;
        var road = r.profile == null ? null : Road.load(ctx, r.profile);
        if (road != null) {
            plan.require("clipboard.paste");
        }
        var mesh = deck ? PathMesh.deck(line) : PathMesh.tube(line, r.mode == Mode.BOX, options.hollow);
        var palette = new HashMap<String, Pattern>();
        if (road == null) {
            palette.put("", plan.pattern(r.material));
        }
        var stripe = road == null && r.mode == Mode.ROAD ? plan.pattern(r.stripe) : null;
        var floor = options.supportDepth > 0 ? plan.pattern(r.foundation) : null;
        var blocks = new LinkedHashMap<BlockVector3, BaseBlock>();
        for (var e : mesh.entrySet()) {
            var p = e.getKey();
            if (options.keepExisting && !plan.read(p).getBlockType().getMaterial().isAir()) {
                continue;
            }
            var cell = e.getValue();
            BaseBlock block;
            if (cell.stripe() && stripe != null) {
                block = stripe.applyBlock(p);
            } else if (road != null && (cell.material().isBlank() || cell.stripe())) {
                block = road.block(cell);
            } else {
                if (!palette.containsKey(cell.material())) {
                    palette.put(cell.material(), plan.pattern(cell.material()));
                }
                block = palette.get(cell.material()).applyBlock(p);
            }
            if (block.getBlockType() == BlockTypes.STRUCTURE_VOID || road != null && block.getBlockType().getMaterial().isAir()) {
                continue;
            }
            blocks.put(p, orient(block, cell.tangent()));
        }
        int misses = floor == null ? 0 : foundation(plan, blocks, floor, options.supportDepth);
        blocks.forEach(plan::put);
        String note = r.nodes.size() + " 点 · " + Math.round(line.get(line.size() - 1).distance() * 10) / 10.0 + " 格";
        if (road != null) {
            note += " · " + road.width + "×" + road.length + " 路面逐行循环";
        }
        if (misses > 0) {
            note += " · " + misses + " 列未探到地面，未填支撑";
        }
        return note;
    }

    private static BaseBlock orient(BaseBlock block, Vector3 tangent) {
        if (block.getStates().isEmpty()) {
            return block;
        }
        double angle = Math.atan2(tangent.getX(), tangent.getZ());
        int turns = (int) Math.round(angle * 2 / Math.PI);
        if (block.getBlockType().getId().endsWith("_stairs") && tangent.getY() < 0) {
            turns += 2;
        }
        return BlockTransformExtent.transform(block, new AffineTransform().rotateY(90.0 * turns));
    }

    static int foundation(BlockPlan plan, Map<BlockVector3, BaseBlock> blocks, Pattern fill, int depth) {
        var bottoms = new LinkedHashMap<BlockVector3, BlockVector3>();
        for (var p : blocks.keySet()) {
            if (!blocks.get(p).getBlockType().getMaterial().isAir()) {
                bottoms.merge(p.withY(0), p, (a, b) -> a.getY() < b.getY() ? a : b);
            }
        }
        int misses = 0;
        for (var base : bottoms.values()) {
            int gap = 0;
            while (gap <= depth) {
                var q = base.add(0, -1 - gap, 0);
                if (!plan.inHeight(q)) {
                    gap = depth + 1;
                    break;
                }
                var material = plan.read(q).getBlockType().getMaterial();
                if (!material.isAir() && !material.isLiquid()) {
                    break;
                }
                gap++;
            }
            if (gap > depth) {
                misses++;
                continue;
            }
            for (int i = 1; i <= gap; i++) {
                var p = base.add(0, -i, 0);
                plan.put(p, fill.applyBlock(p));
            }
        }
        return misses;
    }

    private static Edits.Preview transform(BlockPlan plan, Region region, Request r) throws Exception {
        boolean twist = r.mode == Mode.TWIST;
        int copies = twist ? 1 : r.options.copies;
        if (r.options.degrees == 0) {
            throw new IllegalArgumentException("请输入非零角度");
        }
        plan.require(twist ? "region.deform" : "region.stack");
        Edits.checkLimit(-1, region.getVolume() * copies);
        var pivot = r.nodes.get(0).position();
        var source = new LinkedHashMap<BlockVector3, BaseBlock>();
        for (var p : region) {
            var block = plan.read(p);
            if (!block.getBlockType().getMaterial().isAir()) {
                source.put(p, block);
            }
        }
        if (twist) {
            plan.requireAll();
            source.keySet().forEach(p -> plan.put(p, BlockTypes.AIR.getDefaultState().toBaseBlock()));
        }
        int low = region.getMinimumPoint().getY();
        int span = Math.max(1, region.getMaximumPoint().getY() - low);
        var transforms = new HashMap<Integer, AffineTransform>();
        var placed = new LinkedHashMap<BlockVector3, BaseBlock>();
        int overlaps = 0;
        for (int i = 1; i <= copies; i++) {
            for (var e : source.entrySet()) {
                var p = e.getKey();
                int key = twist ? p.getY() - low : i;
                var t = transforms.computeIfAbsent(key, k -> new AffineTransform()
                        .rotateY(-r.options.degrees * (twist ? (double) k / span : k)));
                var q = BuildGeometry.transform(p, pivot, t);
                if (!twist && (source.containsKey(q) || r.options.keepExisting
                        && !plan.read(q).getBlockType().getMaterial().isAir())) {
                    continue;
                }
                if (placed.putIfAbsent(q, BlockTransformExtent.transform(e.getValue(), t)) != null) {
                    overlaps++;
                }
            }
        }
        placed.forEach(plan::put);
        return plan.offer(r.mode.label, "枢轴 " + pivot + " · 舍入重叠 " + overlaps + " 格，先到优先");
    }
}
