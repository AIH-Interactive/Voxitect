// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.aihmc.voxitect.client.EditorView;

@Mixin(GameRenderer.class)
abstract class EditorHandsMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void voxitect$hideHand(CallbackInfo info) {
        if (Minecraft.getInstance().screen instanceof EditorView) info.cancel();
    }

    @Inject(method = "shouldRenderBlockOutline", at = @At("HEAD"), cancellable = true)
    private void voxitect$hideOutline(CallbackInfoReturnable<Boolean> info) {
        if (Minecraft.getInstance().screen instanceof EditorView) info.setReturnValue(false);
    }
}
