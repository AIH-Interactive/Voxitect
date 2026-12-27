// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.Cells;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.Selections;
import top.aihmc.voxitect.world.ShapeOps;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SelectionInputTest {
    @TempDir Path workspace;
    private static final BlockVector3 A = BlockVector3.at(-42, 64, -18);
    private static final BlockVector3 B = BlockVector3.at(-40, 65, -15);

    @Test
    void pathUndoStopsAtEmptyDraftAndNewInputDropsRedo() {
        var editor = new EditorState(null, new WorkspaceFiles(workspace));
        editor.select(EditorState.Tool.PATH);
        editor.point(A, true);
        editor.releasePoint();
        var first = List.copyOf(editor.path.nodes);
        assertEquals(1, first.size());
        editor.history(false);
        assertTrue(editor.path.nodes.isEmpty());
        assertFalse(editor.canHistory(false));
        editor.history(true);
        assertEquals(first, editor.path.nodes);
        editor.history(false);
        editor.point(B, true);
        editor.releasePoint();
        assertNotEquals(first, editor.path.nodes);
        assertFalse(editor.canHistory(true));
    }

    @Test
    void twoClicksAndEndpointDragStayLocal() {
        var editor = new EditorState(null, new WorkspaceFiles(workspace));
        editor.select(EditorState.Tool.SELECT);
        editor.point(B, true);
        assertEquals(1, editor.frame().volume());
        editor.point(A, true);
        assertEquals(new Box(B, A), editor.frame());
        editor.point(B, true);
        editor.point(B.add(0, 1, 0), false);
        assertEquals(36, editor.frame().volume());
        assertTrue(editor.cancel());
        assertNull(editor.frame());
    }

    @Test
    void deselectDropsTheFirstCornerAndStartsANewBoxWithoutMovingTheAnchor() {
        var editor = new EditorState(null, new WorkspaceFiles(workspace));
        editor.sync(new Selections.Snapshot(new EditContext.Info("test", false, 0), null, null, false));
        editor.anchor = A;
        editor.select(EditorState.Tool.SELECT);
        assertFalse(editor.canDeselect());
        editor.point(A, true);
        assertTrue(editor.canDeselect());
        editor.deselect();
        assertFalse(editor.hasDraft());
        assertFalse(editor.canDeselect());
        assertEquals(A, editor.anchor);
        editor.point(B, true);
        assertEquals(new Box(B, B), editor.frame());
    }

    @Test
    void deselectDiscardsOnlyTheUnconfirmedShape() {
        var editor = new EditorState(null, new WorkspaceFiles(workspace));
        editor.select(EditorState.Tool.SHAPE);
        editor.shape.points.add(A);
        editor.shape.pending = new ShapeOps.Preview(Cells.of(List.of(A)), 0, Set.of());
        assertTrue(editor.canDeselect());
        editor.deselect();
        assertTrue(editor.shape.points.isEmpty());
        assertNull(editor.shape.pending);
        assertFalse(editor.canDeselect());
    }

    @Test
    void partialSelectionCanBeClearedButAPendingWriteKeepsItsSelection() {
        var editor = new EditorState(null, new WorkspaceFiles(workspace));
        editor.sync(new Selections.Snapshot(new EditContext.Info("test", true, 0), null, B, true));
        assertTrue(editor.canDeselect());
        var box = new Box(A, B);
        editor.sync(new Selections.Snapshot(new EditContext.Info("test", true, 24), box, null, true));
        var preview = new Edits.Preview(1, "填充", 24, 24, 24, List.of(), "", List.of(),
                top.aihmc.voxitect.protocol.Conflicts.NONE, false);
        editor.acceptPreview(preview);
        assertFalse(editor.canDeselect());
        editor.deselect();
        assertSame(preview, editor.preview);
        assertEquals(box, editor.frame());
    }

    @Test
    void cancellingClipboardTargetRemovesOnlyTheGuide() {
        var editor = new EditorState(null, new WorkspaceFiles(workspace));
        editor.tool = EditorState.Tool.CLIPBOARD;
        editor.clip.landing = A;
        editor.clip.origin = B;
        assertFalse(editor.canConfirm());
        assertTrue(editor.cancel());
        assertNull(editor.clip.landing);
        assertEquals(B, editor.clip.origin);
    }

    @Test
    void dragUsesInitialBoxAndDropsPreviousDistribution() {
        var editor = new EditorState(null, new WorkspaceFiles(workspace));
        var box = new Box(A, B);
        editor.sync(new Selections.Snapshot(new EditContext.Info("test", true, 24), box, null, true));
        editor.stats = new Selections.Distribution(List.of(), List.of());
        editor.select(EditorState.Tool.SHIFT);
        editor.point(A, true);
        editor.point(A.add(1, 1, 1), false);
        editor.point(A.add(2, 2, 2), false);
        assertNull(editor.stats);
        assertEquals(box.shift(BlockVector3.at(2, 2, 2)), editor.frame());
        editor.select(EditorState.Tool.INSPECT);
        assertEquals(box, editor.frame());
        assertEquals(box.shift(BlockVector3.at(2, 2, 2)), editor.shelf.entries.getFirst().read(Box.class));
        assertFalse(editor.hasDraft());
    }
}
