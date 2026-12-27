// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector2;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Polygonal2DRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Rasterize the outline on the starting face, then stop each camera ray at its own visible surface. */
public record Sightline(View view, int depth, boolean nonSolid) {
    private static final int RANGE = 256;
    private static final int RAY_BUDGET = 2_000_000;

    public Sightline {
        if (view == null || depth == 0 || depth < -64 || depth > 64) {
            throw new IllegalArgumentException("请在视口拖画轮廓，视线深度为 -64 至 64 格且不能为 0");
        }
    }

    public record View(double x, double y, double z, BlockVector3 face, Vec3 parallel) {
        public View(double x, double y, double z, BlockVector3 face) {
            this(x, y, z, face, null);
        }

        public View {
            if (!Cells.SIDES.contains(face) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("套索需要有效的视角和起始面");
            }
        }

        Vec3 eye() {
            return new Vec3(x, y, z);
        }

        public BlockVector3 project(BlockVector3 anchor, Vec3 ray) {
            return project(anchor, eye(), ray);
        }

        public BlockVector3 project(BlockVector3 anchor, Vec3 origin, Vec3 ray) {
            var normal = new Vec3(face.getX(), face.getY(), face.getZ());
            double rate = normal.dot(ray);
            if (Math.abs(rate) < 1e-8) {
                return null;
            }
            double distance = center(anchor).subtract(origin).dot(normal) / rate;
            if (distance <= 0 || distance > RANGE) {
                return null;
            }
            var point = origin.add(ray.scale(distance));
            return BlockVector3.at(point.x, point.y, point.z);
        }

        BlockVector2 flatten(BlockVector3 p) {
            return BlockVector2.at(face.getX() == 0 ? p.getX() : p.getZ(), face.getY() == 0 ? p.getY() : p.getZ());
        }

        BlockVector3 expand(BlockVector3 anchor, BlockVector3 uv) {
            if (face.getX() != 0) {
                return BlockVector3.at(anchor.getX(), uv.getZ(), uv.getX());
            }
            if (face.getY() != 0) {
                return BlockVector3.at(uv.getX(), anchor.getY(), uv.getZ());
            }
            return BlockVector3.at(uv.getX(), uv.getZ(), anchor.getZ());
        }
    }

    private static Vec3 center(BlockVector3 point) {
        return new Vec3(point.getX() + 0.5, point.getY() + 0.5, point.getZ() + 0.5);
    }

    Set<BlockVector3> collect(List<BlockVector3> points, Predicate<BlockVector3> surface) {
        var outline = points.stream().map(view::flatten).toList();
        if (outline.stream().distinct().count() < 3) {
            throw new IllegalArgumentException("套索至少需要 3 个不同的投影点");
        }
        var polygon = new Polygonal2DRegion(null, outline, 0, 0);
        Cells.checkBounds(polygon.getMinimumPoint(), polygon.getMaximumPoint());
        var trace = new Trace(surface);
        var eye = view.eye();
        for (var uv : polygon) {
            Vec3 offset = center(view.expand(points.get(0), uv)).subtract(eye);
            Vec3 direction = view.parallel == null ? offset.normalize() : view.parallel;
            Vec3 origin = view.parallel == null ? eye : eye.add(offset.subtract(direction.scale(offset.dot(direction))));
            trace.remaining = 0;
            trace.front.clear();
            BlockGetter.traverseBlocks(origin, origin.add(direction.scale(RANGE)), trace,
                    (ray, pos) -> ray.visit(BlockVector3.at(pos.getX(), pos.getY(), pos.getZ())), ray -> false);
        }
        return trace.result;
    }

    private final class Trace {
        private final Predicate<BlockVector3> surface;
        private final ArrayDeque<BlockVector3> front = new ArrayDeque<>();
        private final Set<BlockVector3> result = new LinkedHashSet<>();
        private int budget = RAY_BUDGET;
        private int remaining;

        Trace(Predicate<BlockVector3> surface) {
            this.surface = surface;
        }

        // Minecraft continues traversal on null. A negative depth includes only cells in front of the hit.
        Boolean visit(BlockVector3 p) {
            if (--budget < 0 || result.size() > Selections.MAX_CELLS) {
                throw new IllegalArgumentException("套索投影过大，请缩小轮廓或靠近目标");
            }
            if (remaining == 0) {
                if (!surface.test(p)) {
                    if (depth < 0) {
                        front.addLast(p);
                        if (front.size() > -depth) {
                            front.removeFirst();
                        }
                    }
                    return null;
                }
                if (depth < 0) {
                    result.addAll(front);
                    return true;
                }
                remaining = depth;
            }
            result.add(p);
            return --remaining == 0 ? Boolean.TRUE : null;
        }
    }
}
