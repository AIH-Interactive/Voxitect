// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.protocol.FluidSpread;
import top.aihmc.voxitect.world.AdvancedOps;
import top.aihmc.voxitect.world.ShapeOps;

import java.util.ArrayList;
import java.util.List;

final class AdvancedDraft {
    record Saved(AdvancedOps.Expression formula, FluidSpread.Options fluid, List<BlockVector3> points,
                 boolean useFilter, ShapeOps.Filter filter, boolean onFace) {}

    private final EditorState editor;
    final List<BlockVector3> points = new ArrayList<>();
    String formula = "d > r ? 0 : (x + z) % 2 == 0 ? 1 : -1";
    String positive = "minecraft:quartz_block";
    String negative = "minecraft:black_concrete";
    int seed = 42;
    int scale = 8;
    int radius = 3;
    boolean lava;
    int steps = 5;
    int reach = 7;
    boolean source = true;
    boolean renew;
    boolean supported = true;
    boolean onFace = true;
    boolean useFilter;

    AdvancedDraft(EditorState editor) {
        this.editor = editor;
    }

    void changed() {
        editor.invalidateEdit();
        editor.error = null;
    }

    void point(BlockVector3 hit, boolean start) {
        changed();
        boolean fluid = editor.tool == EditorState.Tool.FLUID;
        if (start && !fluid) {
            points.clear();
        }
        var point = fluid && onFace ? hit.add(editor.face) : hit;
        if (points.size() >= 4096) {
            editor.error = "最多 4096 个落点";
            return;
        }
        if (points.isEmpty() || !points.get(points.size() - 1).equals(point)) {
            points.add(point);
        }
        editor.status = (fluid ? "流体起点 " : "表达式笔迹 ") + points.size() + " · 松开预览";
    }

    Saved snapshot() {
        return new Saved(new AdvancedOps.Expression(formula, seed, scale, radius, positive, negative),
                new FluidSpread.Options(lava, steps, reach, source, renew, supported), List.copyOf(points),
                useFilter, useFilter ? editor.shape.filter() : ShapeOps.Filter.ANY, onFace);
    }

    void restore(Saved saved) {
        var script = saved.formula;
        formula = script.formula();
        positive = script.positive();
        negative = script.negative();
        seed = script.seed();
        scale = script.scale();
        radius = script.radius();
        var water = saved.fluid;
        lava = water.lava();
        steps = water.steps();
        reach = water.reach();
        source = water.source();
        renew = water.renew();
        supported = water.supported();
        onFace = saved.onFace;
        useFilter = saved.useFilter;
        if (useFilter) {
            editor.shape.filter(saved.filter);
        }
        points.clear();
        points.addAll(saved.points);
        preview();
    }

    void clear() {
        changed();
        points.clear();
    }

    void preview() {
        if (editor.busy()) {
            return;
        }
        changed();
        var selection = editor.selection;
        try {
            var draft = snapshot();
            if (editor.tool == EditorState.Tool.FLUID) {
                editor.preview(ctx -> AdvancedOps.fluid(ctx, selection, draft.fluid, draft.points, draft.filter));
            } else {
                editor.stroke(ctx -> AdvancedOps.expression(ctx, selection, draft.formula, draft.points, draft.filter));
            }
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }
}
