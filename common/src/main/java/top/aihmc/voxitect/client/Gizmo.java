// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.PathCurve;

/** Adapts singleplayer WorldEdit selections and path frames to the shared projection. */
final class Gizmo extends GizmoProjection {
    private Gizmo() {}

    static Point projectPoint(Matrix4f matrix, Vec3 camera, float width, float height, BlockVector3 point) {
        if (!FloorSlice.visible(point.y())) return null;
        var clip = matrix.transform(new Vector4f((float) (point.x() + 0.5 - camera.x),
                (float) (point.y() + 0.5 - camera.y), (float) (point.z() + 0.5 - camera.z), 1));
        return outside(matrix, clip) ? null
                : new Point((1 + clip.x / clip.w) * width / 2, (1 - clip.y / clip.w) * height / 2);
    }

    static Layout project(Matrix4f matrix, Vec3 camera, float width, float height, Vec3 pivot, Box box, boolean turn) {
        return project(matrix, camera, width, height, pivot, box, turn, null);
    }

    static Layout project(Matrix4f matrix, Vec3 camera, float width, float height, Vec3 pivot, Box box, boolean turn,
                          PathCurve.Frame local) {
        var size = box == null ? null : box.size();
        Vec3 dimensions = size == null ? null : new Vec3(size.x(), size.y(), size.z());
        return layout(matrix, camera, width, height, pivot, dimensions, turn, local == null ? null : axis -> {
            var u = local.axis(axis);
            return new Vec3(u.x(), u.y(), u.z());
        });
    }

    static BlockVector3 vector(int axis, int amount) {
        return BlockVector3.at(axis == 0 ? amount : 0, axis == 1 ? amount : 0, axis == 2 ? amount : 0);
    }

    static Box resize(Box box, Part part, int amount) {
        int i = part.axis;
        var size = box.size();
        int n = i == 0 ? size.x() : i == 1 ? size.y() : size.z();
        int applied = part.side < 0 ? Math.min(n - 1, amount) : Math.max(1 - n, amount);
        var first = box.first();
        var second = box.second();
        boolean firstLow = i == 0 ? first.x() <= second.x() : i == 1 ? first.y() <= second.y() : first.z() <= second.z();
        var offset = vector(i, applied);
        return firstLow == (part.side < 0) ? new Box(first.add(offset), second) : new Box(first, second.add(offset));
    }
}
