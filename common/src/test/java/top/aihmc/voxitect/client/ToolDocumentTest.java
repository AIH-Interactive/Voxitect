// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.api.tool.*;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.ToolData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ToolDocumentTest {
    @Test
    void submissionWaitsForMatchingAcknowledgementAndDoesNotResendOnConflict() {
        var out = new ArrayList<Message>();
        var context = new ToolContext(ToolSpec.Mode.LOCAL, Set.of("use"));
        var spec = new ToolSpec("demo:notes", "标注", "区域", 0, Set.of(ToolSpec.Mode.LOCAL),
                Set.of(), Set.of(ToolSpec.Capability.LAYERS));
        var entry = new ToolRegistry.Entry(spec, ctx -> () -> Map.of("name", "车站"), "");
        var source = new SelectionSnapshot("minecraft:overworld", 3, SelectionSnapshot.Kind.CUBOID,
                List.of(new Point(4, 7, 1), new Point(-5, 9, -2)), List.of(), 0, 0);
        var doc = new ToolDocument(entry, entry.tool().select(context), source, out::add);
        doc.request("save", "gate", source);
        doc.request("save", "gate", source);
        assertEquals(1, out.size());
        var sent = out.get(0);
        assertEquals("box:-5,7,-2;4,9,1", sent.require("selection"));
        assertEquals("车站", ToolData.read(sent.fields()).properties().get("name"));
        assertFalse(doc.confirmed);
        doc.receive(Message.of(Message.Op.ERROR, sent.request(), 0, 0, Map.of("status", "修订冲突")));
        assertFalse(doc.pending());
        assertEquals("修订冲突", doc.status);
        assertEquals(1, out.size());
        doc.request("save", "gate", new SelectionSnapshot(source.dimension(), 4, source.kind(), source.corners(),
                source.controls(), 0, 0));
        assertTrue(doc.status.contains("修订"));
        assertEquals(1, out.size());
    }
}
