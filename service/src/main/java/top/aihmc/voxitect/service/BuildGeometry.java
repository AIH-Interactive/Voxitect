// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.function.pattern.AbstractPattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.world.NullWorld;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

final class BuildGeometry {
    private BuildGeometry() {}

    static List<BlockVector3> offsets(Box source, BlockVector3 normal, int step, int count) {
        if (!Cells.SIDES.contains(normal) || count < 1 || count > 256 || step < 0 || step > 4096) {
            throw new IllegalArgumentException("请选择一个轴向，份数 1 至 256，步长 0 至 4096");
        }
        BlockPlan.checkLimit(source.volume() * count);
        int stride = step == 0 ? (int) Math.abs(normal.dot(source.size())) : step;
        return IntStream.rangeClosed(1, count).mapToObj(i -> normal.multiply(i * stride)).toList();
    }

    static List<AffineTransform> symmetries(boolean x, boolean y, boolean z, int rotations) {
        if (rotations != 1 && rotations != 2 && rotations != 4) {
            throw new IllegalArgumentException("旋转对称份数只能为 1、2 或 4");
        }
        var transforms = new ArrayList<AffineTransform>();
        int mask = (x ? 1 : 0) | (y ? 2 : 0) | (z ? 4 : 0);
        for (int i = 0; i < rotations; i++) {
            for (int bits = 0; bits <= mask; bits++) {
                if ((bits & mask) == bits) {
                    transforms.add(new AffineTransform().rotateY(-360.0 * i / rotations)
                            .scale((bits & 1) == 0 ? 1 : -1, (bits & 2) == 0 ? 1 : -1, (bits & 4) == 0 ? 1 : -1));
                }
            }
        }
        return transforms;
    }

    static BlockVector3 transform(BlockVector3 p, BlockVector3 pivot, AffineTransform transform) {
        return pivot.add(transform.apply(p.subtract(pivot).toVector3()).round().toBlockPoint());
    }

    static Map<BlockVector3, AffineTransform> copies(BlockVector3 p, BlockVector3 pivot,
                                                      List<AffineTransform> transforms) {
        var copies = new LinkedHashMap<BlockVector3, AffineTransform>();
        for (var transform : transforms) {
            copies.putIfAbsent(transform(p, pivot, transform), transform);
        }
        return copies;
    }

    static Set<BlockVector3> contour(Set<BlockVector3> face, BlockVector3 normal, int grow) {
        var sides = Cells.SIDES.stream().filter(step -> normal.dot(step) == 0).toList();
        return layers(face, sides, grow);
    }

    static Set<BlockVector3> interior(Set<BlockVector3> points, int thickness) {
        return layers(points, Cells.SIDES, -thickness);
    }

    private static Set<BlockVector3> layers(Set<BlockVector3> source, List<BlockVector3> sides, int grow) {
        for (int i = 0; i < Math.abs(grow) && !source.isEmpty(); i++) {
            var next = new LinkedHashSet<BlockVector3>();
            for (var p : source) {
                boolean inner = true;
                for (var step : sides) {
                    var neighbor = p.add(step);
                    if (grow > 0) {
                        next.add(neighbor);
                    } else if (!source.contains(neighbor)) {
                        inner = false;
                        break;
                    }
                }
                if (inner) {
                    next.add(p);
                }
                BlockPlan.checkLimit(next.size());
            }
            source = next;
        }
        return source;
    }

    /** The pattern records WorldEdit's generated locations. Its extent cannot touch a live world. */
    static Set<BlockVector3> generate(BuildOps.Request request) {
        var points = request.points();
        var center = points.get(0);
        int radius = request.radius();
        int height = request.count();
        var axis = request.direction();
        var out = new LinkedHashSet<BlockVector3>();
        var recorder = new AbstractPattern() {
            @Override
            public BaseBlock applyBlock(BlockVector3 point) {
                out.add(point);
                BlockPlan.checkLimit(out.size());
                return BlockTypes.AIR.getDefaultState().toBaseBlock();
            }
        };
        boolean fill = !request.shell();
        var virtual = new NullWorld() {
            @Override
            public int getMinY() {
                return -2048;
            }

            @Override
            public int getMaxY() {
                return 2047;
            }
        };
        try (var session = WorldEdit.getInstance().newEditSessionBuilder().world(virtual).build()) {
            switch (request.mode()) {
                case BALL -> session.makeSphere(center, recorder, radius, fill);
                case CYLINDER -> {
                    int diameter = radius * 2 + 1;
                    BlockPlan.checkLimit((long) diameter * diameter * height);
                    session.makeCylinder(BlockVector3.ZERO, recorder, radius, height, fill);
                    var aligned = new LinkedHashSet<BlockVector3>();
                    for (var p : out) {
                        var cross = axis.getX() != 0 ? BlockVector3.at(0, p.getX(), p.getZ())
                                : axis.getZ() != 0 ? BlockVector3.at(p.getX(), p.getZ(), 0) : p.withY(0);
                        aligned.add(center.add(cross).add(axis.multiply(p.getY())));
                    }
                    return aligned;
                }
                case LINE, DRAW, ERASE -> {
                    var line = request.mode() == BuildOps.Mode.LINE || points.size() == 1
                            ? List.of(center, points.get(points.size() - 1)) : points;
                    int diameter = radius * 2 + 1;
                    var stroke = Cells.stroke(line);
                    var bounds = stroke.bounds();
                    BlockPlan.checkLimit(new Box(bounds.min().subtract(radius, radius, radius),
                            bounds.max().add(radius, radius, radius)).volume());
                    if ((long) diameter * diameter * diameter * stroke.members().size() > 8_388_608L) {
                        throw new IllegalArgumentException("笔迹运算过大，请减小半径或分段");
                    }
                    session.drawLine(recorder, line, radius, fill);
                }
                default -> throw new IllegalArgumentException("请先选择一个形体或笔迹");
            }
        } catch (com.sk89q.worldedit.MaxChangedBlocksException tooLarge) {
            throw new IllegalArgumentException("形体超过最大修改格数", tooLarge);
        }
        return out;
    }
}
