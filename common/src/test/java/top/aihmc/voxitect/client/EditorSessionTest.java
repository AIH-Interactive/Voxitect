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

    private RemoteEditor extended(String grants) {
        var state = Message.of(Op.STATE, 2, 25, 1, Map.of(
                "server", "Paper", "engine", "FastAsyncWorldEdit", "world", "overworld", "grants", grants,
                "a", "1,2,3", "b", "2,3,4", "volume", "8", Tool.FEATURE, "1"));
        return new RemoteEditor(state, () -> true, sent::add, Path.of("blueprints"));
    }

    @Test
    void switchingToolsWaitsForShelfAndKeepsRejectedPreview() {
        var editor = extended("use,region.set,selection.pos");
        editor.tools.choose(Tool.ROAD);
        editor.tools.points.add(new Cell(1, 3, 5));
        editor.tools.points.add(new Cell(2, 3, 5));
        editor.tools.selectPoint(1);
        assertEquals(1, editor.tools.activePoint());
        editor.preview = "ROAD";
        editor.changes = 24;
        assertEquals(-1, editor.tools.activePoint());
        editor.palette.select(EditorTool.SELECT);
        assertEquals("save", sent.get(0).require("shelf"));
        editor.receive(Message.of(Op.ERROR, 3, 25, 1, Map.of("status", "full")));
        assertEquals(EditorTool.PATH, editor.palette.selected());
        assertTrue(editor.hasDraft());
        assertEquals(2, editor.tools.points.size());
        editor.palette.select(EditorTool.SELECT);
        editor.receive(Message.of(Op.STATE, 4, 25, 2, Map.of("snapshot", "true", "shelf", "1:ROAD:24")));
        assertEquals(EditorTool.SELECT, editor.palette.selected());
        assertEquals("1:ROAD:24", editor.shelf);
        assertTrue(editor.tools.points.isEmpty());
    }

    @Test
    void extendedPaletteNeedsBothCapabilityAndIndividualPermissions() {
        assertFalse(editor("use,region.set").tools.allowed(Tool.BALL));
        var editor = extended("use,region.set,clipboard.copy,region.faces");
        assertTrue(editor.tools.allowed(Tool.BALL));
        assertTrue(editor.tools.allowed(Tool.FACES));
        assertFalse(editor.tools.allowed(Tool.BIOME));
        assertFalse(editor.tools.allowed(Tool.CLONE));
        assertFalse(editor.tools.allowed(Tool.TWIST));
        assertTrue(editor.palette.visible(EditorTool.DRAFTS));
        assertTrue(editor.palette.visible(EditorTool.NOTE));
        assertTrue(editor.palette.visible(EditorTool.RULER));
        assertTrue(editor.palette.visible(EditorTool.INSPECT));
        for (var tool : Tool.values()) assertNotNull(RemotePalette.category(tool));
    }

    @Test
    void roadAndBrushSendTheirOwnParametersWithoutLocalEngine() {
        var editor = extended("use,region.set");
        editor.tools.choose(Tool.ROAD);
        editor.tools.settings.set("stripe", "minecraft:gold_block");
        editor.tools.radius = 7;
        editor.tools.points.add(new Cell(1, 3, 5));
        editor.tools.points.add(new Cell(3, 3, 5));
        editor.tools.submit();
        var road = Message.decode(sent.get(0).encode());
        assertEquals(Op.PREVIEW, road.op());
        assertEquals("true", road.require(Tool.FEATURE));
        assertEquals("7", road.require("radius"));
        assertEquals("minecraft:gold_block", road.require("stripe"));
        editor.receive(Message.of(Op.ERROR, road.request(), 25, 1, Map.of("status", "rejected")));
        editor.tools.choose(Tool.GRADIENT);
        editor.tools.seed = 123;
        editor.tools.points.add(new Cell(1, 3, 5));
        editor.tools.points.add(new Cell(3, 3, 5));
        editor.tools.submit();
        assertEquals("123", sent.get(1).require("seed"));
        assertFalse(sent.get(1).fields().containsKey("stripe"));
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
