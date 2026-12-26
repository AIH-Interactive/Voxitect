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
    void unauthorizedShortcutsCannotRequestOperations() {
        var sent = new ArrayList<Message>();
        var editor = new RemoteEditor(state("use"), () -> true, sent::add);
        editor.history(false);
        editor.select(new Cell(1, 2, 3), new Cell(4, 5, 6), "box");
        editor.analyze();
        editor.fill(false);
        editor.confirm();
        assertTrue(sent.isEmpty());
    }

    @Test
    void oldOrUnrelatedResponsesCannotAlterThePreview() {
        var sent = new ArrayList<Message>();
        var online = new AtomicBoolean(true);
        var editor = new RemoteEditor(state("use,region.set,undo"), online::get, sent::add);
        editor.materialsReady = true;
        editor.fill(false);
        assertEquals(Op.PREVIEW, sent.getFirst().op());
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
        assertEquals(2, sent.getLast().revision());
        online.set(false);
        editor.receive(Message.of(Op.RESULT, 4, 25, 3, Map.of("snapshot", "true")));
        assertEquals(2, editor.revision);
    }
}
