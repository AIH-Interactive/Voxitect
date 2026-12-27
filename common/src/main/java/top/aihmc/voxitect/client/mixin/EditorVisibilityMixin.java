// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.aihmc.voxitect.client.EditorCamera;
import top.aihmc.voxitect.client.FloorSlice;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import top.aihmc.voxitect.client.EditorView;
import top.aihmc.voxitect.client.WorldGuides;

@Mixin(LevelRenderer.class)
abstract class EditorVisibilityMixin {
    @Shadow private double prevCamRotX;
    @Unique private boolean voxitect$editing;

    @Inject(method = "setupRender", at = @At("HEAD"))
    private void voxitect$refresh(CallbackInfo info) {
        EditorCamera editor = EditorCamera.active();
        if (editor == null ? voxitect$editing : editor.takeRefresh()) prevCamRotX = Double.NaN;
        voxitect$editing = editor != null;
    }

    @Redirect(method = "setupRender", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;smartCull:Z"))
    private boolean voxitect$smartCull(Minecraft client) {
        return client.smartCull && !EditorCamera.useFullView();
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void voxitect$drawPreview(DeltaTracker tick, boolean outline, Camera camera, GameRenderer renderer,
                                      LightTexture light, Matrix4f view, Matrix4f perspective, CallbackInfo info) {
        WorldGuides.render(camera, view, perspective);
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;shouldRender("
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"))
    private boolean voxitect$hideSelf(EntityRenderDispatcher dispatcher, Entity entity, Frustum frustum,
                                      double x, double y, double z, Operation<Boolean> original) {
        var client = Minecraft.getInstance();
        var slice = FloorSlice.current();
        if (slice != null && !slice.intersects(entity.getBoundingBox().minY, entity.getBoundingBox().maxY)) {
            return false;
        }
        if (entity == client.player && client.screen instanceof EditorView view && view.hideSelf()) {
            return false;
        }
        return original.call(dispatcher, entity, frustum, x, y, z);
    }

    @Redirect(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean voxitect$editorCamera(Camera camera) {
        var client = Minecraft.getInstance();
        return camera.isDetached() || client.screen instanceof EditorView view && !view.hideSelf()
                && client.player != null && camera.getEntity() == client.player
                && camera.getPosition().distanceToSqr(client.player.getEyePosition()) > 1.0;
    }
}
