// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.api.tool.SelectionSnapshot;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.protocol.Message.Op;

import java.util.List;
import java.util.Map;

/** Binds authenticated server operations to the common editor without loading local engine types. */
final class RemoteSession extends EditorSession {
    private final RemoteEditor editor;
    private final RemoteInspector inspector = new RemoteInspector();

    RemoteSession(RemoteEditor editor) {
        super(editor.camera, new RemoteGestures(editor), editor.extensions);
        this.editor = editor;
    }

    @Override
    boolean pin() {
        if (tool() != EditorTool.NOTE || busy() || editor.hover == null || hasDraft()) return false;
        editor.scene.mode(RemoteScene.Kind.PIN);
        editor.scene.point(editor.hover, true);
        return true;
    }

    @Override
    SelectionSnapshot snapshot() {
        var box = editor.box;
        List<Point> corners = box != null ? List.of(point(box.min()), point(box.max()))
                : editor.anchor == null ? List.of() : List.of(point(editor.anchor));
        return snapshot(editor.dimension, editor.revision, editor.composite, corners,
                editor.tools.points.stream().map(EditorSession::point).toList());
    }

    @Override RemoteEditor remote() { return editor; }
    @Override boolean active() { return editor.active(); }
    @Override boolean busy() { return editor.busy; }
    @Override boolean hasDraft() { return editor.hasDraft(); }
    @Override boolean hideSelf() { return editor.hideSelf; }
    @Override void toggleSelf() { editor.hideSelf = !editor.hideSelf; }
    @Override boolean guides() { return editor.showGuides; }
    @Override void toggleGuides() { editor.showGuides = !editor.showGuides; }
    @Override void refresh() { editor.send(Op.STATUS, Map.of()); }
    @Override void close() { editor.close(); }
    @Override void construct(Construction shape, String material) { editor.construct(shape, material); }
    @Override EditorTool tool() { return editor.palette.selected(); }
    @Override boolean visible(EditorTool tool) { return editor.palette.visible(tool); }
    @Override
    String tooltip(EditorTool tool) {
        return switch (tool) {
            case DRAFTS -> "草稿架: 切换到不兼容的工具时自动暂存，仅限本次连接及预览有效期内";
            case SHIFT -> editor.allowed("selection.shift") ? tool.tooltip() : "调整选框范围";
            case SHAPE, BUILD, BRUSH, MATERIAL, PATH, SCATTER, CLIPBOARD, HISTORY -> tool.label;
            default -> tool.tooltip();
        };
    }

    @Override boolean canSelect(EditorTool tool) { return editor.palette.canSelect(tool); }
    @Override void select(EditorTool tool) { editor.palette.select(tool); }
    @Override boolean modalLibrary() { return editor.library.visible; }

    @Override
    void overlay(ImGuiRenderer renderer) {
        RemoteSceneOverlay.draw(editor, renderer);
        var gizmo = editor.gizmo;
        boolean dragging = gizmo.active != null;
        var focus = dragging ? gizmo.active : gizmo.hot;
        GizmoOverlay.draw(gizmo.layout, focus, dragging, false, focus == null ? "" : focus.label());
    }

    @Override void inspector(ImGuiRenderer renderer, boolean compact) { inspector.draw(editor, renderer, compact); }

    @Override
    void beforeFrame(Minecraft client) {
        editor.palette.sync();
        inspector.syncInputs(editor);
    }

    @Override
    void drawDesign(DraftPanel architecture, ImGuiRenderer renderer) {
        architecture.draw(editor.camera, editor.box, renderer, editor.busy || editor.hasDraft(),
                editor.construction && editor.allowed("region.walls"),
                editor.construction && editor.allowed("region.set"), editor.materials,
                editor.block, editor::construct, editor.hasDraft(), editor.conflicts.total());
    }

    @Override
    boolean canDeselect() {
        return !busy() && (editor.box != null || editor.anchor != null || !editor.tools.points.isEmpty());
    }

    @Override
    void deselect() {
        if (canDeselect()) editor.clear();
    }

    @Override
    EditorChrome.Command analysis() {
        if (!editor.allowed("analysis.distr")) return null;
        return new EditorChrome.Command(!busy() && editor.box != null, editor::analyze);
    }

    @Override
    boolean previewHistory() {
        return editor.steps > 0 || !editor.tools.points.isEmpty() || editor.tools.canStep(true);
    }

    @Override
    EditorChrome.Command history(boolean redo) {
        if (!previewHistory() && !editor.allowed(redo ? "redo" : "undo")) return null;
        return new EditorChrome.Command(editor.canHistory(redo), () -> editor.history(redo));
    }

    @Override
    boolean canConfirm() {
        if (editor.scene.editing()) return !busy() && editor.scene.ready();
        return editor.canConfirm() || !hasDraft() && editor.palette.operationActive()
                && !editor.tools.standardBox() && editor.tools.canSubmit();
    }

    @Override
    void confirm() {
        if (editor.scene.editing() && canConfirm()) editor.scene.confirm();
        else if (canConfirm()) editor.confirm();
    }

    @Override
    boolean canCancel() {
        return editor.scene.pending() || modalLibrary() || hasDraft() || editor.anchor != null || !editor.tools.points.isEmpty() || editor.conflicts.total() != 0;
    }

    @Override
    boolean cancel() {
        if (busy()) return true;
        if (modalLibrary()) {
            editor.library.visible = false;
        } else if (editor.scene.pending()) {
            editor.scene.clear();
        } else if (hasDraft() || editor.conflicts.total() != 0) {
            editor.cancel();
        } else if (!editor.tools.points.isEmpty() || editor.anchor != null) {
            editor.tools.reset();
            editor.anchor = null;
            editor.dragging = null;
            editor.status = "已清空控制点";
        } else {
            return false;
        }
        return true;
    }

    @Override
    void overhead() {
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        if (editor.box != null) camera.orient(180, 90, editor.box, true);
        else camera.overhead(minecraft.player.position(), 20);
        editor.status = "俯视 · Home 复位";
    }

    @Override
    void resetCamera() {
        camera.reset();
        editor.status = "已回到玩家视角";
    }

    @Override
    EditorPanel.Prompt prompt(boolean compact) {
        String label = editor.previewLabel() + " · " + editor.estimatedChanges() + " 格";
        return new EditorPanel.Prompt(label, "确认写入世界 (Enter)", "取消预览 (Esc)", EditorWidgets.COL_WARNING);
    }

    @Override
    void menuExtras(float width, boolean compact) {
        String info = compact ? editor.server + " · " + editor.engine
                : "服务端: " + editor.server + " · 引擎: " + editor.engine;
        float x = width - ImGui.calcTextSizeX(info) - 12f;
        if (x > ImGui.getCursorPosX() + 12f) {
            ImGui.sameLine(x);
            EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, info);
        }
    }

    @Override
    void center(ImGuiRenderer renderer, float x, float y, float width, float height, boolean compact) {
        if (modalLibrary()) {
            inspector.libraryPanel.draw(editor, renderer, x, y, width, height, compact);
        } else if (editor.timeline.available()) {
            inspector.historyPanel.draw(editor, x, y, width, height, compact);
        }
    }

    @Override
    void status() {
        RemoteInspector.drawStatus(editor);
    }
}
