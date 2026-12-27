// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client.mixin;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.aihmc.voxitect.client.FloorSlice;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class SliceEntityMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void voxitect$blockEntity(BlockEntity entity, float tick, PoseStack stack, MultiBufferSource source,
                                      CallbackInfo info) {
        if (!FloorSlice.visible(entity.getBlockPos().getY())) info.cancel();
    }
}
