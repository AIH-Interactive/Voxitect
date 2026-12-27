// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.extent.transform.BlockTransformExtent;
import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.protocol.Construction;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BuildOps {
    public enum Mode {
        DRAW("手绘建造"), LINE("直线"), BALL("球体"), CYLINDER("圆柱"),
        WALLS("围墙"), FACES("封面"), HOLLOW("掏空"), STACK("紧邻堆叠"), ARRAY("步长阵列"),
        EXTRUDE("连通面挤出"), SMEAR("拖抹"), ERASE("擦除笔"), CONNECTED_ERASE("连通擦除"), MIRROR("镜像副本");

        public final String label;

        Mode(String label) {
            this.label = label;
        }

        public boolean region() {
            return switch (this) {
                case WALLS, FACES, HOLLOW, STACK, ARRAY, MIRROR -> true;
                default -> false;
            };
        }

        public boolean stroke() {
            return this == DRAW || this == ERASE || this == SMEAR;
        }
    }

    public record Symmetry(BlockVector3 pivot, boolean x, boolean y, boolean z, int rotations) {
        public static final Symmetry NONE = new Symmetry(BlockVector3.ZERO, false, false, false, 1);
    }

    public record Request(Mode mode, List<BlockVector3> points, BlockVector3 direction, int radius, int count,
                          int step, int grow, String material, boolean shell, boolean skipAir, boolean entities,
                          boolean within, boolean moveFace, boolean replaceable, Symmetry symmetry, ShapeOps.Filter filter) {
        public Request {
            points = List.copyOf(points);
            if (!mode.region() && points.isEmpty() || mode == Mode.LINE && points.size() < 2) {
                throw new IllegalArgumentException("请先在视口选择" + (mode == Mode.LINE ? "两个端点" : "落点"));
            }
            if (points.size() > 4096 || !Cells.SIDES.contains(direction)) {
                throw new IllegalArgumentException("请检查笔迹长度和轴向");
            }
            if (radius < 0 || radius > 31 || count < 1 || count > 256 || grow < -8 || grow > 8
                    || step < 1 || step > 4096) {
                throw new IllegalArgumentException("半径 0–31，数量 1–256，扩缩 ±8，步长 1–4096");
            }
            Box.checkCoordinates(symmetry.pivot);
            Cells.of(points);
        }
    }

    private BuildOps() {}

    public static Edits.Preview construct(EditContext ctx, Selections.Snapshot expected, Construction shape,
                                          String material) throws Exception {
        try (var edit = ctx.open()) {
            var plan = new BlockPlan(ctx, edit, expected, ShapeOps.Filter.ANY);
            plan.require(shape.permission());
            var pattern = plan.pattern(material);
            for (var cell : shape.blocks()) {
                var point = BlockVector3.at(cell.x(), cell.y(), cell.z());
                plan.put(point, pattern.applyBlock(point));
            }
            return plan.offer(shape.wall() ? "路径墙体" : "轮廓拉伸", "沿 " + shape.plane() + " 轴 " + shape.height() + " 格");
        }
    }

    public static Edits.Preview preview(EditContext ctx, Selections.Snapshot expected, Request r) throws Exception {
        try (var edit = ctx.open()) {
            var plan = new BlockPlan(ctx, edit, expected, r.filter);
            var region = r.mode.region() || r.within ? Selections.require(ctx, expected) : null;
            var output = new LinkedHashMap<BlockVector3, BaseBlock>();
            String note = "以实际命中格为准";
            switch (r.mode) {
                case WALLS, FACES, HOLLOW -> shell(plan, region, r, output);
                case STACK, ARRAY -> {
                    var bounds = expected.bounds();
                    var offsets = BuildGeometry.offsets(bounds, r.direction, r.mode == Mode.STACK ? 0 : r.step, r.count);
                    stack(plan, edit, region, r, offsets);
                    note = "每份偏移 " + offsets.getFirst() + " · 新增 " + r.count + " 份，保留源区";
                }
                case MIRROR -> {
                    plan.require("clipboard.copy");
                    plan.require("clipboard.paste");
                    if (!r.symmetry.x && !r.symmetry.y && !r.symmetry.z && r.symmetry.rotations == 1) {
                        throw new IllegalArgumentException("请选择镜像轴或旋转对称份数");
                    }
                    for (var p : region) {
                        var block = plan.read(p);
                        if (!r.skipAir || !air(block)) {
                            output.put(p, block);
                        }
                    }
                    note = "枢轴 " + r.symmetry.pivot + " · 轴线上保持原状，副本重叠时去重";
                }
                case EXTRUDE, CONNECTED_ERASE -> {
                    plan.require(r.moveFace && r.mode == Mode.EXTRUDE ? "region.move" : "region.set");
                    int size = connected(plan, region, r, output);
                    note = "连通 " + size + " 格 · " + (r.mode == Mode.EXTRUDE ? "轴向 " + r.direction : "擦除同类方块");
                }
                case SMEAR -> {
                    plan.require("region.set");
                    var source = r.points.getFirst();
                    var block = plan.read(source);
                    if (air(block)) {
                        throw new IllegalArgumentException("请从非空气方块开始拖抹");
                    }
                    for (var p : Cells.stroke(r.points).members()) {
                        if (p.distanceSq(source) <= (double) r.count * r.count) {
                            output.put(p.add(r.direction), block);
                        }
                    }
                    note = "取样 " + block.getBlockType().id() + " · 最远 " + r.count + " 格";
                }
                default -> {
                    plan.require(r.mode == Mode.LINE ? "region.line" : "region.set");
                    var target = plan.pattern(r.mode == Mode.ERASE ? "minecraft:air" : r.material);
                    for (var p : BuildGeometry.generate(r)) {
                        output.put(p, target.applyBlock(p));
                    }
                }
            }
            if (!output.isEmpty()) {
                project(plan, region, r, output);
            }
            return plan.offer(r.mode.label, note);
        }
    }

    private static boolean air(BaseBlock block) {
        return block.getBlockType().getMaterial().isAir();
    }

    private static void stack(BlockPlan plan, EditSession edit, Region region, Request r, List<BlockVector3> offsets)
            throws Exception {
        plan.require("region.stack");
        for (var p : region) {
            plan.read(p);
        }
        var origin = region.getMinimumPoint();
        var options = new ClipboardOps.Options(r.skipAir, r.entities, false);
        var source = ClipboardOps.capture(edit, region, origin, options);
        for (var offset : offsets) {
            var placement = new Placement(origin.add(offset), 0, false, false);
            var copy = PasteProjection.project(source, origin, placement, r.skipAir, r.entities, false);
            copy.blocks.forEach(plan::put);
            copy.entities.forEach(plan::spawn);
        }
    }

    private static void shell(BlockPlan plan, Region region, Request r, Map<BlockVector3, BaseBlock> output)
            throws Exception {
        plan.require(switch (r.mode) {
            case WALLS -> "region.walls";
            case FACES -> "region.faces";
            default -> "region.hollow";
        });
        var target = plan.pattern(r.mode == Mode.HOLLOW ? "minecraft:air" : r.material);
        Iterable<BlockVector3> points;
        if (r.mode == Mode.HOLLOW) {
            var solids = new LinkedHashSet<BlockVector3>();
            for (var p : region) {
                if (!air(plan.read(p))) {
                    solids.add(p);
                }
            }
            points = BuildGeometry.interior(solids, r.count);
        } else if (region instanceof CuboidRegion box) {
            points = r.mode == Mode.WALLS ? box.getWalls() : box.getFaces();
        } else {
            var edges = new LinkedHashSet<BlockVector3>();
            for (var p : region) {
                for (var step : Cells.SIDES) {
                    if ((r.mode == Mode.FACES || step.y() == 0) && !region.contains(p.add(step))) {
                        edges.add(p);
                        break;
                    }
                }
            }
            points = edges;
        }
        for (var p : points) {
            output.computeIfAbsent(p, target::applyBlock);
        }
    }

    private static int connected(BlockPlan plan, Region region, Request r, Map<BlockVector3, BaseBlock> output) {
        var seed = r.points.getFirst();
        var source = plan.read(seed);
        if (air(source)) {
            throw new IllegalArgumentException("请点选非空气方块");
        }
        boolean extrude = r.mode == Mode.EXTRUDE;
        var face = Cells.connected(seed, 0, Cells.MAX_CONNECTED, p -> {
            if (region != null && !region.contains(p) || !plan.inHeight(p)
                    || extrude && p.subtract(seed).dot(r.direction) != 0) {
                return false;
            }
            if (plan.read(p).getBlockType() != source.getBlockType()) {
                return false;
            }
            var outside = p.add(r.direction);
            return !extrude || plan.inHeight(outside) && plan.read(outside).getBlockType() != source.getBlockType();
        }).members();
        if (face.isEmpty()) {
            throw new IllegalArgumentException("未命中可用的连通面，请检查选区和方向");
        }
        if (!extrude || r.moveFace) {
            face.forEach(p -> output.put(p, BlockTypes.AIR.getDefaultState().toBaseBlock()));
        }
        if (extrude) {
            if (r.moveFace) {
                plan.requireAll();
            }
            Edits.checkLimit(-1, (long) face.size() * r.count);
            int lastGrow = 0;
            var layer = face;
            for (int i = r.moveFace ? r.count : 1; i <= r.count; i++) {
                int grow = Math.round((float) r.grow * i / r.count);
                if (grow != lastGrow) {
                    layer = BuildGeometry.contour(layer, r.direction, grow - lastGrow);
                    lastGrow = grow;
                }
                if (layer.isEmpty()) {
                    throw new IllegalArgumentException("收缩后截面为空，请降低收缩值");
                }
                var delta = r.direction.multiply(i);
                for (var p : layer) {
                    output.put(p.add(delta), face.contains(p) ? plan.read(p) : source);
                    Edits.checkLimit(-1, output.size());
                }
            }
        }
        return face.size();
    }

    private static void project(BlockPlan plan, Region region, Request r, Map<BlockVector3, BaseBlock> output) {
        var s = r.symmetry;
        if (s.x || s.y || s.z) {
            plan.require("clipboard.flip");
        }
        if (s.rotations != 1) {
            plan.require("clipboard.rotate");
        }
        var transforms = BuildGeometry.symmetries(s.x, s.y, s.z, s.rotations);
        var written = new LinkedHashSet<BlockVector3>();
        for (var e : output.entrySet()) {
            var copies = BuildGeometry.copies(e.getKey(), s.pivot, transforms);
            for (var copy : copies.entrySet()) {
                var p = copy.getKey();
                if (r.mode == Mode.MIRROR && p.equals(e.getKey())) {
                    continue;
                }
                if (r.within && !r.mode.region() && !region.contains(p)) {
                    if (r.mode == Mode.EXTRUDE && r.moveFace) {
                        throw new IllegalArgumentException("移动后超出限定选区，请扩大选区或取消范围限制");
                    }
                    continue;
                }
                if (!written.add(p)) {
                    continue;
                }
                if (r.replaceable && (r.mode == Mode.SMEAR || r.mode == Mode.EXTRUDE && !r.moveFace)) {
                    var old = plan.read(p).getBlockType().getMaterial();
                    if (!old.isAir() && !old.isReplacedDuringPlacement()) {
                        continue;
                    }
                }
                var block = copy.getValue().isIdentity() ? e.getValue()
                        : BlockTransformExtent.transform(e.getValue(), copy.getValue());
                plan.put(p, block);
            }
        }
    }
}
