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
    private boolean drawing;

    RemoteTools(RemoteEditor editor) {
        this.editor = editor;
    }

    boolean allowed(Tool choice) {
        return editor.allowed(choice.permission)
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
        tool = choice;
        chance = choice == Tool.SCATTER || choice == Tool.STAMP ? 35 : 100;
        radius = choice.group == Tool.Group.BRUSH || choice.group == Tool.Group.TERRAIN ? 2 : 0;
        onFace = choice.readsClipboard() || choice == Tool.DRAW;
        freehand = false;
        within = false;
        turns = 0;
        mirror = false;
        editor.status = choice.label;
    }

    boolean standardBox() {
        return tool == Tool.BOX && combine.equals("replace");
    }

    boolean collectStroke() {
        return tool.stroke() || tool == Tool.TRACE || tool == Tool.LASSO
                || tool.group == Tool.Group.PATH && freehand;
    }

    void reset() {
        drawing = false;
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
            if (forward) points.add(redo.removeLast());
            else redo.add(points.removeLast());
            editor.status = "控制点 " + points.size();
        }
        return true;
    }

    boolean press(Cell p, Cell face) {
        if (p == null || !canChoose(tool) || tool.minimum == 0) return false;
        if (collectStroke() || tool.minimum == 1 || tool == Tool.BOX && points.size() >= 2) reset();
        drawing = true;
        point(p, face);
        return true;
    }

    void point(Cell p, Cell face) {
        if (!drawing || p == null) return;
        if (onFace && face != null) p = p.offset(face.x(), face.y(), face.z());
        if (points.size() >= PathPoints.LIMIT) {
            editor.status = "控制点已达上限，请分段绘制";
            return;
        }
        if (points.isEmpty() || !p.equals(points.getLast())) {
            points.add(p);
            redo.clear();
        }
    }

    void release() {
        if (!drawing) return;
        drawing = false;
        if (collectStroke() || tool.minimum == 1 || tool == Tool.BOX && points.size() == 2) submit();
    }

    boolean canSubmit() {
        return canChoose(tool) && points.size() >= tool.minimum && (!within || editor.box != null);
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
        byte[] data = PathPoints.encode(points);
        editor.send(tool.group == Tool.Group.SELECT ? Op.SELECT : Op.PREVIEW, fields, data);
    }
}
