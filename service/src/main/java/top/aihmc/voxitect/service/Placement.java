// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.AffineTransform;

/** Integer voxel transform about a clipboard anchor. Mirror in local axes, then rotate clockwise. */
public record Placement(BlockVector3 target, int turns, boolean mirrorX, boolean mirrorZ) {
    public Placement {
        Box.checkCoordinates(target);
        turns = Math.floorMod(turns, 4);
    }

    public AffineTransform transform() {
        return new AffineTransform().rotateY(-90.0 * turns).scale(mirrorX ? -1 : 1, 1, mirrorZ ? -1 : 1);
    }

    public BlockVector3 project(BlockVector3 point, BlockVector3 origin) {
        return target.add(transform().apply(point.subtract(origin).toVector3()).toBlockPoint());
    }

    public Box project(Box bounds, BlockVector3 origin) {
        return new Box(project(bounds.first(), origin), project(bounds.second(), origin));
    }
}
