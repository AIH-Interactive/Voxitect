// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Data that can cross the wire and be persisted. All positions are inclusive block positions. */
public record ToolObject(List<Point> points, Map<String, String> properties) {
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_.-]{0,47}");

    public ToolObject {
        points = List.copyOf(points);
        properties = Map.copyOf(properties);
        if (points.size() > 128 || properties.size() > 32) throw new IllegalArgumentException("对象点或属性过多");
        int bytes = 0;
        for (var field : properties.entrySet()) {
            if (!KEY.matcher(field.getKey()).matches() || field.getValue().length() > 512) {
                throw new IllegalArgumentException("对象属性名称无效或内容超过 512 字");
            }
            bytes += field.getValue().getBytes(StandardCharsets.UTF_8).length;
        }
        if (bytes > 12 * 1024) throw new IllegalArgumentException("属性内容超过 12 KiB");
    }

    /** A server-planned, compare-before-write edit. Block entities and NBT are not accepted. */
    public record BlockEdit(Point point, String expected, String replacement) {}
}
