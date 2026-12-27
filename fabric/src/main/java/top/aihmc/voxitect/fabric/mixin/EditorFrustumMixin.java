// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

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

    @Inject(method = "cubeInFrustum(DDDDDD)I", at = @At("RETURN"), cancellable = true)
    private void voxitect$layer(double x1, double y1, double z1, double x2, double y2, double z2,
                                CallbackInfoReturnable<Integer> result) {
        var slice = FloorSlice.current();
        if (slice == null) return;
        if (!slice.intersects(y1, y2)) {
            result.setReturnValue(org.joml.FrustumIntersection.OUTSIDE);
        } else if ((y1 < slice.low() || y2 > slice.high() + 1.0)
                && result.getReturnValueI() == org.joml.FrustumIntersection.INSIDE) {
            // Octree children crossing a cut must still be tested individually.
            result.setReturnValue(org.joml.FrustumIntersection.INTERSECT);
        }
    }

    @Inject(method = "pointInFrustum", at = @At("HEAD"), cancellable = true)
    private void voxitect$point(double x, double y, double z, CallbackInfoReturnable<Boolean> result) {
        if (!FloorSlice.visible((int) Math.floor(y))) result.setReturnValue(false);
    }
}
