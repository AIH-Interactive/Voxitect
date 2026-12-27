// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A temporary camera pose. The player and the saved game options are never modified. */
public final class EditorCamera {
    private static final double MAX_DISTANCE = 240;
    public record Pose(Vec3 eye, float yaw, float pitch) {}

    final WorldGuides guides = new WorldGuides();
    private Vec3 playerEye;
    private Pose current;
    private boolean detached;

    public Pose pose(Vec3 eye, float yaw, float pitch) {
        playerEye = eye;
        if (!detached) {
            current = new Pose(eye, yaw, pitch);
        }
        return current;
    }

    void reset() {
        detached = false;
    }

    private void move(Vec3 eye, float yaw, float pitch) {
        Vec3 delta = eye.subtract(playerEye);
        if (delta.length() > MAX_DISTANCE) {
            eye = playerEye.add(delta.normalize().scale(MAX_DISTANCE));
        }
        current = new Pose(eye, yaw, pitch);
        detached = true;
    }

    void zoom(Vec3 hit, double steps) {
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
        move(current.eye.add(offset), current.yaw, current.pitch);
    }

    void look(float dx, float dy) {
        move(current.eye, current.yaw + dx * 0.15f, Mth.clamp(current.pitch + dy * 0.15f, -90f, 90f));
    }

    void overhead(Vec3 center, double height) {
        if (current != null) {
            move(center.add(0, Mth.clamp(height, 4, 160), 0), 180, 90);
        }
    }
}
