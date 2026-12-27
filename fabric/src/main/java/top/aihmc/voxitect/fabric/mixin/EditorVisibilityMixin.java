// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.aihmc.voxitect.client.EditorCamera;
import top.aihmc.voxitect.client.FloorSlice;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import top.aihmc.voxitect.client.EditorView;

@Mixin(LevelRenderer.class)
abstract class EditorVisibilityMixin {
    @Shadow private double prevCamRotX;
    @Unique private boolean voxitect$editing;

    // Sodium overwrites cullTerrain but still samples smartCull while preparing its cull task.
    @WrapOperation(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;cullTerrain("
                    + "Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Z)V"))
    private void voxitect$cullTerrain(LevelRenderer renderer, Camera camera, Frustum frustum,
                                      boolean spectator, Operation<Void> original) {
        EditorCamera editor = EditorCamera.active();
        if (editor == null ? voxitect$editing : editor.takeRefresh()) {
            if (FabricLoader.getInstance().isModLoaded("sodium")) {
                renderer.needsUpdate();
            } else {
                prevCamRotX = Double.NaN;
            }
        }
        voxitect$editing = editor != null;
        Minecraft client = Minecraft.getInstance();
        boolean suppress = client.smartCull && editor != null && EditorCamera.useFullView();
        if (suppress) client.smartCull = false;
        try {
            original.call(renderer, camera, frustum, spectator);
        } finally {
            if (suppress) client.smartCull = true;
        }
    }

    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE",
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

    @Redirect(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean voxitect$editorCamera(Camera camera) {
        var client = Minecraft.getInstance();
        return camera.isDetached() || client.screen instanceof EditorView view && !view.hideSelf()
                && client.player != null && camera.entity() == client.player
                && camera.position().distanceToSqr(client.player.getEyePosition()) > 1.0;
    }
}
