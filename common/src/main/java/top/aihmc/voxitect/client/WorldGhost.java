// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import top.aihmc.voxitect.world.Placement;

/** One extraction snapshot. The render callback never reads the live editor or the world. */
record WorldGhost(BlueprintMesh mesh, BlockVector3 origin, Placement placement, boolean painting)
        implements EditorView.Layer {
    WorldGhost(BlueprintMesh mesh, BlockVector3 origin, Placement placement) {
        this(mesh, origin, placement, false);
    }

    static Matrix3f rotation(Placement placement) {
        return new Matrix3f().rotationY((float) (-placement.turns() * Math.PI / 2))
                .scale(placement.mirrorX() ? -1 : 1, 1, placement.mirrorZ() ? -1 : 1);
    }

    @Override
    public void submit(PoseStack poses, MultiBufferSource output, Vec3 camera) {
        var target = placement.target();
        var slice = FloorSlice.current();
        var rotation = rotation(placement);
        boolean reverse = rotation.determinant() < 0;
        poses.pushPose();
        try {
            // Subtract the camera in double precision before copying the result to the float pose.
            poses.translate(target.getX() + 0.5 - camera.x, target.getY() + 0.5 - camera.y, target.getZ() + 0.5 - camera.z);
            var pass = RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS, false);
            var pose = poses.last();
            var consumer = output.getBuffer(pass);
            var v = new Vector3f();
            var normal = new Vector3f();
            for (var face : mesh.faces) {
                var point = face.point();
                float dx = point.x() - origin.getX();
                float dy = point.y() - origin.getY();
                if (slice != null && !slice.contains(target.getY() + (int) dy)) continue;
                float dz = point.z() - origin.getZ();
                var quad = face.quad();
                var d = quad.getDirection();
                rotation.transform(normal.set(d.getStepX(), d.getStepY(), d.getStepZ()));
                for (int i = 0; i < 4; i++) {
                    int index = reverse ? 3 - i : i;
                    BlueprintMesh.position(quad, index, v).add(dx - 0.5f, dy - 0.5f, dz - 0.5f);
                    rotation.transform(v);
                    // Surface painting shares the original terrain's depth. Lift only the preview face.
                    if (painting) {
                        v.fma(0.008f, normal);
                    }
                    consumer.vertex(pose.pose(), v.x, v.y, v.z)
                            .color((painting ? 0xD0000000 : 0x99000000) | face.color())
                            .uv(BlueprintMesh.component(quad, index, 4), BlueprintMesh.component(quad, index, 5))
                            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                            .normal(pose.normal(), normal.x, normal.y, normal.z).endVertex();
                }
            }
        } finally {
            poses.popPose();
        }
    }
}
