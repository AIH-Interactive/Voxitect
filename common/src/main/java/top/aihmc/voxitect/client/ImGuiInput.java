// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import imgui.ImGuiIO;
import imgui.flag.ImGuiKey;
import net.minecraft.client.input.InputWithModifiers;

final class ImGuiInput {
    private ImGuiInput() {}

    static void modifiers(ImGuiIO io, InputWithModifiers event) {
        io.addKeyEvent(ImGuiKey.ImGuiMod_Ctrl, event.hasControlDown());
        io.addKeyEvent(ImGuiKey.ImGuiMod_Shift, event.hasShiftDown());
        io.addKeyEvent(ImGuiKey.ImGuiMod_Alt, event.hasAltDown());
    }

    static String prefix(int modifiers) {
        return ((modifiers & InputConstants.MOD_CONTROL) != 0 ? "Ctrl+" : "")
                + ((modifiers & InputConstants.MOD_SHIFT) != 0 ? "Shift+" : "")
                + ((modifiers & InputConstants.MOD_ALT) != 0 ? "Alt+" : "")
                + ((modifiers & InputConstants.MOD_SUPER) != 0 ? "Super+" : "");
    }

    static int button(int sdlButton) {
        return switch (sdlButton) {
            case 1 -> 0;
            case 2 -> 2;
            case 3 -> 1;
            case 4, 5 -> sdlButton - 1;
            default -> -1;
        };
    }

    static int key(int scanCode) {
        if (scanCode >= InputConstants.KEY_A && scanCode <= InputConstants.KEY_Z) {
            return ImGuiKey.A + scanCode - InputConstants.KEY_A;
        }
        if (scanCode >= InputConstants.KEY_1 && scanCode <= InputConstants.KEY_9) {
            return ImGuiKey._1 + scanCode - InputConstants.KEY_1;
        }
        return switch (scanCode) {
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
