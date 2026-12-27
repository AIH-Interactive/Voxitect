// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;
import top.aihmc.voxitect.EditorFont;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The patch, triangle mesh and lathe all use the same bounded triangle rasterizer. */
final class PathSurface {
    private final Set<BlockVector3> points = new LinkedHashSet<>();
    private long samples;

    private void put(Vector3 p) {
        var cell = p.round().toBlockPoint();
        Box.checkCoordinates(cell);
        points.add(cell);
        Edits.checkLimit(-1, points.size());
    }

    private void triangle(Vector3 a, Vector3 b, Vector3 c) {
        double longest = Math.max(a.distance(b), Math.max(b.distance(c), a.distance(c)));
        if (longest > 2048) {
            throw new IllegalArgumentException("三角面跨度超过 2048 格");
        }
        int steps = Math.max(1, (int) Math.ceil(longest * 2.5));
        samples += (long) (steps + 1) * (steps + 2) / 2;
        if (samples > 8_388_608) {
            throw new IllegalArgumentException("曲面采样过多，请缩小范围或减少分段");
        }
        var db = b.subtract(a).divide(steps);
        var dc = c.subtract(a).divide(steps);
        for (int i = 0; i <= steps; i++) {
            var start = a.add(db.multiply(i));
            for (int j = 0; j <= steps - i; j++) {
                put(start.add(dc.multiply(j)));
            }
        }
    }

    private void quad(Vector3 a, Vector3 b, Vector3 c, Vector3 d) {
        triangle(a, b, c);
        triangle(a, c, d);
    }

    static Set<BlockVector3> triangles(List<PathCurve.Node> nodes, boolean fan, boolean closed) {
        var mesh = new PathSurface();
        for (int i = 2; i < nodes.size(); i++) {
            mesh.triangle(nodes.get(fan ? 0 : i - 2).position().toVector3(),
                    nodes.get(i - 1).position().toVector3(), nodes.get(i).position().toVector3());
        }
        if (closed) {
            mesh.triangle(nodes.get(0).position().toVector3(), nodes.get(nodes.size() - 1).position().toVector3(),
                    nodes.get(1).position().toVector3());
            if (!fan && nodes.size() >= 4) {
                mesh.triangle(nodes.get(0).position().toVector3(), nodes.get(nodes.size() - 1).position().toVector3(),
                        nodes.get(nodes.size() - 2).position().toVector3());
            }
        }
        return mesh.points;
    }

    static Set<BlockVector3> patch(List<PathCurve.Node> nodes, int columns) {
        if (columns < 2 || columns > 8 || nodes.size() % columns != 0
                || nodes.size() / columns < 2 || nodes.size() / columns > 8) {
            throw new IllegalArgumentException("曲面控制网按行布点，需 2–8 行且每行 2–8 个点");
        }
        var mesh = new PathSurface();
        int rows = nodes.size() / columns;
        var net = new Vector3[rows][columns];
        for (int i = 0; i < nodes.size(); i++) {
            net[i / columns][i % columns] = nodes.get(i).position().toVector3();
        }
        int spans = 4 * Math.max(columns, rows);
        var last = new Vector3[spans + 1];
        for (int i = 0; i <= spans; i++) {
            var row = new Vector3[rows];
            for (int k = 0; k < rows; k++) {
                row[k] = PathCurve.bezier(net[k], (double) i / spans);
            }
            var current = new Vector3[spans + 1];
            for (int j = 0; j <= spans; j++) {
                current[j] = PathCurve.bezier(row, (double) j / spans);
                if (i > 0 && j > 0) {
                    mesh.quad(last[j - 1], last[j], current[j], current[j - 1]);
                }
            }
            last = current;
        }
        return mesh.points;
    }

    static Set<BlockVector3> lathe(List<PathCurve.Node> nodes, int degrees) {
        var mesh = new PathSurface();
        var pivot = nodes.get(0).position().toVector3();
        var contour = nodes.stream().skip(1).map(n -> n.position().toVector3().subtract(pivot)).toList();
        double radius = contour.stream().mapToDouble(p -> Math.hypot(p.getX(), p.getZ())).max().orElseThrow();
        if (radius > 256 || radius == 0 || degrees == 0) {
            throw new IllegalArgumentException("回转半径应在 0 到 256 格之间，角度不能为零");
        }
        int steps = Math.max(1, (int) Math.ceil(radius * Math.abs(Math.toRadians(degrees))));
        for (int i = 1; i <= steps; i++) {
            double a = Math.toRadians(degrees) * (i - 1) / steps;
            double b = Math.toRadians(degrees) * i / steps;
            for (int j = 1; j < contour.size(); j++) {
                var u = contour.get(j - 1);
                var v = contour.get(j);
                mesh.quad(pivot.add(turn(u, a)), pivot.add(turn(v, a)),
                        pivot.add(turn(v, b)), pivot.add(turn(u, b)));
            }
        }
        return mesh.points;
    }

    private static Vector3 turn(Vector3 p, double angle) {
        return Vector3.at(p.getX() * Math.cos(angle) - p.getZ() * Math.sin(angle), p.getY(),
                p.getX() * Math.sin(angle) + p.getZ() * Math.cos(angle));
    }

    static Set<BlockVector3> superquadric(PathCurve.Node center, PathCurve.Node end, int exponent, boolean hollow) {
        var delta = end.position().subtract(center.position()).toVector3();
        var frame = PathCurve.frame(delta, center.roll());
        double width = center.radius();
        double height = end.radius();
        double depth = delta.length();
        if (depth < 1 || depth > 128 || exponent < 1 || exponent > 100) {
            throw new IllegalArgumentException("轴半长 1–128，幂次 0.1–10");
        }
        int bound = (int) Math.ceil(Math.sqrt(width * width + height * height + depth * depth)) + 1;
        if ((long) (2 * bound + 1) * (2 * bound + 1) * (2 * bound + 1) > 4_194_304L) {
            throw new IllegalArgumentException("超二次曲面采样范围过大");
        }
        var mesh = new PathSurface();
        for (int x = -bound; x <= bound; x++) {
            for (int y = -bound; y <= bound; y++) {
                for (int z = -bound; z <= bound; z++) {
                    var v = Vector3.at(x, y, z);
                    double power = exponent / 10.0;
                    double distance = Math.pow(Math.abs(v.dot(frame.side())) / (width + 0.5), power)
                            + Math.pow(Math.abs(v.dot(frame.up())) / (height + 0.5), power)
                            + Math.pow(Math.abs(v.dot(frame.forward())) / (depth + 0.5), power);
                    if (distance <= 1) {
                        mesh.put(center.position().toVector3().add(v));
                    }
                }
            }
        }
        if (hollow) {
            mesh.points.removeAll(BuildGeometry.interior(mesh.points, 1));
        }
        return mesh.points;
    }

    /** Use the actual font outline in block units. No framebuffer or image conversion is involved. */
    static Set<BlockVector3> text(BlockVector3 origin, PathOps.Lettering text) {
        if (text.value().isBlank() || text.value().length() > 128 || text.size() < 4 || text.size() > 128) {
            throw new IllegalArgumentException("文字为 1–128 个字符，字号 4–128");
        }
        var font = EditorFont.lettering(text.font(), text.size());
        if (!font.getFamily().equalsIgnoreCase(text.font()) && !font.getName().equalsIgnoreCase(font.getFamily())
                && !font.getFamily(java.util.Locale.ROOT).equalsIgnoreCase(text.font())) {
            throw new IllegalArgumentException("未安装字体 " + text.font());
        }
        if (font.canDisplayUpTo(text.value()) >= 0) {
            throw new IllegalArgumentException("所选字体缺少字形");
        }
        var context = new FontRenderContext(null, true, true);
        char[] chars = text.value().toCharArray();
        var glyphs = font.layoutGlyphVector(context, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT);
        var outline = glyphs.getOutline();
        var bounds = outline.getBounds();
        Edits.checkLimit(-1, (long) bounds.width * bounds.height);
        var mesh = new PathSurface();
        var across = BlockVector3.UNIT_X;
        var vertical = text.flat() ? BlockVector3.UNIT_MINUS_Z : BlockVector3.UNIT_Y;
        var placement = new Placement(origin, text.turns(), false, false);
        for (int y = 0; y < bounds.height; y++) {
            for (int x = 0; x < bounds.width; x++) {
                if (outline.intersects(bounds.x + x + 0.2, bounds.y + y + 0.2, 0.6, 0.6)) {
                    var local = across.multiply(x).add(vertical.multiply(bounds.height - 1 - y));
                    mesh.put(placement.project(local, BlockVector3.ZERO).toVector3());
                }
            }
        }
        return mesh.points;
    }
}
