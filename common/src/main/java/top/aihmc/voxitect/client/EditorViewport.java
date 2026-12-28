// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiPopupFlags;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Shared pointer capture. Only picking, edit gestures and guide data depend on the session. */
abstract class EditorViewport {
    private enum Drag { NONE, LOOK, PAN, TOOL }

    private final EditorCamera camera;
    private Drag drag = Drag.NONE;
    private int button;
    private double panDepth;

    EditorViewport(EditorCamera camera) {
        this.camera = camera;
    }

    abstract void clearHover();
    abstract void cancelGesture();
    abstract void release();
    abstract boolean gizmo(Minecraft client, ImGuiIO io, float x, float y, boolean canStart);
    abstract Vec3 pick(Minecraft client, ViewRay sight, ImGuiIO io);
    abstract boolean hand();
    abstract boolean press(ViewRay sight, ImGuiIO io);
    abstract void move(Minecraft client, ViewRay sight);
    abstract void guides(Minecraft client, ImGuiIO io);
    boolean blocked() { return false; }

    private Vec3 projected(Vec3 ray, Vec3 normal) {
        return ray.scale(panDepth / Math.max(0.01, ray.dot(normal)));
    }

    private static Vec3 forward(Minecraft client, ImGuiIO io) {
        return ViewRay.at(client, io, io.getDisplaySizeX() / 2, io.getDisplaySizeY() / 2).direction();
    }

    final void frame(Minecraft client, ImGuiIO io) {
        clearHover();
        if (blocked() || !client.isWindowActive() || client.player == null || client.level == null) {
            drag = Drag.NONE;
            cancelGesture();
            return;
        }
        if (drag != Drag.NONE && !ImGui.isMouseDown(button)) {
            if (drag == Drag.TOOL) release();
            drag = Drag.NONE;
        }

        float x = io.getMousePosX();
        float y = io.getMousePosY();
        boolean inside = x >= 0 && y >= 0 && x < io.getDisplaySizeX() && y < io.getDisplaySizeY();
        boolean overUi = ImGui.isWindowHovered(ImGuiHoveredFlags.AnyWindow) || ImGui.isAnyItemActive()
                || ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup) || io.getWantCaptureMouse();
        boolean captured = gizmo(client, io, x, y, inside && !overUi && !camera.design.drawing() && drag == Drag.NONE);
        if (inside && !overUi && !captured) {
            var sight = ViewRay.at(client, io, x, y);
            Vec3 focus = pick(client, sight, io);
            if (drag == Drag.NONE && io.getMouseWheel() != 0) camera.zoom(focus, io.getMouseWheel());
            if (drag == Drag.NONE && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1) || ImGui.isMouseClicked(2))) {
                button = ImGui.isMouseClicked(2) ? 2 : ImGui.isMouseClicked(1) ? 1 : 0;
                if (button == 2 || button == 0 && hand() && !camera.design.drawing() && !io.getKeyAlt()) {
                    drag = Drag.PAN;
                    panDepth = focus.subtract(client.gameRenderer.getMainCamera().getPosition()).dot(forward(client, io));
                } else if (button == 1) {
                    drag = Drag.LOOK;
                } else if (press(sight, io)) {
                    drag = Drag.TOOL;
                }
            }
            if (drag == Drag.TOOL) move(client, sight);
            if (drag == Drag.PAN && !ImGui.isMouseClicked(button)) {
                Vec3 forward = forward(client, io);
                var last = ViewRay.at(client, io, x - io.getMouseDeltaX(), y - io.getMouseDeltaY());
                camera.pan(camera.orthographic ? last.origin().subtract(sight.origin())
                        : projected(last.direction(), forward).subtract(projected(sight.direction(), forward)));
            }
        }
        if (drag == Drag.LOOK && !ImGui.isMouseClicked(button)) {
            camera.look(io.getMouseDeltaX(), io.getMouseDeltaY());
        }
        guides(client, io);
    }
}
