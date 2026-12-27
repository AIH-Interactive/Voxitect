// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImVec2;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.protocol.Cell;

/** Screen-space navigation only. Yaw 180 faces north, +X is east. */
final class ViewCube {
    private record Face(String label, Vec3 normal, Vec3 u, Vec3 v, float yaw, float pitch, int color) {}

    private static final Vec3 X = new Vec3(1, 0, 0);
    private static final Vec3 Y = new Vec3(0, 1, 0);
    private static final Vec3 Z = new Vec3(0, 0, 1);
    private static final Face[] FACES = {
            new Face("顶", Y, X, Z, 180, 90, 0xff886537),
            new Face("底", Y.scale(-1), X, Z, 180, -90, 0xff886537),
            new Face("前", Z, X, Y, 180, 0, 0xff98634a),
            new Face("后", Z.scale(-1), X, Y, 0, 0, 0xff98634a),
            new Face("左", X.scale(-1), Z, Y, -90, 0, 0xff56518d),
            new Face("右", X, Z, Y, 90, 0, 0xff56518d)
    };

    private ViewCube() {}

    private static ImVec2 project(float x, float y, Vec3 right, Vec3 up, Vec3 point) {
        return new ImVec2(x + (float) right.dot(point) * 27, y - (float) up.dot(point) * 27);
    }

    private static boolean inside(ImVec2 a, ImVec2 b, ImVec2 d, float x, float y) {
        float det = (b.x - a.x) * (d.y - a.y) - (b.y - a.y) * (d.x - a.x);
        if (Math.abs(det) < 0.01f) return false;
        float u = ((x - a.x) * (d.y - a.y) - (y - a.y) * (d.x - a.x)) / det;
        float v = ((b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x)) / det;
        return u >= 0 && u <= 1 && v >= 0 && v <= 1;
    }

    static void draw(EditorCamera camera, Cell.Bounds box) {
        var pose = camera.current();
        if (pose == null) return;
        float cx = ImGui.getCursorScreenPosX() + 49;
        float cy = ImGui.getCursorScreenPosY() + 49;
        boolean pressed = ImGui.invisibleButton("##viewCube", 98, 98);
        var draw = ImGui.getWindowDrawList();
        var direction = EditorCamera.forward(pose.yaw(), pose.pitch());
        double yaw = Math.toRadians(pose.yaw());
        var right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        var up = right.cross(direction);
        float mx = ImGui.getMousePosX(), my = ImGui.getMousePosY();
        for (Face face : FACES) {
            if (face.normal.dot(direction) >= -0.001) continue;
            var a = project(cx, cy, right, up, face.normal.subtract(face.u).subtract(face.v));
            var b = project(cx, cy, right, up, face.normal.add(face.u).subtract(face.v));
            var c = project(cx, cy, right, up, face.normal.add(face.u).add(face.v));
            var d = project(cx, cy, right, up, face.normal.subtract(face.u).add(face.v));
            boolean hot = ImGui.isItemHovered() && inside(a, b, d, mx, my);
            draw.addQuadFilled(a, b, c, d, hot ? 0xffcf8343 : face.color);
            draw.addQuad(a, b, c, d, 0xffe5cfac, 1);
            if (face.normal.dot(direction) < -0.35) {
                var p = project(cx, cy, right, up, face.normal);
                draw.addText(p.x - ImGui.calcTextSizeX(face.label) / 2, p.y - ImGui.getFontSize() / 2f,
                        0xffffffff, face.label);
            }
            if (hot && pressed) camera.orient(face.yaw, face.pitch, box, true);
        }
        ImGui.sameLine();
        ImGui.beginGroup();
        for (int i = 0; i < FACES.length; i++) {
            Face f = FACES[i];
            if ((i & 1) != 0) ImGui.sameLine();
            if (ImGui.button(f.label, 43, 0)) camera.orient(f.yaw, f.pitch, box, true);
        }
        if (ImGui.button("等轴测", 94, 0)) camera.orient(135, 35.26439f, box, true);
        ImGui.endGroup();
    }
}
