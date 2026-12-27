// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.world.BrushOps;
import top.aihmc.voxitect.world.ShapeOps;

import java.util.ArrayList;
import java.util.List;

final class BrushDraft {
    private final EditorState editor;
    final List<BlockVector3> points = new ArrayList<>();
    BrushOps.Mode mode = BrushOps.Mode.PAINT;
    int radius = 3;
    int strength = 100;
    int softness;
    int spacing = 1;
    int seed = 42;
    int scale = 8;
    int threshold = 50;
    int height = 1;
    int limit = 4096;
    String primary = "minecraft:terracotta";
    String secondary = "minecraft:white_terracotta";
    String biome = "minecraft:desert";
    boolean surface = true;
    boolean within;
    boolean useFilter;
    boolean preserve;
    boolean radial;
    boolean vertical;
    boolean exact = true;
    boolean cone;
    boolean subtract;
    boolean protect = true;
    boolean axisX = true;
    boolean axisY = true;
    boolean axisZ = true;
    boolean lockY;
    BrushOps.Interpolation interpolation = BrushOps.Interpolation.LINEAR;
    private BlockVector3 normal = BlockVector3.at(0, 1, 0);

    BrushDraft(EditorState editor) {
        this.editor = editor;
    }

    void mode(BrushOps.Mode next) {
        if (editor.busy() || next == mode) {
            return;
        }
        if (next == BrushOps.Mode.BIOME) {
            editor.discardStrokes();
        }
        changed();
        points.clear();
        mode = next;
        threshold = switch (next) {
            case ROUGH -> 15;
            case CRACK -> 10;
            case WELD -> 38;
            case MELT -> 70;
            default -> 50;
        };
        height = mode == BrushOps.Mode.LEVEL ? 0 : mode == BrushOps.Mode.SLOPE ? 3 : 1;
    }

    void point(BlockVector3 p, boolean start) {
        changed();
        if (start || mode == BrushOps.Mode.FILL) {
            points.clear();
            normal = editor.face;
        }
        if (points.isEmpty() || !points.get(points.size() - 1).equals(p)) {
            points.add(p);
        }
        editor.status = mode.label + " · " + points.size() + " 个落点 · 松开预览";
    }

    void changed() {
        editor.invalidateEdit();
        editor.error = null;
    }

    record Saved(BrushOps.Request request, boolean useFilter, boolean lockY) {}

    Saved snapshot() {
        var stroke = new BrushOps.Stroke(points, radius, strength, softness, spacing, seed, scale, within,
                useFilter ? editor.shape.filter() : ShapeOps.Filter.ANY);
        var palette = new BrushOps.Palette(primary, secondary, biome, surface, preserve,
                radial, interpolation, vertical, exact);
        var axes = BlockVector3.at(axisX ? 1 : 0, axisY ? 1 : 0, axisZ ? 1 : 0);
        var shape = new BrushOps.Shape(height, threshold, limit, protect, subtract,
                mode == BrushOps.Mode.SCULPT && lockY ? BlockVector3.at(0, 1, 0) : normal, axes, cone);
        var options = new BrushOps.Request(mode, stroke, palette, shape);
        return new Saved(options, useFilter, lockY);
    }

    void restore(Saved saved) {
        var request = saved.request;
        mode = request.mode();
        var stroke = request.stroke();
        points.clear();
        points.addAll(stroke.points());
        radius = stroke.radius();
        strength = stroke.strength();
        softness = stroke.softness();
        spacing = stroke.spacing();
        seed = stroke.seed();
        scale = stroke.scale();
        within = stroke.within();
        useFilter = saved.useFilter;
        if (useFilter) {
            editor.shape.filter(stroke.filter());
        }
        var palette = request.palette();
        primary = palette.primary();
        secondary = palette.secondary();
        biome = palette.biome();
        surface = palette.surface();
        preserve = palette.preserve();
        radial = palette.radial();
        interpolation = palette.interpolation();
        vertical = palette.vertical();
        exact = palette.exact();
        var shape = request.shape();
        height = shape.height();
        threshold = shape.threshold();
        limit = shape.limit();
        protect = shape.protect();
        subtract = shape.subtract();
        normal = shape.direction();
        axisX = shape.axes().getX() == 1;
        axisY = shape.axes().getY() == 1;
        axisZ = shape.axes().getZ() == 1;
        cone = shape.cone();
        lockY = saved.lockY;
        preview();
    }

    void preview() {
        if (editor.busy() || points.isEmpty()) {
            return;
        }
        changed();
        var selection = editor.selection;
        try {
            var options = snapshot().request;
            if (mode == BrushOps.Mode.BIOME) {
                editor.preview(ctx -> BrushOps.preview(ctx, selection, options));
            } else {
                editor.stroke(ctx -> BrushOps.preview(ctx, selection, options));
            }
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }
}
