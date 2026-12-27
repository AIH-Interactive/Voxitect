// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class BlockCatalogTest {
    @Test
    void namespacedSearchAndStateLookup() {
        var item = new BlockCatalog.Entry("test_tiles:cedar_slab", "香柏木台阶", null);
        assertTrue(item.matches("TEST_tiles:cedar"));
        assertTrue(item.matches("香柏"));
        assertFalse(item.matches("minecraft:cedar"));
        assertEquals(item.id(), BlockCatalog.id("test_tiles:cedar_slab[type=top,waterlogged=false]"));
        assertEquals("minecraft:stone", BlockCatalog.id("stone"));
        assertNull(BlockCatalog.id("75%stone,25%dirt"));
    }

    @Test
    void nativeIconUsesTheWholeIndexedQuadAtTheCurrentScale() {
        var bytes = ByteBuffer.allocate(5 * 20).order(ByteOrder.nativeOrder());
        bytes.putFloat(20, 120).putFloat(24, 24);
        bytes.putFloat(40, 152).putFloat(44, 24);
        bytes.putFloat(60, 152).putFloat(64, 56);
        bytes.putFloat(80, 120).putFloat(84, 56);
        var mesh = new ImGuiMesh(bytes, new int[]{0, 1, 2, 0, 2, 3});
        assertEquals(new ImGuiMesh.Quad(60, 12, 16, 16), mesh.quad(0, 1, 2));
    }
}
