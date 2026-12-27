// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Input gestures contain control points only, no block state or player data. */
public final class PathPoints {
    public static final int LIMIT = 1024;

    private PathPoints() {}

    public static byte[] encode(List<Cell> points) {
        if (points.size() > LIMIT) throw new IllegalArgumentException("控制点超过 " + LIMIT + " 个");
        var buffer = ByteBuffer.allocate(points.size() * 12);
        for (var point : points) buffer.putInt(point.x()).putInt(point.y()).putInt(point.z());
        return buffer.array();
    }

    public static List<Cell> decode(byte[] bytes) {
        if (bytes.length % 12 != 0 || bytes.length > LIMIT * 12) {
            throw new IllegalArgumentException("无效的控制点数据");
        }
        var points = new ArrayList<Cell>();
        var buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) points.add(new Cell(buffer.getInt(), buffer.getInt(), buffer.getInt()));
        return List.copyOf(points);
    }
}
