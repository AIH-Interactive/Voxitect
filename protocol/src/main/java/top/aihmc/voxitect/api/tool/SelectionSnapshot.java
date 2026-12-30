// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import java.util.List;
import java.util.Optional;

/** Ordered, inclusive block corners. A composite exposes its envelope, never an invented solid region. */
public record SelectionSnapshot(String dimension, long revision, Kind kind, List<Point> corners,
                                List<Point> controls, float yaw, float pitch) {
    public enum Kind { NONE, PARTIAL, CUBOID, COMPOSITE }

    public record Point(int x, int y, int z) {}

    /** Half-open on every axis, including at negative coordinates. */
    public record Bounds(Point min, Point end) {
        public Bounds {
            if (min.x >= end.x || min.y >= end.y || min.z >= end.z) {
                throw new IllegalArgumentException("区域必须至少包含一格");
            }
        }

        public static Bounds inclusive(Point a, Point b) {
            return new Bounds(new Point(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z)),
                    new Point(Math.incrementExact(Math.max(a.x, b.x)), Math.incrementExact(Math.max(a.y, b.y)),
                            Math.incrementExact(Math.max(a.z, b.z))));
        }

        public Point maxInclusive() {
            return new Point(end.x - 1, end.y - 1, end.z - 1);
        }
    }

    public SelectionSnapshot {
        corners = List.copyOf(corners);
        controls = List.copyOf(controls);
        int count = switch (kind) {
            case NONE -> 0;
            case PARTIAL -> 1;
            case CUBOID, COMPOSITE -> 2;
        };
        if (dimension.isBlank() || revision < 0 || corners.size() != count
                || !Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90) {
            throw new IllegalArgumentException("选区快照无效");
        }
    }

    public Optional<Bounds> bounds() {
        return corners.size() == 2 ? Optional.of(Bounds.inclusive(corners.get(0), corners.get(1))) : Optional.empty();
    }

    public void requireCurrent(String world, long expectedRevision) {
        if (!dimension.equals(world) || revision != expectedRevision) {
            throw new IllegalStateException("维度或选区修订已变化，请重新选择工具");
        }
    }
}
