// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.Placement;

/** Bake once per result, preserving the absolute block coordinates for high-precision positioning. */
final class CandidateGhost {
    private Edits.Preview last;
    private WorldGhost ghost;
    private boolean complete;

    boolean covers(Edits.Preview preview) {
        return complete && last == preview;
    }

    EditorView.Layer layer(Minecraft client, EditorState editor) {
        if (last == editor.preview) {
            return ghost;
        }
        last = editor.preview;
        ghost = null;
        complete = false;
        if (last == null || last.samples().isEmpty()) {
            return null;
        }
        var samples = last.samples().stream().filter(s -> !s.state().equals("minecraft:air")).toList();
        if (samples.isEmpty()) {
            return null;
        }
        var voxels = samples.stream()
                .map(s -> new BlueprintMesh.Voxel(new Cell(s.point().getX(), s.point().getY(), s.point().getZ()), s.state()))
                .toList();
        try {
            var mesh = new BlueprintMesh(client, voxels);
            var origin = samples.get(0).point();
            ghost = new WorldGhost(mesh, origin, new Placement(origin, 0, false, false), true);
            complete = mesh.missing == 0;
            if (!complete) {
                editor.status += " · " + mesh.missing + " 格无静态模型，保留高亮";
            }
        } catch (IllegalArgumentException tooDense) {
            editor.status += " · " + tooDense.getMessage() + "，仅显示高亮";
        }
        return ghost;
    }
}
