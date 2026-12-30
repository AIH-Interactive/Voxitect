// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;
import top.aihmc.voxitect.api.tool.ToolObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Shared by the bounded wire message and the UTF-8 layer file. Metadata cannot be set via user properties. */
public final class ToolData {
    private static final String PREFIX = "field.";

    private ToolData() {}

    public static String encode(Point point) {
        return new Cell(point.x(), point.y(), point.z()).toString();
    }

    public static void write(Map<String, String> fields, ToolObject value) {
        fields.put("points", value.points().stream().map(ToolData::encode).collect(Collectors.joining(";")));
        value.properties().forEach((key, text) -> fields.put(PREFIX + key, text));
    }

    public static ToolObject read(Map<String, String> fields) {
        String raw = fields.get("points");
        if (raw == null) throw new IllegalArgumentException("缺少对象控制点");
        var points = new ArrayList<Point>();
        if (!raw.isEmpty()) {
            for (String item : raw.split(";", -1)) {
                var cell = Cell.parse(item);
                points.add(new Point(cell.x(), cell.y(), cell.z()));
            }
        }
        var properties = new HashMap<String, String>();
        fields.forEach((key, text) -> {
            if (key.startsWith(PREFIX)) properties.put(key.substring(PREFIX.length()), text);
        });
        return new ToolObject(points, properties);
    }
}
