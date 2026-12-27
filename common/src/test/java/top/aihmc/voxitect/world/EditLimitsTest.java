// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditLimitsTest {
    @Test
    void actorLimitAppliesToChangesAndZeroIsNotUnlimited() {
        assertDoesNotThrow(() -> Edits.checkLimit(4, 4));
        assertDoesNotThrow(() -> Edits.checkLimit(-1, Selections.MAX_CELLS));
        assertThrows(IllegalArgumentException.class, () -> Edits.checkLimit(0, 1));
        assertThrows(IllegalArgumentException.class, () -> Edits.checkLimit(-1, Selections.MAX_CELLS + 1));
        assertThrows(IllegalArgumentException.class, () -> Edits.checkLimit(3, 4));
    }

    @Test
    void replacementCannotSilentlyBecomeAFill() {
        assertThrows(IllegalArgumentException.class,
                () -> new Materials.Request(Materials.Mode.REPLACE, "", "stone", "", true));
        assertThrows(IllegalArgumentException.class,
                () -> new Materials.Request(Materials.Mode.FILL, "", "  ", "", false));
        var clear = new Materials.Request(Materials.Mode.CLEAR, "", "stone", "dirt", true);
        assertEquals("minecraft:air", clear.target());
        assertFalse(clear.preserve());
    }
}
