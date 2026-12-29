// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.PathPoints;
import top.aihmc.voxitect.protocol.Tool;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Client gesture state. Only control points and whitelisted parameters leave the client. */
final class RemoteTools {
    private final RemoteEditor editor;
    private final List<Cell> redo = new ArrayList<>();
    final List<Cell> points = new ArrayList<>();
    final RemoteSettings settings = new RemoteSettings();
    Tool tool = Tool.BOX;
    String combine = "replace";
    boolean freehand;
    boolean bezier = true;
    boolean within;
    boolean skipAir = true;
    boolean mirror;
    boolean onFace;
    int radius;
    int height = 1;
    int above;
    int below;
    int chance = 100;
    int seed = 42;
    int count = 2;
    int turns;
    String formula = "(x + z) % 2 == 0 ? 1 : -1";
    int scale = 16;
    int fluidSteps = 4;
    int reach = 7;
    boolean lava;
    boolean source = true;
    boolean renew;
    boolean supported = true;
    private boolean drawing;

    RemoteTools(RemoteEditor editor) {
        this.editor = editor;
    }

    boolean allowed(Tool choice) {
        return (!choice.extended() || editor.extended) && editor.allowed(choice.permission)
                && (!choice.needsPaste() || editor.allowed("clipboard.paste"))
                && (choice != Tool.MIRROR || editor.allowed("clipboard.flip") || editor.allowed("clipboard.rotate"))
                && (choice != Tool.WAND && choice != Tool.FILTER || editor.allowed("analysis.distr"));
    }

    boolean canChoose(Tool choice) {
        return !editor.busy && allowed(choice)
                && (!editor.hasDraft() || editor.steps > 0 && choice.stroke());
    }

    void choose(Tool choice) {
        if (tool == choice || !canChoose(choice)) return;
        reset();
        editor.anchor = null;
        editor.dragging = null;
        editor.gizmo.cancel();
        editor.camera.design.begin(Drafting.Mode.NONE);
        tool = choice;
        settings.clear();
        if (choice == Tool.ROAD && editor.extended && editor.block.equals("minecraft:stone")) {
            editor.block = "minecraft:gray_concrete";
        }
        height = 1;
        count = choice == Tool.HOLLOW ? 1 : 2;
        chance = choice == Tool.SCATTER || choice == Tool.STAMP ? 35 : 100;
        radius = choice.group == Tool.Group.BRUSH || choice.group == Tool.Group.TERRAIN ? 2 : 0;
        if (choice.pathEditor() && editor.extended) radius = 4;
        if (choice == Tool.BALL || choice == Tool.BUILD_CYLINDER) radius = 3;
        if (choice == Tool.EXPRESSION) {
            radius = 3;
            if (editor.from.equals("minecraft:air")) editor.from = "minecraft:black_concrete";
        }
        onFace = choice.readsClipboard() || choice == Tool.DRAW || choice == Tool.FLUID;
        freehand = false;
        within = false;
        turns = 0;
        mirror = false;
        editor.status = choice.label;
    }

    int activePoint() {
        if (!editor.extended || !editor.palette.operationActive() || editor.hasDraft() || drawing || points.isEmpty()) {
            return -1;
        }
        if (tool == Tool.STAMP) return editor.scatter.selected(points.size());
        return tool.pathEditor() ? settings.nodes.selected(points.size()) : -1;
    }

    void selectPoint(int index) {
        if (tool == Tool.STAMP) editor.scatter.select(index);
        else settings.nodes.select(index);
    }

    boolean standardBox() {
        return tool == Tool.BOX && combine.equals("replace");
    }

    boolean collectStroke() {
        return tool == Tool.BIOME || tool.stroke() || tool == Tool.TRACE || tool == Tool.LASSO
                || tool.group == Tool.Group.PATH && freehand;
    }

    void reset() {
        drawing = false;
        settings.resetPoints();
        editor.scatter.clear();
        redo.clear();
        points.clear();
    }

    boolean collecting() {
        return drawing;
    }

    boolean canStep(boolean forward) {
        return forward ? !redo.isEmpty() : !points.isEmpty();
    }

    boolean step(boolean forward) {
        if (points.isEmpty() && redo.isEmpty()) return false;
        if (canStep(forward)) {
            if (forward) points.add(redo.remove(redo.size() - 1));
            else redo.add(points.remove(points.size() - 1));
            editor.status = "控制点 " + points.size();
        }
        return true;
    }

    boolean press(Cell p, Cell face) {
        if (p == null || !canChoose(tool) || tool.minimum == 0 && tool.group != Tool.Group.ADVANCED) return false;
        if (tool.group == Tool.Group.ADVANCED && editor.box == null) {
            editor.status = "请先选择区域";
            return false;
        }
        if (collectStroke() || tool.minimum == 1 || tool == Tool.BOX && points.size() >= 2) reset();
        drawing = true;
        settings.hit(face);
        point(p, face);
        return true;
    }

    void point(Cell p, Cell face) {
        if (!drawing || p == null) return;
        if (onFace && face != null) p = p.offset(face.x(), face.y(), face.z());
        if (tool.pathEditor() && settings.enabled("lockHeight") && !points.isEmpty()) {
            p = new Cell(p.x(), points.get(0).y(), p.z());
        }
        if (points.size() >= PathPoints.LIMIT) {
            editor.status = "控制点已达上限，请分段绘制";
            return;
        }
        if (points.isEmpty() || !p.equals(points.get(points.size() - 1))) {
            points.add(p);
            if (tool.pathEditor()) settings.nodes.select(points.size() - 1);
            redo.clear();
        }
    }

    void release() {
        if (!drawing) return;
        drawing = false;
        if (collectStroke() || tool.minimum == 1 || tool == Tool.BOX && points.size() == 2) submit();
    }

    boolean canSubmit() {
        return canChoose(tool) && points.size() >= tool.minimum
                && (editor.box != null || !within && tool.group != Tool.Group.ADVANCED);
    }

    void submit() {
        if (!canSubmit()) {
            editor.status = tool.label + " · 至少需要 " + tool.minimum + " 个点";
            return;
        }
        var fields = new HashMap<String, String>();
        fields.put("tool", tool.name());
        fields.put("block", editor.block);
        fields.put("from", editor.from);
        fields.put("combine", combine);
        fields.put("radius", Integer.toString(radius));
        fields.put("height", Integer.toString(height));
        fields.put("above", Integer.toString(above));
        fields.put("below", Integer.toString(below));
        fields.put("seed", Integer.toString(seed));
        fields.put("chance", Integer.toString(chance));
        fields.put("count", Integer.toString(count));
        fields.put("turns", Integer.toString(turns));
        fields.put("mirror", Boolean.toString(mirror));
        fields.put("curve", bezier && !freehand ? "bezier" : "line");
        fields.put("within", Boolean.toString(within));
        fields.put("skipAir", Boolean.toString(skipAir));
        if (tool == Tool.EXPRESSION) {
            fields.put("formula", formula);
            fields.put("scale", Integer.toString(scale));
        } else if (tool == Tool.FLUID) {
            fields.put("steps", Integer.toString(fluidSteps));
            fields.put("reach", Integer.toString(reach));
            fields.put("lava", Boolean.toString(lava));
            fields.put("source", Boolean.toString(source));
            fields.put("renew", Boolean.toString(renew));
            fields.put("supported", Boolean.toString(supported));
        }
        try {
            if (editor.extended) {
                settings.describe(this, fields);
                if (tool == Tool.STAMP) editor.scatter.describe(fields, points);
            }
            editor.send(tool.group == Tool.Group.SELECT ? Op.SELECT : Op.PREVIEW, fields, PathPoints.encode(points));
        } catch (IllegalArgumentException invalid) {
            editor.status = invalid.getMessage();
        }
    }
}
