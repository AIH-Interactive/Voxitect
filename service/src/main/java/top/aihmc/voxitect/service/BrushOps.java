// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.List;
import java.util.Map;

final class BrushOps {
    public enum Mode {
        PAINT("材质绘制"), NOISE("空间噪声"), GRADIENT("渐变绘制"), BIOME("群系绘制"), FILL("连通填充"),
        RAISE("升降"), LEVEL("整平"), SLOPE("斜坡"), HEIGHT_SMOOTH("地表平滑"),
        SCULPT("雕刻"), ROCK("岩石"), WELD("融合"), MELT("消融"), SMOOTH("三维平滑"),
        DISTORT("扭曲"), ROUGH("粗糙化"), BLEND("材质混合"), CRACK("裂纹");

        public final String label;

        Mode(String label) {
            this.label = label;
        }

        public boolean terrain() {
            return this == RAISE || this == LEVEL || this == SLOPE || this == HEIGHT_SMOOTH;
        }

        public boolean paint() {
            return this == PAINT || this == NOISE || this == GRADIENT || this == CRACK;
        }
    }

    public enum Interpolation {
        NEAREST("最近"), LINEAR("线性"), BEZIER("贝塞尔");

        public final String label;

        Interpolation(String label) {
            this.label = label;
        }

        double interpolate(double t) {
            return switch (this) {
                case NEAREST -> t >= 0.5 ? 1 : 0;
                case LINEAR -> t;
                case BEZIER -> t * t * (3 - 2 * t);
            };
        }
    }

    public record Stroke(List<BlockVector3> points, int radius, int strength, int softness, int spacing,
                         int seed, int scale, boolean within) {
        public Stroke {
            points = List.copyOf(points);
            if (points.isEmpty() || points.size() > 4096) {
                throw new IllegalArgumentException("请在视口内落笔，最多 4096 个采样点");
            }
            if (radius < 0 || radius > 31 || strength < 1 || strength > 100 || softness < 0 || softness > 100
                    || spacing < 1 || spacing > 64 || scale < 1 || scale > 1024) {
                throw new IllegalArgumentException("半径 0–31，强度 1–100，软边 0–100，间距 1–64，尺度 1–1024");
            }
            Cells.of(points);
        }

        BlockVector3 first() {
            return points.get(0);
        }

        BlockVector3 last() {
            return points.get(points.size() - 1);
        }
    }

    public record Palette(String primary, String secondary, String biome, boolean surface, boolean preserve,
                          boolean radial, Interpolation interpolation, boolean vertical, boolean exact) {}

    public record Shape(int height, int threshold, int limit, boolean protect, boolean subtract,
                        BlockVector3 direction, BlockVector3 axes, boolean cone) {
        public Shape {
            if (Math.abs((long) height) > 64 || threshold < 0 || threshold > 100
                    || limit < 1 || limit > Cells.MAX_CONNECTED || !Cells.SIDES.contains(direction)
                    || !binary(axes.getX()) || !binary(axes.getY()) || !binary(axes.getZ())) {
                throw new IllegalArgumentException("检查高度差 ±64、阈值 0–100、坐标轴及连通上限");
            }
        }

        private static boolean binary(int value) {
            return value == 0 || value == 1;
        }
    }

    public record Request(Mode mode, Stroke stroke, Palette palette, Shape shape) {}

    private final Request request;
    private final Stroke stroke;
    private final Shape shape;
    private final Palette palette;
    private final BlockPlan plan;
    private final Region region;
    private final BrushField field;

    private BrushOps(BlockPlan plan, Request request) {
        this.plan = plan;
        this.request = request;
        stroke = request.stroke;
        shape = request.shape;
        palette = request.palette;
        region = stroke.within ? plan.region() : null;
        field = new BrushField(stroke.seed, stroke.scale);
    }

    static Draft preview(BlockPlan plan, Gesture g) {
        var mode = switch (g.tool()) {
            case FLOOD -> Mode.FILL;
            case SMOOTH -> Mode.HEIGHT_SMOOTH;
            case SMOOTH_3D -> Mode.SMOOTH;
            default -> Mode.valueOf(g.tool().name());
        };
        var s = new Stroke(g.vectors(), g.number("radius", 2, 0, 31), g.number("strength", 100, 1, 100),
                g.number("softness", 0, 0, 100), g.number("spacing", 1, 1, 64),
                g.number("seed", 42, Integer.MIN_VALUE, Integer.MAX_VALUE), g.number("scale", 16, 1, 1024), g.flag("within"));
        var palette = new Palette(g.value("block", "minecraft:stone"), g.value("from", "minecraft:air"),
                g.value("biome", "minecraft:plains"), g.flag("surface"), g.flag("preserve"), g.flag("radial"),
                Interpolation.valueOf(g.value("interpolation", "LINEAR")), g.flag("vertical"), g.flag("exact"));
        var shape = new Shape(g.number("height", 1, -64, 64), g.number("threshold", 50, 0, 100),
                g.number("limit", 16384, 1, Cells.MAX_CONNECTED), g.flag("protect"), g.flag("subtract"),
                g.vector("direction", "0,1,0"), g.vector("axes", "1,1,1"), g.flag("cone"));
        var request = new Request(mode, s, palette, shape);
        var brush = new BrushOps(plan, request);
        if (mode == Mode.BIOME) return BiomeBrush.preview(plan, brush.region, request, brush.field);
        String note = "整笔一次撤销 · 种子 " + s.seed;
        if (mode == Mode.FILL) {
            note = brush.fill();
        } else {
            var footprint = BrushField.coverage(s.points, s.radius, s.spacing, s.softness, mode.terrain());
            if (mode.terrain()) {
                note = TerrainBrush.apply(brush.plan, brush.region, request, footprint);
            } else if (mode.paint()) {
                brush.paint(footprint);
            } else {
                brush.sculpt(footprint);
            }
        }
        return plan.offer(note);
    }

    private boolean inside(BlockVector3 p) {
        return plan.inHeight(p) && (region == null || region.contains(p));
    }

    private static boolean solid(BaseBlock block) {
        var material = block.getBlockType().getMaterial();
        return !material.isAir() && !material.isLiquid();
    }

    private Pattern pattern(String input) {
        var target = plan.pattern(input);
        return palette.preserve ? plan.preserving(target) : target;
    }

    private String fill() {
        var seed = stroke.first();
        var original = plan.read(seed).toImmutableState();
        var cells = Cells.connected(seed, 0, shape.limit, p -> {
            if (!inside(p) || !plan.allowed(p)) {
                return false;
            }
            var state = plan.read(p).toImmutableState();
            return palette.exact ? original.equals(state) : original.getBlockType() == state.getBlockType();
        });
        var target = pattern(palette.primary);
        for (var p : cells.members()) {
            plan.put(p, target.applyBlock(p));
        }
        return "连通 " + cells.members().size() + " 格，上限 " + shape.limit + "，遮罩阻断传播";
    }

    private boolean exposed(BlockVector3 p, BlockVector3 center) {
        // Look toward the hit face, including intervening blocks on thin shelves and cave roofs.
        var normal = shape.direction;
        int depth = Math.max(1, (int) center.subtract(p).dot(normal) + 1);
        for (int step = 1; step <= depth; step++) {
            if (occupied(p.add(normal.multiply(step)))) {
                return false;
            }
        }
        return true;
    }

    private void paint(Map<BlockVector3, BrushField.Touch> coverage) {
        var first = pattern(palette.primary);
        var second = request.mode == Mode.NOISE || request.mode == Mode.GRADIENT
                ? pattern(palette.secondary) : first;
        var a = stroke.first();
        var b = stroke.last();
        if (request.mode == Mode.GRADIENT && !palette.radial && a.equals(b)) {
            throw new IllegalArgumentException("请拖过两个不同的位置确定渐变方向");
        }
        for (var e : coverage.entrySet()) {
            var p = e.getKey();
            if (!inside(p) || !chosen(p, e.getValue())
                    || palette.surface && (!solid(plan.read(p)) || !exposed(p, e.getValue().center()))) {
                continue;
            }
            var target = first;
            if (request.mode == Mode.GRADIENT) {
                double t = palette.radial ? Math.min(1, Math.sqrt(p.distanceSq(a)) / Math.max(1, stroke.radius))
                        : BrushField.along(p, a, b);
                if (field.roll(p.add(147, 33, -81)) < palette.interpolation.interpolate(t)) {
                    target = second;
                }
            } else if (request.mode == Mode.NOISE && field.noise(p) >= shape.threshold / 100.0) {
                target = second;
            } else if (request.mode == Mode.CRACK && field.edge(p, palette.vertical) > shape.threshold / 100.0) {
                continue;
            }
            plan.put(p, target.applyBlock(p));
        }
    }

    private boolean chosen(BlockVector3 p, BrushField.Touch touch) {
        return field.roll(p) < touch.weight() * stroke.strength / 100;
    }

    private boolean occupied(BlockVector3 p) {
        return plan.inHeight(p) && solid(plan.read(p));
    }

    private boolean thinRoof(BlockVector3 p, boolean filled) {
        if (!shape.protect) {
            return false;
        }
        var up = p.add(0, 1, 0);
        return filled ? !occupied(up) && !occupied(p.add(0, -1, 0))
                : occupied(up) && !occupied(p.add(0, 2, 0));
    }

    private record Neighbors(int count, int touching, BaseBlock material) {}

    private Neighbors neighbors(BlockVector3 p) {
        int occupied = 0;
        int touching = 0;
        BaseBlock material = null;
        double best = -1;
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    int distance = x * x + y * y + z * z;
                    if (distance == 0) {
                        continue;
                    }
                    var q = p.add(x, y, z);
                    if (!plan.inHeight(q)) {
                        continue;
                    }
                    var block = plan.read(q);
                    if (solid(block)) {
                        occupied++;
                        if (distance == 1) {
                            touching++;
                        }
                        double score = field.roll(q) - (request.mode == Mode.BLEND ? 0 : distance);
                        if (block.getNbtData() == null && (material == null || score > best)) {
                            material = block;
                            best = score;
                        }
                    }
                }
            }
        }
        return new Neighbors(occupied, touching, material);
    }

    private void sculpt(Map<BlockVector3, BrushField.Touch> coverage) {
        var air = BlockTypes.AIR.getDefaultState().toBaseBlock();
        var rock = request.mode == Mode.ROCK ? plan.pattern(palette.primary) : null;
        if (rock != null && !occupied(stroke.first())) {
            throw new IllegalArgumentException("请点选岩石接地面");
        }
        for (var e : coverage.entrySet()) {
            var p = e.getKey();
            if (!inside(p) || !chosen(p, e.getValue())) {
                continue;
            }
            var old = plan.read(p);
            boolean filled = solid(old);
            if (old.getNbtData() != null || old.getBlockType().getMaterial().isLiquid()) {
                continue;
            }
            if (request.mode == Mode.ROCK) {
                double edge = (0.55 + 0.5 * field.noise(p)) * (stroke.radius + 0.5);
                if (e.getValue().distance() <= edge && (!filled || !shape.protect)) {
                    plan.put(p, rock.applyBlock(p));
                }
                continue;
            }
            if (request.mode == Mode.SCULPT) {
                if (filled && !occupied(p.add(shape.direction))) {
                    int depth = Math.max(1, Math.abs(shape.height));
                    for (int i = 0; i < depth; i++) {
                        var q = p.add(shape.direction.multiply(shape.subtract ? -i : i + 1));
                        if (!inside(q) || plan.read(q).getNbtData() != null || shape.subtract != occupied(q)) {
                            break;
                        }
                        plan.put(q, shape.subtract ? air : old);
                    }
                }
                continue;
            }
            if (request.mode == Mode.DISTORT) {
                int size = Math.abs(shape.height);
                var offset = BlockVector3.at(displace(p, size), displace(p.add(441, 17, -11), size),
                        displace(p.add(-303, 725, 4), size)).multiply(shape.axes);
                var q = p.add(offset);
                if (inside(q) && !thinRoof(p, filled)) {
                    var sample = plan.read(q);
                    if (sample.getNbtData() == null && !sample.getBlockType().getMaterial().isLiquid()) {
                        plan.put(p, sample);
                    }
                }
                continue;
            }
            if (request.mode != Mode.BLEND && thinRoof(p, filled)) {
                continue;
            }
            var n = neighbors(p);
            int support = n.count * 100;
            int threshold = shape.threshold * 26;
            boolean next = switch (request.mode) {
                case WELD -> filled || support >= threshold && n.touching > 0;
                case MELT -> filled && 2600 - support < threshold;
                case SMOOTH -> support >= threshold && n.touching > 0;
                case ROUGH -> shape.subtract ? filled && (6 - n.touching) * 100 < shape.threshold * 6
                        : filled || n.touching * 100 >= shape.threshold * 6;
                case BLEND -> filled;
                default -> throw new IllegalArgumentException("不支持的笔刷");
            };
            if (filled && !next) {
                plan.put(p, air);
            } else if (next && n.material != null && (!filled || request.mode == Mode.BLEND)) {
                plan.put(p, n.material);
            }
        }
    }

    private int displace(BlockVector3 p, int size) {
        return (int) Math.round((field.noise(p) * 2 - 1) * size);
    }
}
