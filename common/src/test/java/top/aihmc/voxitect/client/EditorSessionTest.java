// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.Tool;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EditorSessionTest {
    private final ArrayList<Message> sent = new ArrayList<>();

    private RemoteEditor editor(String grants) {
        var state = Message.of(Op.STATE, 2, 25, 1, Map.of(
                "server", "Paper", "engine", "FastAsyncWorldEdit", "world", "overworld", "grants", grants,
                "a", "1,2,3", "b", "2,3,4", "volume", "8"));
        return new RemoteEditor(state, () -> true, sent::add, Path.of("blueprints"));
    }

    @Test
    void commonEntryAndRemoteSignaturesResolveWithoutLocalBindings() {
        if (Boolean.getBoolean("voxitect.test.noWorldEdit")) {
            assertThrows(ClassNotFoundException.class, () -> Class.forName("com.sk89q.worldedit.WorldEdit"));
        }
        for (Class<?> type : new Class<?>[] {VoxitectScreen.class, EditorSession.class, EditorPanel.class,
                EditorViewport.class, RemoteSession.class, RemoteInspector.class, RemoteGestures.class,
                RemotePalette.class, EditorWidgets.class, EditorTool.class, EditorChrome.class}) {
            type.getDeclaredConstructors();
            type.getDeclaredMethods();
            type.getDeclaredFields();
        }
        assertThrows(ClassNotFoundException.class, () -> Class.forName(
                "top.aihmc.voxitect.client." + "Remote" + "Screen"));
    }

    @Test
    void viewOnlySessionNeverIssuesUnauthorizedActions() {
        var editor = editor("use");
        var session = new RemoteSession(editor);
        assertSame(editor, session.remote());
        assertTrue(session.hideSelf());
        assertTrue(session.visible(EditorTool.HAND));
        assertTrue(session.visible(EditorTool.LIBRARY));
        assertFalse(session.visible(EditorTool.SELECT));
        assertFalse(session.visible(EditorTool.MATERIAL));
        assertFalse(session.visible(EditorTool.HISTORY));
        assertFalse(session.visible(EditorTool.CLIPBOARD));
        assertNull(session.analysis());
        assertNull(session.history(false));
        session.select(EditorTool.BUILD);
        session.step(false);
        session.confirm();
        assertEquals(EditorTool.HAND, session.tool());
        assertTrue(sent.isEmpty());
    }

    @Test
    void sameCategoryDoesNotGrantSiblingOperations() {
        var editor = editor("use,region.line,selection.pos,clipboard.copy");
        var session = new RemoteSession(editor);
        assertTrue(session.visible(EditorTool.SHAPE));
        assertFalse(editor.tools.allowed(Tool.WAND));
        assertFalse(editor.tools.allowed(Tool.FILTER));
        assertFalse(session.visible(EditorTool.BRUSH));
        session.select(EditorTool.BUILD);
        assertEquals(Tool.LINE, editor.tools.tool);
        assertFalse(editor.tools.canChoose(Tool.DRAW));
        session.select(EditorTool.CLIPBOARD);
        assertEquals(EditorTool.CLIPBOARD, session.tool());
        assertFalse(editor.palette.operationActive());
        assertFalse(session.canConfirm());
        session.confirm();
        assertTrue(sent.isEmpty());
        editor.copy();
        assertEquals(Op.COPY, sent.get(0).op());
        assertFalse(session.canSelect(EditorTool.SELECT));
    }

    @Test
    void materialGrantWithoutBoxPermissionCanPreviewButCannotChangeSelection() {
        var editor = editor("use,region.replace");
        editor.materialsReady = true;
        var session = new RemoteSession(editor);
        assertTrue(session.visible(EditorTool.MATERIAL));
        assertFalse(session.visible(EditorTool.SELECT));
        session.select(EditorTool.MATERIAL);
        editor.select(new Cell(1, 2, 3), new Cell(4, 5, 6), "box");
        assertTrue(sent.isEmpty());
        editor.fill(true);
        assertEquals("region.replace", sent.get(0).require("tool"));
        editor.receive(Message.of(Op.STATE, 3, 25, 2, Map.of(
                "snapshot", "true", "tool", "region.replace", "changes", "2", "grants", "use")));
        editor.palette.sync();
        assertFalse(session.visible(EditorTool.MATERIAL));
        assertFalse(session.canConfirm());
        session.confirm();
        assertEquals(1, sent.size());
        assertTrue(session.cancel());
        assertEquals(Op.CANCEL, sent.get(1).op());
    }

    @Test
    void strokePreviewAllowsOnlyCompatibleToolsAndLocalSteps() {
        var editor = editor("use,region.set,region.line,selection.pos");
        var session = new RemoteSession(editor);
        session.select(EditorTool.BRUSH);
        editor.preview = "PAINT";
        editor.steps = 2;
        editor.cursor = 1;
        assertFalse(session.canSelect(EditorTool.SELECT));
        assertFalse(session.canSelect(EditorTool.LIBRARY));
        assertTrue(session.canSelect(EditorTool.BUILD));
        session.select(EditorTool.BUILD);
        assertEquals(Tool.DRAW, editor.tools.tool);
        session.step(false);
        assertEquals(Op.STEP, sent.get(0).op());
        assertEquals("false", sent.get(0).require("redo"));
    }

    @Test
    void historyAndLibraryAreBoundToTheActiveSession() {
        var editor = editor("use,redo,selection.shift,analysis.distr");
        var session = new RemoteSession(editor);
        assertNull(session.history(false));
        assertNotNull(session.history(true));
        assertTrue(session.visible(EditorTool.SHIFT));
        assertNotNull(session.analysis());
        editor.library.visible = true;
        assertTrue(session.modalLibrary());
        assertTrue(session.cancel());
        assertFalse(editor.library.visible);
        assertTrue(sent.isEmpty());
        session.select(EditorTool.HISTORY);
        assertEquals(Op.HISTORY, sent.get(0).op());
        assertFalse(session.canSelect(EditorTool.HISTORY));
    }
}
