package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Selections;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SelectionInputTest {
    @TempDir Path workspace;
    private static final BlockVector3 A = BlockVector3.at(-42, 64, -18);
    private static final BlockVector3 B = BlockVector3.at(-40, 65, -15);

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
