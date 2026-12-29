// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.protocol.Tool;

/** The server grants operations, not UI categories. Never enable an entire group from one grant. */
final class RemotePalette {
    private static final Tool[] OPERATIONS = Tool.values();
    private final RemoteEditor editor;
    private EditorTool mode;
    private EditorTool afterSave;

    RemotePalette(RemoteEditor editor) {
        this.editor = editor;
    }

    static EditorTool category(Tool operation) {
        return switch (operation) {
            case BOX -> EditorTool.SELECT;
            case CYLINDER, ELLIPSOID, POLYGON, LASSO, CONVEX, WAND, TRACE, FILTER -> EditorTool.SHAPE;
            case DRAW, ERASE, LINE, WALLS, HOLLOW, STACK, BALL, BUILD_CYLINDER, FACES, ARRAY,
                    EXTRUDE, SMEAR, CONNECTED_ERASE, MIRROR -> EditorTool.BUILD;
            case PAINT, NOISE, GRADIENT, FLOOD, RAISE, LEVEL, SLOPE, SMOOTH, SCULPT,
                    BIOME, ROCK, WELD, MELT, SMOOTH_3D, DISTORT, ROUGH, BLEND, CRACK -> EditorTool.BRUSH;
            case PATH, ROAD, SWEEP, STRIP, PIPE, TUBE_BOX, PATCH, FAN, MESH, LATHE, SUPER, TEXT,
                    ROTATE_ARRAY, TWIST -> EditorTool.PATH;
            case SCATTER, STAMP -> EditorTool.SCATTER;
            case CUT, MOVE, PASTE, CLONE -> EditorTool.CLIPBOARD;
            case EXPRESSION -> EditorTool.EXPRESSION;
            case FLUID -> EditorTool.FLUID;
        };
    }

    private Tool first(EditorTool category, boolean selectable) {
        for (Tool candidate : OPERATIONS) {
            if (category(candidate) == category && (selectable
                    ? editor.tools.canChoose(candidate) : editor.tools.allowed(candidate))) return candidate;
        }
        return null;
    }

    boolean visible(EditorTool category) {
        return switch (category) {
            case HAND, LIBRARY, INSPECT, RULER, NOTE -> true;
            case DRAFTS -> editor.extended;
            case SHIFT -> editor.allowed("selection.shift") || editor.allowed("selection.expand")
                    || editor.allowed("selection.contract");
            case MATERIAL -> editor.allowed("region.set") || editor.allowed("region.replace");
            case HISTORY -> editor.timeline.available();
            case CLIPBOARD -> editor.allowed("clipboard.copy") || first(category, false) != null;
            default -> first(category, false) != null;
        };
    }

    EditorTool selected() {
        if (editor.library.visible) return EditorTool.LIBRARY;
        if (mode != null && visible(mode)) return mode;
        return editor.tools.allowed(editor.tools.tool) ? category(editor.tools.tool) : EditorTool.HAND;
    }

    boolean operationActive() {
        return !editor.library.visible && mode == null && editor.tools.allowed(editor.tools.tool);
    }

    void activate(Tool tool) {
        mode = null;
        editor.tools.choose(tool);
    }

    void sync() {
        if (mode != null && !visible(mode)) mode = null;
        if (mode != null || editor.library.visible || editor.tools.allowed(editor.tools.tool)) return;
        for (Tool candidate : OPERATIONS) {
            if (editor.tools.canChoose(candidate)) {
                editor.tools.choose(candidate);
                return;
            }
        }
    }

    private boolean needsShelf(EditorTool category) {
        return editor.extended && editor.hasDraft() && editor.changes > 0 && category != selected()
                && category != EditorTool.DRAFTS && first(category, true) == null;
    }

    void saved(boolean success) {
        var target = afterSave;
        afterSave = null;
        if (target == null || !success || editor.hasDraft()) return;
        editor.tools.reset();
        select(target);
    }

    boolean canSelect(EditorTool category) {
        if (!editor.active() || editor.busy || !visible(category)) return false;
        if (needsShelf(category)) return true;
        if (category == EditorTool.LIBRARY) return editor.library.ready();
        if (category == EditorTool.DRAFTS) return true;
        if (category == EditorTool.HISTORY) return editor.timeline.ready();
        if (category == selected()) return true;
        return !editor.hasDraft() || first(category, true) != null;
    }

    void select(EditorTool category) {
        if (!canSelect(category)) return;
        if (needsShelf(category)) {
            afterSave = category;
            editor.send(top.aihmc.voxitect.protocol.Message.Op.STATUS, java.util.Map.of("shelf", "save"));
            return;
        }
        if (category == EditorTool.LIBRARY) {
            if (editor.library.visible) editor.library.visible = false;
            else editor.library.open(editor.library.canBrowse(editor.library.scope) ? editor.library.scope : "local");
            return;
        }
        editor.library.visible = false;
        editor.timeline.page = null;
        if (category == EditorTool.HISTORY) {
            editor.timeline.refresh();
            return;
        }
        if (category == selected() && (mode != null || operationActive())) return;
        Tool target = first(category, true);
        mode = target == null ? category : null;
        editor.scene.clear();
        editor.tools.reset();
        editor.gizmo.cancel();
        editor.anchor = null;
        editor.dragging = null;
        editor.camera.design.begin(Drafting.Mode.NONE);
        if (target != null) editor.tools.choose(target);
        editor.status = category.label;
    }
}
