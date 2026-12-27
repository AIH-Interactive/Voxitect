// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.aihmc.voxitect.client.EditorView;

@Mixin(Gui.class)
abstract class EditorHudMixin {
    @Inject(method = {"renderHotbar", "renderCrosshair", "renderSelectedItemName"}, at = @At("HEAD"), cancellable = true)
    private void voxitect$hideHud(CallbackInfo info) {
        if (Minecraft.getInstance().screen instanceof EditorView) info.cancel();
    }
}
