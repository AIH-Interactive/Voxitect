// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import top.aihmc.voxitect.protocol.Cell;

/** Client render range. A section build retains one immutable snapshot, including neighbour reads. */
public record FloorSlice(int low, int high) {
    private static volatile FloorSlice current;

    public static FloorSlice current() {
        return current;
    }

    public static boolean visible(int y) {
        FloorSlice range = current;
        return range == null || range.contains(y);
    }

    public boolean contains(int y) {
        return low <= y && y <= high;
    }

    public boolean intersects(double minY, double maxY) {
        return maxY > low && minY < high + 1.0;
    }

    static AABB clip(AABB box) {
        var range = current;
        if (range == null) return box;
        if (!range.intersects(box.minY, box.maxY)) return null;
        return new AABB(box.minX, Math.max(box.minY, range.low), box.minZ,
                box.maxX, Math.min(box.maxY, range.high + 1.0), box.maxZ);
    }

    static boolean outside(Cell.Bounds box) {
        var range = current;
        return range != null && box != null && (!range.contains(box.min().y()) || !range.contains(box.max().y()));
    }

    private static boolean changed(FloorSlice before, FloorSlice after, int bottom) {
        // Neighbour layers matter too. An unchanged solid floor may now have an exposed top face.
        int start = bottom - 1;
        int end = bottom + 16;
        return (before == null ? start : Math.max(start, before.low)) != (after == null ? start : Math.max(start, after.low))
                || (before == null ? end : Math.min(end, before.high)) != (after == null ? end : Math.min(end, after.high));
    }

    static void install(FloorSlice range) {
        FloorSlice previous = current;
        if (Objects.equals(previous, range)) return;
        current = range;
        var client = Minecraft.getInstance();
        if (client.level == null) return;
        var camera = client.gameRenderer.getMainCamera().getPosition();
        int cx = (int) Math.floor(camera.x) >> 4;
        int cz = (int) Math.floor(camera.z) >> 4;
        int radius = client.options.getEffectiveRenderDistance() + 1;
        int first = client.level.getMinBuildHeight() >> 4;
        int last = (client.level.getMaxBuildHeight() - 1) >> 4;
        for (int y = first; y <= last; y++) {
            if (!changed(previous, range, y << 4)) continue;
            for (int x = cx - radius; x <= cx + radius; x++) {
                for (int z = cz - radius; z <= cz + radius; z++) {
                    client.levelRenderer.setSectionDirty(x, y, z);
                }
            }
        }
    }
}
