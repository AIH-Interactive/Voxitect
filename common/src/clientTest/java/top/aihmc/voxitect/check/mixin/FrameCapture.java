// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.aihmc.voxitect.check.GameInput;

@Mixin(GameRenderer.class)
abstract class FrameCapture {
    @Inject(method = "render", at = @At("HEAD"))
    private void voxitectCheck$capture(CallbackInfo info) {
        GameInput.handsRendered = false;
    }
}
