// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.aihmc.voxitect.client.FloorSlice;

@Mixin(Frustum.class)
abstract class EditorFrustumMixin {
    @Shadow @Final private Matrix4f matrix;

    @Inject(method = "offsetToFullyIncludeCameraCube", at = @At("HEAD"), cancellable = true)
    private void voxitect$parallelFrustum(int cubeSize, CallbackInfoReturnable<Frustum> result) {
        // The parallel editor frustum already encloses this cube. Moving it back cannot widen it.
        if (matrix.m33() == 1 && top.aihmc.voxitect.client.EditorCamera.useFullView()) {
            result.setReturnValue((Frustum) (Object) this);
        }
    }

    @Inject(method = "cubeInFrustum", at = @At("HEAD"), cancellable = true)
    private void voxitect$layer(double x1, double y1, double z1, double x2, double y2, double z2,
                                CallbackInfoReturnable<Boolean> result) {
        var slice = FloorSlice.current();
        if (slice != null && !slice.intersects(y1, y2)) result.setReturnValue(false);
    }
}
