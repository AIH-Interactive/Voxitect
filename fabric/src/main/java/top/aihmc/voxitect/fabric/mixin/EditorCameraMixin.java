// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.aihmc.voxitect.client.EditorView;

@Mixin(Camera.class)
abstract class EditorCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    // Run after vanilla positioning but before frustum setup, fog sampling and all rendering.
    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void voxitectCamera(float partialTick, CallbackInfo info) {
        if (Minecraft.getInstance().gui.screen() instanceof EditorView screen) {
            Camera camera = (Camera) (Object) this;
            var pose = screen.camera().pose(camera.position(), camera.yRot(), camera.xRot());
            setPosition(pose.eye());
            setRotation(pose.yaw(), pose.pitch());
        }
    }
}
