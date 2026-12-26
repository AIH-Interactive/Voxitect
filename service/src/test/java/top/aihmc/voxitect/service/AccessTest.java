package top.aihmc.voxitect.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AccessTest {
    @Test
    void exclusivePermissionsDoNotGrantEditRights() {
        var admin = Access.grants(ignored -> false, ignored -> true);
        assertEquals(Set.of("use", "admin"), admin);
        assertTrue(Access.grants(ignored -> true, ignored -> false).isEmpty());
    }

    @Test
    void defaultsRespectWorldEditAndPrivateLibraryRights() {
        var we = Set.of("worldedit.region.set", "worldedit.history.undo.self",
                "worldedit.schematic.list", "worldedit.clipboard.save", "worldedit.schematic.load");
        var grants = Access.grants(we::contains, Access.PUBLIC::contains);
        assertEquals(Set.of("use", "region.set", "undo", "blueprint.list", "blueprint.read", "blueprint.save"), grants);
        assertFalse(grants.contains("region.replace"));
        assertFalse(grants.contains("blueprint.publish"));
        assertFalse(grants.contains("brush.expression"));
    }

    @Test
    void losingEitherGrantRemovesTheCombinedTool() {
        assertTrue(Access.grants(ignored -> true, ignored -> true).contains("history.reverse"));
        assertFalse(Access.grants(ignored -> true, node -> !node.equals("history.reverse")).contains("history.reverse"));
        assertFalse(Access.grants(node -> !node.equals("worldedit.region.set"), ignored -> true).contains("history.reverse"));
    }
}
