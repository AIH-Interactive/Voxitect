// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import top.aihmc.voxitect.client.EditorCamera;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the level pass changes projection. Leave UI, items and hand passes alone. */
@Mixin(GameRenderer.class)
abstract class EditorProjectionMixin {
    @Redirect(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;resetProjectionMatrix(Lorg/joml/Matrix4f;)V"))
    private void voxitect$project(GameRenderer renderer, Matrix4f matrix) {
        EditorCamera editor = EditorCamera.active();
        if (editor != null && editor.orthographic()) {
            matrix.set(editor.projection(false, false, false, Math.max(256, renderer.getDepthFar())));
            RenderSystem.setProjectionMatrix(matrix, VertexSorting.ORTHOGRAPHIC_Z);
        } else {
            renderer.resetProjectionMatrix(matrix);
        }
    }

    @Redirect(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lorg/joml/Matrix4f;"))
    private Matrix4f voxitect$cull(GameRenderer renderer, double fov) {
        EditorCamera editor = EditorCamera.active();
        if (editor != null && editor.orthographic()) {
            return editor.projection(true, false, false, Math.max(256, renderer.getDepthFar()));
        }
        return renderer.getProjectionMatrix(fov);
    }
}
