// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.LightCoordsUtil;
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
    public void submit(PoseStack poses, SubmitNodeCollector output, Vec3 camera) {
        var target = placement.target();
        var slice = FloorSlice.current();
        var rotation = rotation(placement);
        boolean reverse = rotation.determinant() < 0;
        poses.pushPose();
        try {
            // Subtract the camera in double precision before copying the result to the float pose.
            poses.translate(target.x() + 0.5 - camera.x, target.y() + 0.5 - camera.y, target.z() + 0.5 - camera.z);
            var pass = RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS, false);
            output.submitCustomGeometry(poses, pass, (pose, consumer) -> {
                var v = new Vector3f();
                var normal = new Vector3f();
                for (var face : mesh.faces) {
                    var point = face.point();
                    float dx = point.x() - origin.x();
                    float dy = point.y() - origin.y();
                    if (slice != null && !slice.contains(target.y() + (int) dy)) continue;
                    float dz = point.z() - origin.z();
                    var quad = face.quad();
                    var d = quad.direction();
                    rotation.transform(normal.set(d.getStepX(), d.getStepY(), d.getStepZ()));
                    for (int i = 0; i < 4; i++) {
                        int index = reverse ? 3 - i : i;
                        var vertex = quad.position(index);
                        v.set(dx + vertex.x() - 0.5f, dy + vertex.y() - 0.5f, dz + vertex.z() - 0.5f);
                        rotation.transform(v);
                        // Surface painting shares the original terrain's depth. Lift only the preview face.
                        if (painting) {
                            v.fma(0.008f, normal);
                        }
                        long uv = quad.packedUV(index);
                        consumer.addVertex(pose, v).setColor((painting ? 0xD0000000 : 0x99000000) | face.color())
                                .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv))
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT)
                                .setNormal(pose, normal);
                    }
                }
            });
        } finally {
            poses.popPose();
        }
    }
}
