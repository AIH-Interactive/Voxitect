// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.api.tool.SelectionSnapshot;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.world.WorldAccess;

import java.util.List;

/** Loaded only by the integrated-world entry after checking for WorldEdit. */
public final class LocalSession extends EditorSession {
    final EditorState editor;
    private final WorldAccess world;
    private final LocalInspector inspector = new LocalInspector();

    public LocalSession(WorldAccess world) {
        this(world, new EditorState(world, new WorkspaceFiles(world.workspace())));
    }

    private LocalSession(WorldAccess world, EditorState editor) {
        super(editor.camera, new Viewport(editor), ToolPalette.local());
        this.editor = editor;
        this.world = world;
    }

    @Override
    void added() {
        editor.refresh();
        editor.scene.load();
        editor.shelf.load();
    }

    @Override
    void tick() {
        editor.reviewPreview();
    }

    @Override
    EditorView.Layer layer(Minecraft client) {
        if (editor.tool == EditorTool.FLUID || editor.conflicts.total() != 0) {
            return null;
        }
        return editor.file.active() ? editor.file.layer() : editor.candidates.layer(client, editor);
    }

    @Override
    void beforeFrame(Minecraft client) {
        editor.library.beginFrame(client);
        inspector.syncCoordinates(editor);
    }

    @Override
    void afterFrame(Minecraft client) {
        if (editor.tool == EditorTool.LIBRARY) {
            editor.library.endFrame(client);
            editor.file.resumePreview();
        }
    }

    @Override
    void drawDesign(DraftPanel architecture, ImGuiRenderer renderer) {
        architecture.draw(editor.camera, editor.designBounds(), renderer,
                editor.busy() || editor.hasDraft() || editor.previewHistory() || editor.file.active(),
                true, true, null, editor.build.material, editor::construct, editor.preview != null,
                editor.conflicts.total());
    }

    @Override
    void overlay(ImGuiRenderer renderer) {
        SceneOverlay.draw(editor, renderer);
        var gizmo = editor.gizmo;
        GizmoOverlay.draw(gizmo.layout, gizmo.hover, gizmo.dragging(), gizmo.local(),
                gizmo.hover == null ? "" : gizmo.label(gizmo.hover));
    }

    @Override
    boolean pin() {
        if (editor.tool != EditorTool.NOTE || busy() || editor.hover == null) return false;
        editor.scene.mode(SceneNotes.Kind.PIN);
        editor.scene.point(editor.hover, true);
        return true;
    }

    @Override boolean selectionReady() { return editor.selection != null; }

    private static Point point(BlockVector3 block) {
        return new Point(block.getX(), block.getY(), block.getZ());
    }

    @Override
    SelectionSnapshot snapshot() {
        var selection = editor.selection;
        if (selection == null) throw new IllegalStateException("尚未读取世界选区");
        var box = selection.bounds();
        List<Point> corners = box != null ? List.of(point(box.first()), point(box.second()))
                : selection.partial() == null ? List.of() : List.of(point(selection.partial()));
        var controls = switch (editor.tool) {
            case PATH -> editor.path.nodes.stream().map(node -> point(node.position())).toList();
            case SHAPE -> editor.shape.points.stream().map(LocalSession::point).toList();
            default -> camera.design.points.stream().map(EditorSession::point).toList();
        };
        return snapshot(editor.info.dimension(), editor.selectionRevision, !selection.cuboid(), corners, controls);
    }

    @Override boolean active() { return world.isCurrent(); }
    @Override boolean busy() { return editor.busy() || extensions.pending(); }
    @Override boolean hasDraft() { return editor.hasDraft(); }
    @Override boolean hideSelf() { return editor.hideSelf; }
    @Override void toggleSelf() { editor.hideSelf = !editor.hideSelf; }
    @Override boolean guides() { return editor.showGuides; }
    @Override void toggleGuides() { editor.showGuides = !editor.showGuides; }
    @Override void refresh() { editor.refresh(); }
    @Override void close() { editor.close(); }
    @Override void overhead() { editor.overhead(); }
    @Override void resetCamera() { editor.resetCamera(); }
    @Override void construct(Construction shape, String material) { editor.construct(shape, material); }
    @Override EditorTool tool() { return editor.tool; }
    @Override boolean visible(EditorTool tool) { return true; }
    @Override boolean canSelect(EditorTool tool) { return !busy(); }
    @Override void select(EditorTool tool) { editor.select(tool); }
    @Override boolean canDeselect() { return editor.canDeselect(); }
    @Override void deselect() { editor.deselect(); }
    @Override boolean previewHistory() { return editor.previewHistory(); }
    @Override boolean canConfirm() { return editor.canConfirm(); }
    @Override void confirm() { editor.confirm(); }
    @Override boolean canCancel() { return hasDraft() || editor.file.active(); }
    @Override boolean cancel() { return editor.cancel(); }
    @Override void selectionExtras() { inspector.selectionExtras(editor); }

    @Override
    EditorChrome.Command history(boolean redo) {
        return new EditorChrome.Command(editor.canHistory(redo), () -> editor.history(redo));
    }

    @Override
    EditorChrome.Command analysis() {
        return new EditorChrome.Command(LocalInspector.canAnalyzeSelection(editor),
                () -> LocalInspector.analyzeSelection(editor));
    }

    @Override
    void inspector(ImGuiRenderer renderer, boolean compact) {
        inspector.draw(editor, renderer, compact);
    }

    @Override
    void center(ImGuiRenderer renderer, float x, float y, float width, float height, boolean compact) {
        if (editor.tool == EditorTool.LIBRARY && !editor.file.active()) {
            inspector.libraryPanel.drawBrowser(editor, renderer, x, y, width, height, compact);
        }
    }

    @Override
    void status() {
        if (editor.busy()) {
            PanelWidgets.textColored(PanelWidgets.COL_WARNING, "处理中...");
        } else if (!PanelWidgets.isBlank(editor.error)) {
            PanelWidgets.textColored(PanelWidgets.COL_DANGER, "错误: " + editor.error.trim());
        } else {
            if (editor.conflicts.total() > 0) {
                PanelWidgets.textColored(PanelWidgets.COL_DANGER, editor.conflicts.label()
                        + (editor.preview != null && editor.preview.inverse() ? " · 跳过冲突" : " · 请重新预览"));
            } else {
                String status = PanelWidgets.isBlank(editor.status) ? "就绪" : editor.status.trim();
                PanelWidgets.textColored(PanelWidgets.COL_TEXT_PRIMARY, status);
            }
        }
    }

    @Override
    EditorPanel.Prompt prompt(boolean compact) {
        String suffix;
        String okTip;
        String cancelTip;
        int labelColor;
        if (editor.history.target >= 0) {
            suffix = compact ? "" : " · 将依次修改世界";
            okTip = "确认定位共享历史 (Enter)";
            cancelTip = "取消定位 (Esc)";
            labelColor = EditorWidgets.COL_WARNING;
        } else if (editor.scene.pending()) {
            suffix = compact ? "" : " · 仅本地，不改世界";
            okTip = "确认本地标注 (Enter)";
            cancelTip = "取消标注草稿 (Esc)";
            labelColor = EditorWidgets.COL_SELECTION;
        } else if (editor.shape.pending != null) {
            boolean empty = editor.shape.pending.cells().members().isEmpty();
            suffix = compact ? "" : (empty ? " · 确认将清除选区" : " · 仅更新选区，不改方块");
            okTip = empty ? "确认清除当前选区 (Enter)" : "确认更新复合选区 (Enter)";
            cancelTip = "取消预览 (Esc)";
            labelColor = empty ? EditorWidgets.COL_WARNING : EditorWidgets.COL_SELECTION;
        } else if (editor.preview != null) {
            suffix = compact ? "" : " · 将写入世界";
            okTip = "确认写入世界 (Enter)";
            cancelTip = "取消预览 (Esc)";
            labelColor = EditorWidgets.COL_WARNING;
        } else if (editor.frameDraft != null) {
            suffix = compact ? "" : " · 仅更新选区";
            okTip = "确认更新选区 (Enter)";
            cancelTip = "取消草稿 (Esc)";
            labelColor = EditorWidgets.COL_SELECTION;
        } else {
            suffix = compact ? "" : " · 仅本地参考点";
            okTip = "确认参考点 (Enter)";
            cancelTip = "取消草稿 (Esc)";
            labelColor = EditorWidgets.COL_SELECTION;
        }
        return new EditorPanel.Prompt(editor.draftLabel() + suffix, okTip, cancelTip, labelColor);
    }
}
