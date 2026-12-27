// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.aihmc.voxitect.client.EditorCamera;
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
    @Shadow private Frustum cullFrustum;
    @Shadow private float depthFar;
    @Shadow private float fov;

    @Inject(method = "update", at = @At("RETURN"))
    private void voxitect$prepareView(CallbackInfo info) {
        EditorCamera editor = EditorCamera.active();
        if (editor == null) return;
        var window = Minecraft.getInstance().getWindow();
        editor.viewport(window.getWidth(), window.getHeight(), fov);
        if (!editor.orthographic()) return;
        Camera camera = (Camera) (Object) this;
        var pos = camera.position();
        cullFrustum = new Frustum(camera.getViewRotationMatrix(new Matrix4f()),
                editor.projection(true, false, false, Math.max(256, depthFar)));
        cullFrustum.prepare(pos.x, pos.y, pos.z);
    }

    private Matrix4f voxitect$matrix(EditorCamera editor) {
        boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        return editor.projection(false, zeroToOne, true, Math.max(256, depthFar));
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void voxitect$extract(CameraRenderState state, DeltaTracker tracker, CallbackInfo info) {
        EditorCamera editor = EditorCamera.active();
        if (EditorCamera.useFullView()) state.smartCull = false;
        if (editor != null && editor.orthographic()) state.projectionMatrix.set(voxitect$matrix(editor));
    }

    @Inject(method = "getViewRotationProjectionMatrix", at = @At("RETURN"))
    private void voxitect$project(Matrix4f dest, CallbackInfoReturnable<Matrix4f> info) {
        EditorCamera editor = EditorCamera.active();
        if (editor != null && editor.orthographic()) {
            var camera = (Camera) (Object) this;
            dest.set(voxitect$matrix(editor)).mul(camera.getViewRotationMatrix(new Matrix4f()));
        }
    }
}
