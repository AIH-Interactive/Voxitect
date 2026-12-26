package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.Placement;

/** Bake once per result, preserving the absolute block coordinates for high-precision positioning. */
final class CandidateGhost {
    private Edits.Preview last;
    private WorldGhost ghost;

    EditorView.Layer layer(Minecraft client, EditorState editor) {
        if (last == editor.preview) {
            return ghost;
        }
        last = editor.preview;
        ghost = null;
        if (last == null || last.samples().isEmpty()) {
            return null;
        }
        var voxels = last.samples().stream().filter(s -> !s.state().equals("minecraft:air"))
                .map(s -> new BlueprintLibrary.Voxel(s.point(), s.state())).toList();
        if (voxels.isEmpty()) {
            return null;
        }
        try {
            var mesh = new BlueprintMesh(client, voxels);
            var origin = voxels.getFirst().point();
            ghost = new WorldGhost(mesh, origin, new Placement(origin, 0, false, false), true);
            if (mesh.missing > 0) {
                editor.status += " · " + mesh.missing + " 格无静态模型，保留高亮";
            }
        } catch (IllegalArgumentException tooDense) {
            editor.status += " · " + tooDense.getMessage() + "，仅显示高亮";
        }
        return ghost;
    }
}
