// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.check.mixin.KeyboardInput;
import top.aihmc.voxitect.check.mixin.MouseInput;

/** Invoke the same handler entry points as GLFW. These mixins only exist in the SDK fixture. */
public final class GameInput {
    public static boolean handsRendered;

    private GameInput() {}

    public static String backend() {
        if (org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VERSION) == null) {
            throw new AssertionError("Missing OpenGL context");
        }
        return "OpenGL";
    }

    public static MouseInput mouse(Minecraft client) {
        return (MouseInput) (Object) client.mouseHandler;
    }

    public static KeyboardInput keyboard(Minecraft client) {
        return (KeyboardInput) (Object) client.keyboardHandler;
    }

    public static void type(Minecraft client, String text) {
        long handle = client.getWindow().getWindow();
        text.codePoints().forEach(code -> keyboard(client).character(handle, code, 0));
    }
}
