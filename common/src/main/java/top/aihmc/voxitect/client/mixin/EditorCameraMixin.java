// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client.mixin;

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
    @Inject(method = "setup", at = @At("TAIL"))
    private void voxitectCamera(CallbackInfo info) {
        if (Minecraft.getInstance().screen instanceof EditorView screen) {
            Camera camera = (Camera) (Object) this;
            var minecraft = Minecraft.getInstance();
            var window = minecraft.getWindow();
            screen.camera().viewport(window.getWidth(), window.getHeight(), minecraft.options.fov().get());
            var pose = screen.camera().pose(camera.getPosition(), camera.getYRot(), camera.getXRot());
            setPosition(pose.eye());
            setRotation(pose.yaw(), pose.pitch());
        }
    }
}
