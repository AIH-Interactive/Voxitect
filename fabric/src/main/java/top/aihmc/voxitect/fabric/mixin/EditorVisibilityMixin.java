// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.aihmc.voxitect.client.EditorView;

@Mixin(LevelExtractor.class)
abstract class EditorVisibilityMixin {
    @Inject(method = "isEntityVisible", at = @At("HEAD"), cancellable = true)
    private void voxitect$hideSelf(Entity entity, Frustum frustum, double x, double y, double z,
                                   float partialTicks, long fade, CallbackInfoReturnable<Boolean> result) {
        var client = Minecraft.getInstance();
        if (entity == client.player && client.gui.screen() instanceof EditorView view && view.hideSelf()) {
            result.setReturnValue(false);
        }
    }

    @Redirect(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean voxitect$editorCamera(Camera camera) {
        var client = Minecraft.getInstance();
        return camera.isDetached() || client.gui.screen() instanceof EditorView view && !view.hideSelf()
                && client.player != null && camera.entity() == client.player
                && camera.position().distanceToSqr(client.player.getEyePosition()) > 1.0;
    }
}
