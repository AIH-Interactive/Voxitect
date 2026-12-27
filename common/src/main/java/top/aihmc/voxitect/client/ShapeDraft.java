// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.world.Cells;
import top.aihmc.voxitect.world.ShapeOps;
import top.aihmc.voxitect.world.Sightline;

import java.util.ArrayList;
import java.util.List;

final class ShapeDraft {
    private final EditorState editor;
    final List<BlockVector3> points = new ArrayList<>();
    ShapeOps.Mode mode = ShapeOps.Mode.WAND;
    Cells.Combine combine = Cells.Combine.REPLACE;
    int below;
    int above;
    int gap;
    int limit = 4096;
    boolean exactState;
    boolean within;
    boolean horizontalOnly;
    boolean bySight = true;
    boolean nonSolid;
    int depth = 1;
    Sightline.View view;
    private boolean planarLasso;
    String block = "";
    String mask = "";
    String neighbor = "";
    boolean invertNeighbor;
    int minY = -2048;
    int maxY = 2047;
    ShapeOps.Preview pending;
    private ShapeOps.Request request;

    ShapeDraft(EditorState editor) {
        this.editor = editor;
    }

    void changed() {
        pending = null;
        request = null;
        editor.error = null;
    }

    void clear() {
        view = null;
        points.clear();
        changed();
    }

    void mode(ShapeOps.Mode next) {
        if (mode != next && !editor.busy()) {
            clear();
            mode = next;
        }
    }

    void remove() {
        if (!points.isEmpty() && !editor.busy()) {
            points.remove(points.size() - 1);
            changed();
        }
    }

    boolean sightLasso() {
        return mode == ShapeOps.Mode.LASSO && bySight;
    }

    void point(BlockVector3 point, boolean start) {
        if (mode == ShapeOps.Mode.FILTER || editor.busy()) {
            return;
        }
        changed();
        if (start && mode == ShapeOps.Mode.LASSO) planarLasso = editor.camera.design.planar;
        switch (mode) {
            case WAND -> points.clear();
            case DRAW, LASSO -> {
                if (start) {
                    points.clear();
                }
            }
            case BOX, ELLIPSOID, CYLINDER -> {
                if (start && points.size() == 2) {
                    points.clear();
                }
                if (points.size() == 2) {
                    points.remove(points.size() - 1);
                }
            }
            case POLYGON, CONVEX -> {
                if (!start) {
                    return;
                }
            }
            default -> throw new IllegalStateException("不能在筛选模式添加坐标");
        }
        if (points.isEmpty() || !points.get(points.size() - 1).equals(point)) {
            points.add(point);
        }
        editor.status = mode.label + " · " + points.size() + " 个点";
    }

    void release() {
        if (mode != ShapeOps.Mode.FILTER && points.size() >= mode.minimum) {
            preview();
        }
    }

    void filter(ShapeOps.Filter value) {
        block = value.block();
        mask = value.mask();
        neighbor = value.neighbor();
        invertNeighbor = value.invertNeighbor();
        minY = value.minY();
        maxY = value.maxY();
    }

    ShapeOps.Filter filter() {
        return new ShapeOps.Filter(block, mask, neighbor, invertNeighbor, minY, maxY);
    }

    void preview() {
        if (editor.busy()) {
            return;
        }
        changed();
        var selection = editor.selection;
        try {
            var sight = sightLasso() && !planarLasso ? new Sightline(view, depth, nonSolid) : null;
            var options = new ShapeOps.Request(mode, combine, points, below, above, exactState, gap, limit,
                    within, filter(), horizontalOnly, sight);
            editor.run(ctx -> ShapeOps.preview(ctx, selection, options), result -> {
                request = options;
                pending = result;
                editor.status = "复合选区 · " + result.cells().members().size() + " 格，含空气 " + result.air()
                        + " 格 · " + editor.elapsed() + " ms";
            });
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }

    void confirm() {
        var selection = editor.selection;
        var preview = pending;
        var options = request;
        editor.run(ctx -> ShapeOps.apply(ctx, selection, options, preview), result -> {
            editor.sync(result);
            clear();
            editor.status = "已更新选区 · " + result.info().selectedVolume() + " 格，未改动方块";
            editor.shelf.consumed();
        });
    }
}
