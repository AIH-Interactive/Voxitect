// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.jnbt.CompoundTag;
import com.sk89q.jnbt.IntTag;
import com.sk89q.jnbt.ListTag;
import com.sk89q.jnbt.Tag;
import com.sk89q.worldedit.world.block.BaseBlock;

import java.util.Objects;

/** WE 7.2's JNBT tags have identity equality. Compare the complete payload, independent of key order. */
public final class BlockValues {
    private BlockValues() {}

    public static BaseBlock payload(BaseBlock block) {
        var tag = block.getNbtData();
        if (tag != null) {
            var data = tag.getValue();
            // Sponge stores absolute source coordinates. Position is already part of the change key.
            if (data.get("x") instanceof IntTag && data.get("y") instanceof IntTag && data.get("z") instanceof IntTag) {
                return block.toBaseBlock(tag.createBuilder().remove("x").remove("y").remove("z").build());
            }
        }
        return block;
    }

    public static boolean same(BaseBlock left, BaseBlock right) {
        return left == right || left.toImmutableState().equals(right.toImmutableState())
                && sameTag(payload(left).getNbtData(), payload(right).getNbtData());
    }

    static boolean sameTag(Tag left, Tag right) {
        if (left == right) return true;
        if (left == null || right == null || left.getClass() != right.getClass()) return false;
        if (left instanceof CompoundTag compound && right instanceof CompoundTag other) {
            var entries = compound.getValue();
            var values = other.getValue();
            if (entries.size() != values.size()) return false;
            for (var entry : entries.entrySet()) {
                if (!sameTag(entry.getValue(), values.get(entry.getKey()))) return false;
            }
            return true;
        }
        if (left instanceof ListTag list && right instanceof ListTag other) {
            var items = list.getValue();
            var values = other.getValue();
            if (list.getType() != other.getType() || items.size() != values.size()) return false;
            for (int i = 0; i < items.size(); i++) {
                if (!sameTag(items.get(i), values.get(i))) return false;
            }
            return true;
        }
        return Objects.deepEquals(left.getValue(), right.getValue());
    }
}
