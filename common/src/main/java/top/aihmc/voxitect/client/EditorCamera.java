// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.util.Mth;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import top.aihmc.voxitect.protocol.Cell;

/** A temporary camera pose. The player and the saved game options are never modified. */
public final class EditorCamera {
    private static final double MAX_DISTANCE = 240;
    public record Pose(Vec3 eye, float yaw, float pitch) {}

    final WorldGuides guides = new WorldGuides();
    private Vec3 playerEye;
    private Pose current;
    private boolean detached;
    final Drafting design = new Drafting();
    private Vec3 pivot;
    private Pose freePose;
    private boolean freeProjection;
    private double freeSpan;
    private boolean preset;
    boolean orthographic;
    boolean orbit;
    double span = 32;
    double aspect = 16.0 / 9;
    float verticalFov = 70;
    private boolean refresh = true;

    public static EditorCamera active() {
        var client = Minecraft.getInstance();
        return client.screen instanceof EditorView view ? view.camera() : null;
    }

    public static boolean useFullView() {
        var camera = active();
        return camera != null && (camera.orthographic || camera.design.slice != null);
    }

    public boolean orthographic() {
        return orthographic;
    }

    public boolean takeRefresh() {
        boolean result = refresh;
        refresh = false;
        return result;
    }

    void slice(FloorSlice range) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (range != null && (range.low() < level.getMinBuildHeight()
                || range.high() >= level.getMaxBuildHeight())) {
            design.message = "切片超出可建造高度";
            return;
        }
        design.message = "";
        design.slice = range;
        FloorSlice.install(range);
        refresh();
    }

    void refresh() {
        refresh = true;
    }

    public void viewport(int width, int height, float fov) {
        double ratio = (double) Math.max(1, width) / Math.max(1, height);
        if (aspect != ratio) refresh = true;
        aspect = ratio;
        verticalFov = Math.max(1, Math.min(170, fov));
    }

    public Matrix4f projection(boolean culling, boolean zeroToOne, boolean reverse, float far) {
        float halfWidth = (float) (span * aspect * 0.5);
        float halfHeight = (float) (span * 0.5);
        float near = 0.05f;
        if (culling) {
            // A parallel frustum never widens when moved backwards. Include the full 8-block
            // camera cube up front, even at oblique angles, without changing the visible scale.
            halfWidth = Math.max(16, halfWidth + 1);
            halfHeight = Math.max(16, halfHeight + 1);
            near = -16;
        }
        return new Matrix4f().setOrtho(-halfWidth, halfWidth, -halfHeight, halfHeight,
                reverse ? far : near, reverse ? near : far, zeroToOne);
    }

    Pose current() {
        return current;
    }

    static Vec3 forward(float yaw, float pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        return new Vec3(-Math.sin(a) * Math.cos(b), -Math.sin(b), Math.cos(a) * Math.cos(b));
    }

    static Vec3 center(Cell.Bounds box) {
        return new Vec3(box.min().x() + box.width() * 0.5, box.min().y() + box.height() * 0.5,
                box.min().z() + box.length() * 0.5);
    }

    private Vec3 target(Cell.Bounds box) {
        if (box != null) return center(box);
        if (!design.points.isEmpty()) return center(design.bounds());
        if (pivot != null) return pivot;
        if (design.focus != null) return design.focus;
        return current.eye.add(forward(current.yaw, current.pitch).scale(12));
    }

    void projection(boolean ortho, Cell.Bounds box) {
        if (current == null || orthographic == ortho) return;
        var center = target(box);
        var forward = forward(current.yaw, current.pitch);
        double distance = Math.max(1, center.subtract(current.eye).dot(forward));
        double factor = 2 * Math.tan(Math.toRadians(verticalFov) * 0.5);
        orthographic = ortho;
        if (ortho) {
            span = Math.max(1, Math.min(512, distance * factor));
            move(current.eye, current.yaw, current.pitch);
        } else {
            move(current.eye.add(forward.scale(distance - span / factor)), current.yaw, current.pitch);
        }
        refresh = true;
    }

    void focus(Cell.Bounds box) {
        if (current != null) orient(current.yaw, current.pitch, box, false);
    }

    void orient(float yaw, float pitch, Cell.Bounds box, boolean fixed) {
        if (current == null) return;
        if (fixed && !preset) {
            freePose = current;
            freeProjection = orthographic;
            freeSpan = span;
            preset = true;
        }
        pivot = target(box);
        var direction = forward(yaw, pitch);
        double angle = Math.toRadians(yaw);
        var right = new Vec3(-Math.cos(angle), 0, -Math.sin(angle));
        var up = right.cross(direction);
        double distance = Math.max(12, current.eye.distanceTo(pivot));
        if (box != null) {
            double extent = 0;
            double depth = 0;
            for (int i = 0; i < 8; i++) {
                var corner = new Vec3((i % 2 - 0.5) * box.width(), ((i >> 1 & 1) - 0.5) * box.height(),
                        ((i >> 2 & 1) - 0.5) * box.length());
                extent = Math.max(extent, Math.max(Math.abs(corner.dot(right)) / aspect, Math.abs(corner.dot(up))));
                depth = Math.max(depth, Math.abs(corner.dot(direction)));
            }
            span = Math.max(6, Math.min(512, extent * 2.9));
            distance = Math.max(8, depth + (orthographic ? 12 : extent * 1.45 / Math.tan(Math.toRadians(verticalFov) / 2)));
        } else if (design.locked) {
            pivot = design.onLayer(pivot);
        }
        move(pivot.subtract(direction.scale(Math.min(230, distance))), yaw, pitch);
    }

    void restoreFree() {
        if (freePose != null) {
            move(freePose.eye, freePose.yaw, freePose.pitch);
            span = freeSpan;
            orthographic = freeProjection;
        }
        preset = false;
        freePose = null;
        orbit = false;
        pivot = null;
    }

    void orbitAround(Cell.Bounds box) {
        if (current == null) return;
        pivot = target(box);
        orbit = true;
        orient(current.yaw, current.pitch, box, false);
    }

    public Pose pose(Vec3 eye, float yaw, float pitch) {
        playerEye = eye;
        if (!detached) {
            current = new Pose(eye, yaw, pitch);
        }
        return current;
    }

    void reset() {
        detached = false;
        pivot = null;
        freePose = null;
        preset = orbit = orthographic = false;
        refresh = true;
    }

    private void move(Vec3 eye, float yaw, float pitch) {
        Vec3 delta = eye.subtract(playerEye);
        if (delta.length() > MAX_DISTANCE) {
            eye = playerEye.add(delta.normalize().scale(MAX_DISTANCE));
        }
        if (eye.distanceToSqr(playerEye) > (MAX_DISTANCE - 0.001) * (MAX_DISTANCE - 0.001)) {
            design.message = "相机已达玩家 240 格范围，目标可能仅部分可见";
        }
        current = new Pose(eye, yaw, pitch);
        refresh = true;
        detached = true;
    }

    void zoom(Vec3 hit, double steps) {
        if (orthographic) {
            double previous = span;
            span = Math.max(1, Math.min(512, span * Math.pow(1.23, -Math.max(-12, Math.min(12, steps)))));
            Vec3 forward = forward(current.yaw, current.pitch);
            Vec3 offset = hit.subtract(current.eye);
            pan(offset.subtract(forward.scale(offset.dot(forward))).scale(1 - span / previous));
            return;
        }
        Vec3 offset = current.eye.subtract(hit);
        double distance = offset.length();
        if (distance < 1.0e-5) {
            return;
        }
        double scale = Math.pow(1.23, -Mth.clamp(steps, -12, 12));
        double next = Math.max(0.22, distance * scale);
        move(hit.add(offset.scale(next / distance)), current.yaw, current.pitch);
    }

    void pan(Vec3 offset) {
        if (pivot != null) pivot = pivot.add(offset);
        move(current.eye.add(offset), current.yaw, current.pitch);
    }

    void look(float dx, float dy) {
        if (orbit && pivot != null) {
            float pitch = Math.max(-90, Math.min(90, current.pitch + dy * 0.15f));
            float yaw = current.yaw + dx * 0.15f;
            move(pivot.subtract(forward(yaw, pitch).scale(current.eye.distanceTo(pivot))), yaw, pitch);
            return;
        }
        move(current.eye, current.yaw + dx * 0.15f, Mth.clamp(current.pitch + dy * 0.15f, -90f, 90f));
    }

    void overhead(Vec3 center, double height) {
        if (current != null) {
            pivot = center;
            if (orthographic) span = Math.max(4, Math.min(512, height));
            move(center.add(0, Mth.clamp(height, 4, 160), 0), 180, 90);
        }
    }
}
