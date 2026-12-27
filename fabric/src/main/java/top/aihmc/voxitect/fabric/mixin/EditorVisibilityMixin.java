// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.aihmc.voxitect.client.EditorView;

@Mixin(LevelRenderer.class)
abstract class EditorVisibilityMixin {
    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;shouldRender("
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"))
    private boolean voxitect$hideSelf(EntityRenderDispatcher dispatcher, Entity entity, Frustum frustum,
                                      double x, double y, double z, Operation<Boolean> original) {
        var client = Minecraft.getInstance();
        if (entity == client.player && client.screen instanceof EditorView view && view.hideSelf()) {
            return false;
        }
        return original.call(dispatcher, entity, frustum, x, y, z);
    }

    @Redirect(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean voxitect$editorCamera(Camera camera) {
        var client = Minecraft.getInstance();
        return camera.isDetached() || client.screen instanceof EditorView view && !view.hideSelf()
                && client.player != null && camera.entity() == client.player
                && camera.position().distanceToSqr(client.player.getEyePosition()) > 1.0;
    }
}
