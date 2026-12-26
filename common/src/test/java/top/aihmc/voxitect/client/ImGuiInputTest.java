package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import imgui.flag.ImGuiKey;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ImGuiInputTest {
    @Test
    void convertsSdlButtonsToDearImGuiOrder() {
        assertEquals(0, ImGuiInput.button(1));
        assertEquals(2, ImGuiInput.button(2));
        assertEquals(1, ImGuiInput.button(3));
        assertEquals(4, ImGuiInput.button(5));
        assertEquals(-1, ImGuiInput.button(6));
    }

    @Test
    void usesPhysicalScancodesForEditing() {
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
