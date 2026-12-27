// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.bridge;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BackendTest {
    @Test
    void onlyAcceptRealEngineNames() {
        assertTrue(Backend.isEngine("WorldEdit"));
        assertTrue(Backend.isEngine("FastAsyncWorldEdit"));
        assertFalse(Backend.isEngine("WorldEditCUI"));
        assertFalse(Backend.isEngine("WorldEditPlugin"));
    }

    @Test
    void failsClosedOnMissingOrConflictingProviders() {
        assertThrows(IllegalStateException.class, () -> Backend.single(List.of()));
        assertThrows(IllegalStateException.class,
                () -> Backend.single(List.of("FastAsyncWorldEdit", "WorldEdit")));
        assertEquals("WorldEdit", Backend.single(List.of("WorldEdit")));
        assertEquals("FastAsyncWorldEdit", Backend.single(List.of("FastAsyncWorldEdit")));
    }
}
