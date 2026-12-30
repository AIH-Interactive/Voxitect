// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.vxnotes;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.api.tool.*;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AnnotationBoxTest {
    @Test
    void editingAndValidationNeedOnlyTheSdk() {
        var registry = new ToolRegistry();
        AnnotationBox.register(registry);
        registry.freeze(Set.of("vxnotes"));
        var context = new ToolContext(ToolSpec.Mode.REMOTE, Set.of("use", "selection.pos"));
        var tool = registry.require("vxnotes:box", context).tool();
        var draft = tool.select(context);
        assertThrows(IllegalArgumentException.class, draft::submit);
        var a = new Point(-9, 70, 6);
        var b = new Point(2, 74, 7);
        draft.selection(new SelectionSnapshot("minecraft:overworld", 7, SelectionSnapshot.Kind.CUBOID,
                List.of(a, b), List.of(), 0, 0));
        draft.input("label", "西门");
        var plain = new ToolObject(draft.points(), draft.submit());
        assertTrue(tool.validate(context, Optional.empty(), plain).isEmpty());
        draft.input("marker", "1");
        draft.moveHandle(1, new Point(3, 75, 8));
        var marked = new ToolObject(draft.points(), draft.submit());
        assertEquals(List.of(new ToolObject.BlockEdit(a, "minecraft:air", "minecraft:gold_block")),
                tool.validate(context, Optional.of(plain), marked));
        assertEquals("西门", marked.properties().get("label"));
        assertEquals(b, plain.points().get(1));
        draft.load(Optional.of(plain));
        assertEquals(plain.points(), draft.points());
        assertEquals("0", draft.submit().get("marker"));
        assertThrows(IllegalArgumentException.class, () -> tool.validate(context, Optional.empty(),
                new ToolObject(List.of(a), marked.properties())));
    }
}
