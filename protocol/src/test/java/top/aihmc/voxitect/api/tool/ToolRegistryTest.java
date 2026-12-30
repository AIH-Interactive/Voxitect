// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.protocol.Tool;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static top.aihmc.voxitect.api.tool.ToolSpec.*;

class ToolRegistryTest {
    @Test
    void extensionIdsAreIndependentOfBuiltinsAndRejectMissingRequirements() {
        var registry = new ToolRegistry();
        var box = new ToolSpec("notes:box", "标注盒", "标注", 10,
                Set.of(Mode.LOCAL), Set.of("notes"), Set.of(Capability.PREVIEW));
        var missing = new ToolSpec("extra:box", "测量盒", "测量", 20,
                Set.of(Mode.REMOTE), Set.of("absent"), Set.of());
        EditorExtension tool = context -> () -> Map.of("name", "south");
        registry.register(box, tool);
        registry.register(missing, tool);
        assertThrows(IllegalArgumentException.class, () -> registry.register(box, tool));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec("BOX", "盒", "标注", 0,
                Set.of(Mode.LOCAL), Set.of(), Set.of()));

        registry.freeze(Set.of("notes"));
        var local = new ToolContext(Mode.LOCAL, Set.of("use"));
        var remote = new ToolContext(Mode.REMOTE, Set.of("use"));
        assertEquals(Map.of("name", "south"), registry.require("notes:box", local).tool().select(local).submit());
        assertThrows(IllegalStateException.class, () -> registry.require("notes:box", remote));
        assertTrue(assertThrows(IllegalStateException.class,
                () -> registry.require("extra:box", remote)).getMessage().contains("absent"));
        assertThrows(IllegalArgumentException.class, () -> registry.require("other:box", local));
        assertThrows(IllegalArgumentException.class, () -> registry.require("BOX", local));
        assertThrows(IllegalStateException.class, () -> registry.register(missing, tool));
        assertSame(Tool.BOX, Tool.parse("BOX"));
        assertSame(Tool.DRAW, Tool.parse("DRAW"));
        assertThrows(IllegalArgumentException.class, () -> Tool.parse("notes:box"));
    }
}
