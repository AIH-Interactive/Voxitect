// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.jnbt.CompoundTag;
import com.sk89q.jnbt.IntTag;
import com.sk89q.jnbt.ListTag;
import com.sk89q.jnbt.LongArrayTag;
import com.sk89q.jnbt.StringTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockValuesTest {
    private static CompoundTag inventory(int x, long value) {
        var item = new CompoundTag(Map.of("x", new IntTag(x), "data", new LongArrayTag(new long[]{value, 11})));
        return new CompoundTag(Map.of("Items", new ListTag(CompoundTag.class, List.of(item))));
    }

    @Test
    void comparesContentAcrossIndependentWorldReads() {
        assertTrue(BlockValues.sameTag(inventory(-4, 7), inventory(-4, 7)));
        assertFalse(BlockValues.sameTag(inventory(-4, 7), inventory(-4, 8)));
        assertFalse(BlockValues.sameTag(inventory(-4, 7), inventory(-3, 7)));
        assertFalse(BlockValues.sameTag(inventory(-4, 7), null));
    }

    @Test
    void preservesTagTypesEvenInEmptyLists() {
        assertFalse(BlockValues.sameTag(new ListTag(IntTag.class, List.of()), new ListTag(StringTag.class, List.of())));
        assertFalse(BlockValues.sameTag(new IntTag(7), new StringTag("7")));
    }
}
