// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector2;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.regions.ConvexPolyhedralRegion;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.CylinderRegion;
import com.sk89q.worldedit.regions.EllipsoidRegion;
import com.sk89q.worldedit.regions.Polygonal2DRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ShapeOps {
    public enum Mode {
        BOX("两角", 2), POLYGON("多边形", 3), CYLINDER("圆柱", 2), ELLIPSOID("椭球", 2),
        CONVEX("凸体", 4), DRAW("手绘", 1), WAND("魔棒", 1), LASSO("套索", 3), FILTER("筛选现有选区", 0);

        public final String label;
        public final int minimum;

        Mode(String label, int minimum) {
            this.label = label;
            this.minimum = minimum;
        }
    }

    public record Filter(String block, String mask, String neighbor, boolean invertNeighbor, int minY, int maxY) {
        public static final Filter ANY = new Filter("", "", "", false, -2048, 2047);

        public Filter {
            if (minY > maxY) {
                throw new IllegalArgumentException("最低高度不能大于最高高度");
            }
        }

        Mask compile(EditContext ctx, EditSession edit) throws Exception {
            var type = Materials.mask(ctx, edit, block);
            var condition = Materials.mask(ctx, edit, mask);
            var adjacent = Materials.mask(ctx, edit, neighbor);
            return Materials.mask(point -> {
                if (point.getY() < minY || point.getY() > maxY || !type.test(point) || !condition.test(point)) {
                    return false;
                }
                if (neighbor.isBlank()) {
                    return true;
                }
                for (var step : Cells.SIDES) {
                    var other = point.add(step);
                    if (other.getY() >= ctx.world().getMinY() && other.getY() <= ctx.world().getMaxY()
                            && adjacent.test(other)) {
                        return !invertNeighbor;
                    }
                }
                return invertNeighbor;
            });
        }
    }

    public record Request(Mode mode, Cells.Combine combine, List<BlockVector3> points, int below, int above,
                          boolean exactState, int gap, int limit, boolean within, Filter filter,
                          boolean horizontalOnly, Sightline sight) {
        public Request {
            points = List.copyOf(points);
            int max = mode == Mode.CONVEX ? 128 : mode == Mode.DRAW ? 4096 : 1024;
            if (points.size() < mode.minimum || points.size() > max) {
                throw new IllegalArgumentException(mode.label + "需要 " + mode.minimum + " 至 " + max + " 个点");
            }
            if (below < 0 || above < 0 || below > 4095 || above > 4095) {
                throw new IllegalArgumentException("上下深度各为 0 至 4095 格");
            }
            Cells.of(points);
        }
    }

    public record Preview(Cells cells, int air, Set<BlockVector3> sampledAir) {}

    private ShapeOps() {}

    private static Region region(EditContext ctx, Request request) {
        var points = request.points;
        var a = points.get(0);
        var b = points.get(points.size() - 1);
        var radius = b.subtract(a);
        int rx = Math.abs(radius.getX());
        int ry = Math.abs(radius.getY());
        int rz = Math.abs(radius.getZ());
        int low = Math.min(a.getY(), b.getY()) - request.below;
        int high = Math.max(a.getY(), b.getY()) + request.above;
        return switch (request.mode) {
            case BOX -> new CuboidRegion(ctx.world(), a, b);
            case CYLINDER -> new CylinderRegion(ctx.world(), a,
                    Vector2.at(rx == 0 ? rz : rx, rz == 0 ? rx : rz), low, high);
            case ELLIPSOID -> new EllipsoidRegion(ctx.world(), a,
                    Vector3.at(Math.max(1, rx), Math.max(1, ry), Math.max(1, rz)));
            case POLYGON, LASSO -> {
                var outline = points.stream().map(BlockVector3::toBlockVector2).toList();
                if (outline.stream().distinct().count() < 3) {
                    throw new IllegalArgumentException("轮廓至少需要 3 个不同的水平位置");
                }
                yield new Polygonal2DRegion(ctx.world(), outline, a.getY() - request.below, a.getY() + request.above);
            }
            case CONVEX -> {
                var hull = new ConvexPolyhedralRegion(ctx.world());
                for (var point : points) {
                    hull.addVertex(point);
                }
                if (!hull.isDefined()) {
                    throw new IllegalArgumentException("请添加不共面的凸体顶点");
                }
                yield hull;
            }
            default -> throw new IllegalArgumentException("此模式不使用几何区域");
        };
    }

    private static Cells candidate(EditContext ctx, EditSession edit, Request request,
                                   Cells previous, Mask filter) {
        if (request.mode == Mode.WAND) {
            var seed = request.points.get(request.points.size() - 1);
            var original = edit.getBlock(seed);
            return Cells.connected(seed, request.gap, request.limit, request.horizontalOnly, p -> {
                if (p.getY() < ctx.world().getMinY() || p.getY() > ctx.world().getMaxY()
                        || request.within && !previous.members().contains(p)) {
                    return false;
                }
                var block = edit.getBlock(p);
                return (request.exactState ? block.equals(original) : block.getBlockType().equals(original.getBlockType()))
                        && filter.test(p);
            });
        }
        Iterable<BlockVector3> points;
        if (request.mode == Mode.LASSO && request.sight != null) {
            points = request.sight.collect(request.points, p -> {
                if (p.getY() < ctx.world().getMinY() || p.getY() > ctx.world().getMaxY()) {
                    return false;
                }
                var material = edit.getBlock(p).getBlockType().getMaterial();
                return !material.isAir() && (request.sight.nonSolid() || material.isSolid());
            });
        } else if (request.mode == Mode.DRAW) {
            points = Cells.stroke(request.points).members();
        } else if (request.mode == Mode.FILTER) {
            points = previous.members();
        } else {
            var region = region(ctx, request);
            var bounds = Cells.checkBounds(region.getMinimumPoint(), region.getMaximumPoint());
            Selections.checkHeight(ctx, bounds);
            points = region;
        }
        var matched = new LinkedHashSet<BlockVector3>();
        for (var p : points) {
            if (p.getY() >= ctx.world().getMinY() && p.getY() <= ctx.world().getMaxY() && filter.test(p)) {
                matched.add(p);
            }
        }
        return Cells.of(matched);
    }

    public static Preview preview(EditContext ctx, Selections.Snapshot selection, Request request) throws Exception {
        Selections.permission(ctx, "selection.pos");
        if (selection == null || !selection.sameSelection(Selections.read(ctx))) {
            throw new IllegalStateException("原选区已改变，请刷新");
        }
        for (var p : request.points) {
            Selections.checkHeight(ctx, new Box(p, p));
        }
        boolean requiresOld = request.combine != Cells.Combine.REPLACE || request.mode == Mode.FILTER
                || request.mode == Mode.WAND && request.within;
        Cells previous = requiresOld ? Cells.of(Selections.require(ctx, selection)) : Cells.of(List.of());
        try (var edit = ctx.open()) {
            var filter = request.filter.compile(ctx, edit);
            var incoming = candidate(ctx, edit, request, previous, filter);
            var combined = previous.combine(incoming, request.combine);
            int air = 0;
            int index = 0;
            var sample = new LinkedHashSet<BlockVector3>();
            for (var p : combined.members()) {
                if (edit.getBlock(p).getBlockType().getMaterial().isAir()) {
                    air++;
                    if (index < 2048) {
                        sample.add(p);
                    }
                }
                index++;
            }
            return new Preview(combined, air, Set.copyOf(sample));
        }
    }

    public static Selections.Snapshot apply(EditContext ctx, Selections.Snapshot original, Request request,
                                            Preview expected) throws Exception {
        var actual = preview(ctx, original, request);
        Edits.check(actual.cells.equals(expected.cells) && actual.air == expected.air);
        var session = ctx.session();
        session.setRegionSelector(ctx.world(), actual.cells.members().isEmpty()
                ? new CuboidRegionSelector(ctx.world()) : new CellSelector(ctx.world(), actual.cells));
        session.dispatchCUISelection(ctx.actor());
        return Selections.read(ctx);
    }
}
