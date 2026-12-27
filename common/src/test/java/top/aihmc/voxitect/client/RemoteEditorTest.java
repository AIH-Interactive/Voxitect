// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class RemoteEditorTest {
    private static Message state(String grants) {
        return Message.of(Op.STATE, 2, 25, 1, Map.of("server", "Fabric", "engine", "WorldEdit",
                "world", "minecraft:overworld", "grants", grants, "a", "1,2,3", "b", "1,3,3", "volume", "2"));
    }

    @Test
    void unsolicitedUpdatesAreBoundToTheSessionAndDoNotCompleteEdits() {
        var initial = state("use,region.set,blueprint.list,schematic.list");
        var sent = new ArrayList<Message>();
        var editor = new RemoteEditor(initial, () -> true, sent::add, java.nio.file.Path.of("blueprints"));
        editor.materialsReady = true;
        editor.fill(false);
        editor.receive(Message.of(Op.STATE, 3, 25, 2, Map.of("tool", "region.set", "snapshot", "true",
                "changes", "1", "a", "1,2,3", "b", "1,3,3")));
        var points = Map.of("conflicts", "1", "markers", "AAAAAAAAAAAAAAAA");
        editor.update(Message.of(Op.STATUS, 0, 26, 2, points));
        editor.update(Message.of(Op.STATUS, 0, 25, 1, points));
        assertEquals(0, editor.conflicts.total());
        editor.update(Message.of(Op.STATUS, 0, 25, 2, points));
        assertEquals(1, editor.conflicts.total());
        editor.update(Message.of(Op.STATUS, 0, 25, 2, Map.of("library", "1", "maxCells", "72",
                "maxBytes", "4096", "engineLibrary", "true")));
        editor.tick();
        assertTrue(editor.library.canBrowse("engine"));
        assertEquals(72, editor.library.maxCells);
        assertTrue(editor.hasDraft());
        editor.cancel();
        editor.update(Message.of(Op.STATUS, 0, 25, 2, Map.of("conflicts", "0")));
        assertTrue(editor.busy);
        editor.receive(Message.of(Op.STATE, 4, 25, 3, Map.of("snapshot", "true")));
        editor.update(Message.of(Op.STATUS, 0, 25, 2, points));
        assertEquals(0, editor.conflicts.total());
        assertFalse(editor.hasDraft());
        assertEquals(2, sent.size());
    }

    @Test
    void unauthorizedShortcutsCannotRequestOperations() {
        var sent = new ArrayList<Message>();
        var editor = new RemoteEditor(state("use"), () -> true, sent::add, java.nio.file.Path.of("blueprints"));
        editor.history(false);
        editor.select(new Cell(1, 2, 3), new Cell(4, 5, 6), "box");
        assertFalse(editor.tools.allowed(top.aihmc.voxitect.protocol.Tool.EXPRESSION));
        assertFalse(editor.tools.allowed(top.aihmc.voxitect.protocol.Tool.FLUID));
        assertFalse(editor.timeline.available());
        editor.timeline.refresh();
        editor.analyze();
        editor.fill(false);
        editor.confirm();
        assertTrue(sent.isEmpty());
    }

    @Test
    void serverSourcesRequireACurrentSessionAndExplicitLibrarySupport() {
        var sent = new ArrayList<Message>();
        var online = new AtomicBoolean(true);
        var path = java.nio.file.Path.of("blueprints");
        var state = state("use,blueprint.list,blueprint.read,blueprint.save");
        var old = new RemoteEditor(state, online::get, sent::add, path);
        assertFalse(old.library.canBrowse("private"));
        var fields = new java.util.HashMap<>(state.fields());
        fields.put("library", "1");
        fields.put("libraryId", "session-A");
        var editor = new RemoteEditor(Message.of(Op.STATE, 2, 25, 1, fields), online::get, sent::add, path);
        var library = editor.library;
        assertTrue(library.canBrowse("private") && library.canBrowse("public"));
        assertFalse(library.canBrowse("engine"));
        library.open("public");
        assertEquals(Op.LIST, sent.get(0).op());
        assertFalse(library.canLoad() || library.canPublish() || library.canSave("both", true));
        assertTrue(library.canSave("server", true));
        online.set(false);
        assertFalse(library.canBrowse("public"));
        library.refresh(0);
        assertEquals(1, sent.size());
    }

    @Test
    void oldOrUnrelatedResponsesCannotAlterThePreview() {
        var sent = new ArrayList<Message>();
        var online = new AtomicBoolean(true);
        var editor = new RemoteEditor(state("use,region.set,undo"), online::get, sent::add, java.nio.file.Path.of("blueprints"));
        editor.materialsReady = true;
        editor.fill(false);
        assertEquals(Op.PREVIEW, sent.get(0).op());
        var preview = Map.of("snapshot", "true", "tool", "region.set", "changes", "2");
        editor.receive(Message.of(Op.STATE, 3, 26, 4, preview));
        editor.receive(Message.of(Op.STATE, 2, 25, 4, preview));
        assertTrue(editor.busy);
        assertFalse(editor.hasDraft());
        editor.receive(Message.of(Op.STATE, 3, 25, 2, preview));
        assertEquals(2, editor.changes);
        editor.history(false);
        assertEquals(1, sent.size());
        editor.confirm();
        editor.confirm();
        assertEquals(2, sent.size());
        assertEquals(2, sent.get(sent.size() - 1).revision());
        online.set(false);
        editor.receive(Message.of(Op.RESULT, 4, 25, 3, Map.of("snapshot", "true")));
        assertEquals(2, editor.revision);
    }
}
