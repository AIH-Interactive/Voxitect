// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AccessTest {
    @Test
    void exclusivePermissionsDoNotGrantEditRights() {
        var admin = Access.grants(ignored -> false, ignored -> true);
        assertTrue(admin.containsAll(Access.PUBLIC));
        assertTrue(admin.contains("admin"));
        assertFalse(admin.contains("region.set"));
        assertFalse(admin.contains("schematic.save"));
        assertFalse(admin.contains("brush.expression"));
        assertTrue(Access.grants(ignored -> true, ignored -> false).isEmpty());
    }

    @Test
    void defaultsRespectWorldEditAndPrivateLibraryRights() {
        var we = Set.of("worldedit.region.set", "worldedit.history.undo.self",
                "worldedit.schematic.list", "worldedit.clipboard.save", "worldedit.schematic.load");
        var grants = Access.grants(we::contains, Access.PUBLIC::contains);
        assertTrue(grants.containsAll(Access.PUBLIC));
        assertTrue(grants.containsAll(Set.of("region.set", "undo", "schematic.list", "schematic.load", "schematic.save")));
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
