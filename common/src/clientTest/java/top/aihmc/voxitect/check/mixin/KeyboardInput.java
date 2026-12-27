// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check.mixin;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(KeyboardHandler.class)
public interface KeyboardInput {
    @Invoker("keyPress")
    void press(long handle, int key, int scanCode, int action, int modifiers);

    @Invoker("charTyped")
    void character(long handle, int character, int modifiers);
}
