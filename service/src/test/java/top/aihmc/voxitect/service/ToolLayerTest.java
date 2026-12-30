// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;
import top.aihmc.voxitect.api.tool.ToolObject;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.ToolData;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ToolLayerTest {
    @Test
    void revisionsSurviveUndoAndCompetingWritesCannotClobberTheLayer(@TempDir Path root) throws Exception {
        var layer = new ToolLayer(root, "minecraft:overworld", "demo:box", "south");
        var data = new ToolObject(List.of(new Point(-3, 2, 7)), Map.of("name", "南门"));
        var empty = layer.read();
        assertEquals(0, empty.revision());
        var change = layer.plan(0, data);
        var saved = layer.publish(change);
        assertEquals(1, saved.revision());
        assertEquals(data, layer.read().value());
        assertThrows(IllegalStateException.class, () -> layer.plan(0, data));
        assertThrows(IllegalStateException.class, () -> layer.publish(change));
        var undo = layer.inverse(change);
        assertNull(layer.publish(undo).value());
        assertEquals(2, layer.read().revision());
        var redo = layer.inverse(undo);
        assertEquals(data, layer.publish(redo).value());
        assertEquals(3, layer.read().revision());
        assertTrue(Files.readString(layer.export(3)).contains("南门"));
        assertNull(new ToolLayer(root, "minecraft:the_nether", "demo:box", "south").read().value());
        assertNull(new ToolLayer(root, "minecraft:overworld", "other:box", "south").read().value());
        var edit = new ToolObject(data.points(), Map.of("name", "北门"));
        layer.publish(layer.plan(3, edit));
        assertThrows(IllegalStateException.class, () -> layer.inverse(redo));
        assertEquals(edit, layer.read().value());
        assertThrows(IllegalArgumentException.class, () -> new ToolLayer(root, "world", "demo:box", "../x"));
    }

    @Test
    void onlyServerGrantedWritesAndBoundedToolFieldsAreAccepted() {
        assertThrows(IllegalStateException.class, () -> ToolLayer.authorize(Set.of("use"), "save", false));
        assertThrows(IllegalStateException.class, () -> ToolLayer.authorize(Set.of("use", "selection.pos"), "save", true));
        assertThrows(IllegalStateException.class, () -> ToolLayer.authorize(Set.of("use", "selection.pos"), "undo", false));
        ToolLayer.authorize(Set.of("use", "selection.pos", "undo", "region.set"), "undo", true);
        var value = new ToolObject(List.of(new Point(-1, 65, 2)), Map.of("label", "测试", "mode", "plain"));
        var fields = new HashMap<String, String>();
        ToolData.write(fields, value);
        var packet = Message.of(Message.Op.TOOL, 4, 5, 6, fields);
        assertEquals(value, ToolData.read(Message.decode(packet.encode()).fields()));
        assertThrows(IllegalArgumentException.class, () -> new ToolObject(List.of(), Map.of("name", "x".repeat(513))));
        assertThrows(IllegalArgumentException.class, () -> new ToolObject(List.of(), Map.of("a/b", "bad")));
    }
}
