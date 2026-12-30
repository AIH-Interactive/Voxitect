// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import top.aihmc.voxitect.api.tool.SelectionSnapshot.Bounds;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;

/** A frame-scoped sink. Colors are ARGB. Zero fill alpha requests a wireframe. */
public interface ToolPreview {
    boolean confirmed();
    void hint(String text);
    void line(Point start, Point end, int color);
    void box(Bounds bounds, int outline, int fill);
    void marker(Point point, int color);
    void label(Point point, String text, int color);
    void handle(int index, Point point);
}
