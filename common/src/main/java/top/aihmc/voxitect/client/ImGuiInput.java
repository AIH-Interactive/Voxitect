// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import imgui.ImGuiIO;
import imgui.flag.ImGuiKey;
import org.lwjgl.glfw.GLFW;

final class ImGuiInput {
    private ImGuiInput() {}

    static void modifiers(ImGuiIO io, boolean control, boolean shift, boolean alt) {
        io.addKeyEvent(ImGuiKey.ImGuiMod_Ctrl, control);
        io.addKeyEvent(ImGuiKey.ImGuiMod_Shift, shift);
        io.addKeyEvent(ImGuiKey.ImGuiMod_Alt, alt);
    }

    static void modifiers(ImGuiIO io, int modifiers) {
        modifiers(io, (modifiers & GLFW.GLFW_MOD_CONTROL) != 0,
                (modifiers & GLFW.GLFW_MOD_SHIFT) != 0, (modifiers & GLFW.GLFW_MOD_ALT) != 0);
    }

    static boolean controlOnly(int modifiers) {
        int mask = GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER;
        return (modifiers & mask) == GLFW.GLFW_MOD_CONTROL;
    }

    static boolean isDeselect(int key, int modifiers) {
        return key == InputConstants.KEY_D && controlOnly(modifiers);
    }

    static int button(int glfwButton) {
        return glfwButton >= 0 && glfwButton < 5 ? glfwButton : -1;
    }

    static int key(int keyCode) {
        if (keyCode >= InputConstants.KEY_A && keyCode <= InputConstants.KEY_Z) {
            return ImGuiKey.A + keyCode - InputConstants.KEY_A;
        }
        if (keyCode >= InputConstants.KEY_1 && keyCode <= InputConstants.KEY_9) {
            return ImGuiKey._1 + keyCode - InputConstants.KEY_1;
        }
        return switch (keyCode) {
            case InputConstants.KEY_0 -> ImGuiKey._0;
            case InputConstants.KEY_MINUS -> ImGuiKey.Minus;
            case InputConstants.KEY_TAB -> ImGuiKey.Tab;
            case InputConstants.KEY_LEFT -> ImGuiKey.LeftArrow;
            case InputConstants.KEY_RIGHT -> ImGuiKey.RightArrow;
            case InputConstants.KEY_UP -> ImGuiKey.UpArrow;
            case InputConstants.KEY_DOWN -> ImGuiKey.DownArrow;
            case InputConstants.KEY_PAGEUP -> ImGuiKey.PageUp;
            case InputConstants.KEY_PAGEDOWN -> ImGuiKey.PageDown;
            case InputConstants.KEY_HOME -> ImGuiKey.Home;
            case InputConstants.KEY_END -> ImGuiKey.End;
            case InputConstants.KEY_INSERT -> ImGuiKey.Insert;
            case InputConstants.KEY_DELETE -> ImGuiKey.Delete;
            case InputConstants.KEY_BACKSPACE -> ImGuiKey.Backspace;
            case InputConstants.KEY_SPACE -> ImGuiKey.Space;
            case InputConstants.KEY_RETURN -> ImGuiKey.Enter;
            case InputConstants.KEY_NUMPADENTER -> ImGuiKey.KeypadEnter;
            case InputConstants.KEY_ESCAPE -> ImGuiKey.Escape;
            case InputConstants.KEY_LCONTROL -> ImGuiKey.LeftCtrl;
            case InputConstants.KEY_RCONTROL -> ImGuiKey.RightCtrl;
            case InputConstants.KEY_LSHIFT -> ImGuiKey.LeftShift;
            case InputConstants.KEY_RSHIFT -> ImGuiKey.RightShift;
            case InputConstants.KEY_LALT -> ImGuiKey.LeftAlt;
            case InputConstants.KEY_RALT -> ImGuiKey.RightAlt;
            default -> ImGuiKey.None;
        };
    }
}
