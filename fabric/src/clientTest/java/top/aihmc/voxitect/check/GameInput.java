// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import top.aihmc.voxitect.check.mixin.KeyboardInput;
import top.aihmc.voxitect.check.mixin.MouseInput;

/** Invoke the same handler entry points as GLFW. These mixins only exist in the SDK fixture. */
public final class GameInput {
    private GameInput() {}

    public static MouseInput mouse(Minecraft client) {
        return (MouseInput) (Object) client.mouseHandler;
    }

    public static KeyboardInput keyboard(Minecraft client) {
        return (KeyboardInput) (Object) client.keyboardHandler;
    }

    public static void type(Minecraft client, String text) {
        long handle = client.getWindow().handle();
        text.codePoints().forEach(code -> keyboard(client).character(handle, new CharacterEvent(code)));
    }
}
