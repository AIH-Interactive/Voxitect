// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.aihmc.voxitect.client.FloorSlice;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class SliceEntityMixin {
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private void voxitect$blockEntity(BlockEntity entity, float tick, ModelFeatureRenderer.CrumblingOverlay progress,
                                      boolean global, CallbackInfoReturnable<BlockEntityRenderState> info) {
        if (!FloorSlice.visible(entity.getBlockPos().getY())) info.setReturnValue(null);
    }
}
