// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import com.mojang.blaze3d.ProjectionType;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the level pass changes projection. Leave UI, items and hand passes alone. */
@Mixin(GameRenderer.class)
abstract class EditorProjectionMixin {
    @Shadow @Final private GameRenderState gameRenderState;

    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)"
                    + "Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"), index = 0)
    private Matrix4f voxitect$stableProjection(Matrix4f bobbed) {
        var projection = gameRenderState.levelRenderState.cameraRenderState.projectionMatrix;
        return projection.m33() == 1 ? projection : bobbed;
    }

    @Redirect(method = "renderLevel", at = @At(value = "FIELD", ordinal = 0,
            target = "Lcom/mojang/blaze3d/ProjectionType;PERSPECTIVE:Lcom/mojang/blaze3d/ProjectionType;"))
    private ProjectionType voxitect$pass() {
        var projection = gameRenderState.levelRenderState.cameraRenderState.projectionMatrix;
        return projection.m33() == 1 ? ProjectionType.ORTHOGRAPHIC : ProjectionType.PERSPECTIVE;
    }
}
