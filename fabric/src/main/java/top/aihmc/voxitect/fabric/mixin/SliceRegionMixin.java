// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.aihmc.voxitect.client.FloorSlice;

/** Mask only the renderer's build snapshot. Local/remote editing always reads the actual level. */
@Mixin(RenderSectionRegion.class)
abstract class SliceRegionMixin {
    @Unique private final FloorSlice voxitect$slice = FloorSlice.current();

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void voxitect$block(BlockPos pos, CallbackInfoReturnable<BlockState> result) {
        if (voxitect$slice != null && !voxitect$slice.contains(pos.getY())) {
            result.setReturnValue(Blocks.AIR.defaultBlockState());
        }
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void voxitect$fluid(BlockPos pos, CallbackInfoReturnable<FluidState> result) {
        if (voxitect$slice != null && !voxitect$slice.contains(pos.getY())) {
            result.setReturnValue(Fluids.EMPTY.defaultFluidState());
        }
    }

    @Inject(method = "getBlockEntity", at = @At("HEAD"), cancellable = true)
    private void voxitect$blockEntity(BlockPos pos, CallbackInfoReturnable<BlockEntity> result) {
        if (voxitect$slice != null && !voxitect$slice.contains(pos.getY())) result.setReturnValue(null);
    }
}
