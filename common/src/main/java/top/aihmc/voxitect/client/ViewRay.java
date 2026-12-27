// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGuiIO;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction.Plane;

/** A ray starts on the camera plane, not necessarily at its centre. */
record ViewRay(Vec3 origin, Vec3 direction) {
    record Hit(Cell block, Cell face, Vec3 position, boolean planar) {}

    static Matrix4f matrix(Minecraft client) {
        var camera = client.gameRenderer.getMainCamera();
        return camera.getViewRotationProjectionMatrix(new Matrix4f());
    }

    static Vec3 eye(Minecraft client) {
        return client.gameRenderer.getMainCamera().position();
    }

    static ViewRay at(Minecraft client, ImGuiIO io, float x, float y) {
        return from(matrix(client), eye(client), x, y, io.getDisplaySizeX(), io.getDisplaySizeY());
    }

    static ViewRay from(Matrix4f matrix, Vec3 eye, float x, float y, float width, float height) {
        float u = 2 * x / Math.max(width, 1) - 1;
        float v = 1 - 2 * y / Math.max(height, 1);
        if (matrix.m33() == 1) {
            // The first two rows are scaled camera basis vectors. No large world coordinate
            // ever enters a float matrix, and reversed depth cannot flip the pick direction.
            var right = new Vec3(matrix.m00(), matrix.m10(), matrix.m20());
            var up = new Vec3(matrix.m01(), matrix.m11(), matrix.m21());
            Vec3 offset = right.scale((u - matrix.m30()) / right.lengthSqr())
                    .add(up.scale((v - matrix.m31()) / up.lengthSqr()));
            return new ViewRay(eye.add(offset), up.cross(right).normalize());
        }
        var ndc = new Vector3f(u, v, 0.5f);
        return new ViewRay(eye, new Vec3(new Matrix4f(matrix).invert().transformProject(ndc).normalize()));
    }

    private static double component(Vec3 p, Plane plane) {
        return plane == Plane.X ? p.x : plane == Plane.Y ? p.y : p.z;
    }

    Vec3 intersect(Plane plane, int layer) {
        double rate = component(direction, plane);
        if (Math.abs(rate) < 1.0e-6) return null;
        double t = (layer + 0.5 - component(origin, plane)) / rate;
        return t >= 0.05 && t <= 256 ? origin.add(direction.scale(t)) : null;
    }

    Hit pick(Minecraft client, Drafting design, boolean real) {
        design.planar = false;
        design.miss = "";
        Hit hit;
        if (design.locked && !real) {
            var point = intersect(design.plane, design.layer);
            if (point == null) return design.reject("工作面平行、位于背后或超过 256 格");
            var cell = Drafting.cell(point);
            if (cell == null) return design.reject("工作面超出世界坐标范围");
            hit = new Hit(cell, design.normal(), point, true);
        } else {
            hit = terrain(client, design.slice);
            if (hit == null) return null;
        }

        var p = hit.block;
        if (!FloorSlice.visible(p.y())) return design.reject("落点在切片之外");
        if (p.y() < client.level.getMinY() || p.y() > client.level.getMaxY()) {
            return design.reject("超出世界高度");
        }
        if (!client.level.getChunkSource().hasChunk(p.x() >> 4, p.z() >> 4)) {
            return design.reject("区块未加载");
        }
        design.planar = hit.planar;
        design.focus = hit.position;
        return hit;
    }

    private Hit terrain(Minecraft client, FloorSlice slice) {
        double start = 0, end = 256;
        if (slice != null) {
            if (Math.abs(direction.y) < 1.0e-8) {
                if (!slice.contains((int) Math.floor(origin.y))) return null;
            } else {
                double a = (slice.low() - origin.y) / direction.y;
                double b = (slice.high() + 1.0 - origin.y) / direction.y;
                start = Math.max(start, Math.min(a, b) + 1.0e-5);
                end = Math.min(end, Math.max(a, b) - 1.0e-5);
                if (start >= end) return null;
            }
        }
        var contact = client.level.clip(new ClipContext(origin.add(direction.scale(start)),
                origin.add(direction.scale(end)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player));
        if (contact.getType() != HitResult.Type.BLOCK) return null;
        var p = contact.getBlockPos();
        var face = contact.getDirection();
        return new Hit(new Cell(p.getX(), p.getY(), p.getZ()),
                new Cell(face.getStepX(), face.getStepY(), face.getStepZ()), contact.getLocation(), false);
    }
}
