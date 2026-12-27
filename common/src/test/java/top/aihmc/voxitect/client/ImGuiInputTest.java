// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import imgui.flag.ImGuiKey;
import net.minecraft.client.input.KeyEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImGuiInputTest {
    @Test
    void mapsGlfwButtonsAndRejectsUnsupportedButtons() {
        assertEquals(0, ImGuiInput.button(InputConstants.MOUSE_BUTTON_LEFT));
        assertEquals(1, ImGuiInput.button(InputConstants.MOUSE_BUTTON_RIGHT));
        assertEquals(2, ImGuiInput.button(InputConstants.MOUSE_BUTTON_MIDDLE));
        assertEquals(4, ImGuiInput.button(4));
        assertEquals(-1, ImGuiInput.button(-1));
        assertEquals(-1, ImGuiInput.button(5));
    }

    @Test
    void onlyControlDSelectsTheDeselectAction() {
        int ctrl = InputConstants.MOD_CONTROL;
        assertTrue(ImGuiInput.isDeselect(new KeyEvent(InputConstants.KEY_D, 'd', ctrl)));
        assertTrue(ImGuiInput.isDeselect(new KeyEvent(InputConstants.KEY_D, 'd', ctrl | InputConstants.MOD_CAPS_LOCK)));
        assertFalse(ImGuiInput.isDeselect(new KeyEvent(InputConstants.KEY_A, 'a', ctrl)));
        for (int modifiers : new int[]{0, ctrl | InputConstants.MOD_SHIFT, ctrl | InputConstants.MOD_ALT,
                ctrl | InputConstants.MOD_SUPER}) {
            assertFalse(ImGuiInput.isDeselect(new KeyEvent(InputConstants.KEY_D, 'd', modifiers)));
        }
    }

    @Test
    void usesGlfwKeyCodesForEditing() {
        assertEquals(ImGuiKey.A, ImGuiInput.key(InputConstants.KEY_A));
        assertEquals(ImGuiKey.Z, ImGuiInput.key(InputConstants.KEY_Z));
        assertEquals(ImGuiKey._0, ImGuiInput.key(InputConstants.KEY_0));
        assertEquals(ImGuiKey._9, ImGuiInput.key(InputConstants.KEY_9));
        assertEquals(ImGuiKey.Minus, ImGuiInput.key(InputConstants.KEY_MINUS));
        assertEquals(ImGuiKey.Backspace, ImGuiInput.key(InputConstants.KEY_BACKSPACE));
        assertEquals(ImGuiKey.KeypadEnter, ImGuiInput.key(InputConstants.KEY_NUMPADENTER));
        assertEquals(ImGuiKey.None, ImGuiInput.key(-1));
    }
}
