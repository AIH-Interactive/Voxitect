package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiHoveredFlags;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class Viewport {
    private enum Drag { NONE, LOOK, TOOL }

    private Drag drag = Drag.NONE;
    private int button;

    static Vec3 direction(Matrix4f viewProjection, float x, float y, float width, float height) {
        Vector3f ndc = new Vector3f(2 * x / width - 1, 1 - 2 * y / height, 0.5f);
        return new Vec3(new Matrix4f(viewProjection).invert().transformProject(ndc).normalize());
    }

    static AABB bounds(BlockVector3 a, BlockVector3 b) {
        return new AABB(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
                Math.max(a.x(), b.x()) + 1.0, Math.max(a.y(), b.y()) + 1.0, Math.max(a.z(), b.z()) + 1.0);
    }

    private static BlockVector3 pick(Minecraft client, ImGuiIO io) {
        var camera = client.gameRenderer.mainCamera();
        Vec3 ray = direction(camera.getViewRotationProjectionMatrix(new Matrix4f()),
                io.getMousePosX(), io.getMousePosY(), io.getDisplaySizeX(), io.getDisplaySizeY());
        Vec3 origin = camera.position();
        var hit = client.level.clip(new ClipContext(origin, origin.add(ray.scale(256)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos block = hit.getBlockPos();
        return BlockVector3.at(block.getX(), block.getY(), block.getZ());
    }

    void frame(Minecraft client, EditorState editor, ImGuiIO io) {
        boolean overUi = ImGui.isWindowHovered(ImGuiHoveredFlags.AnyWindow) || ImGui.isAnyItemActive()
                || io.getWantCaptureMouse();
        boolean active = client.isWindowActive() && client.player != null && client.level != null;
        boolean inside = io.getMousePosX() >= 0 && io.getMousePosY() >= 0
                && io.getMousePosX() < io.getDisplaySizeX() && io.getMousePosY() < io.getDisplaySizeY();
        editor.hover = active && inside && !overUi ? pick(client, io) : null;
        if (!active || drag != Drag.NONE && !ImGui.isMouseDown(button)) {
            drag = Drag.NONE;
        }
        if (active && inside && !overUi && drag == Drag.NONE && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1))) {
            button = ImGui.isMouseClicked(1) ? 1 : 0;
            drag = button == 1 || editor.tool == EditorState.Tool.HAND ? Drag.LOOK : Drag.TOOL;
        }
        if (drag == Drag.LOOK && active && !ImGui.isMouseClicked(button)) {
            client.player.turn(io.getMouseDeltaX(), io.getMouseDeltaY());
        } else if (drag == Drag.TOOL && editor.hover != null && !editor.hover.equals(editor.draft)) {
            editor.pick(editor.hover);
        }
        if (editor.showGuides) {
            drawGuides(editor);
        }
    }

    private static void drawGuides(EditorState editor) {
        if (editor.hover != null) {
            Gizmos.cuboid(bounds(editor.hover, editor.hover).inflate(.003), GizmoStyle.stroke(0xFFFFFFFF, 1.5f));
        }
        if (editor.draft != null) {
            Gizmos.cuboid(bounds(editor.draft, editor.draft).inflate(.005),
                    GizmoStyle.strokeAndFill(0xFF38BDF8, 2.5f, 0x3038BDF8)).setAlwaysOnTop();
        }
        if (editor.anchor != null) {
            Gizmos.cuboid(bounds(editor.anchor, editor.anchor).inflate(.004),
                    GizmoStyle.stroke(0xFFF59E0B)).setAlwaysOnTop();
        }
    }
}
