// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import imgui.flag.ImGuiKey;
import org.lwjgl.glfw.GLFW;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.aihmc.voxitect.client.EditorKeybindings.Action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void editableBindingsRequireExactModifiers() {
        int ctrl = GLFW.GLFW_MOD_CONTROL;
        assertEquals(Action.DESELECT, EditorKeybindings.match(InputConstants.KEY_D, ctrl));
        assertEquals(Action.DESELECT, EditorKeybindings.match(InputConstants.KEY_D, ctrl | GLFW.GLFW_MOD_CAPS_LOCK));
        assertNull(EditorKeybindings.match(InputConstants.KEY_A, ctrl));
        for (int modifiers : new int[]{0, ctrl | GLFW.GLFW_MOD_SHIFT, ctrl | GLFW.GLFW_MOD_ALT,
                ctrl | GLFW.GLFW_MOD_SUPER}) {
            assertNull(EditorKeybindings.match(InputConstants.KEY_D, modifiers));
        }
        assertNull(EditorKeybindings.chord(InputConstants.KEY_ESCAPE, 0));
        assertNull(EditorKeybindings.chord(InputConstants.KEY_RETURN, 0));
        assertNull(EditorKeybindings.chord(InputConstants.KEY_NUMPADENTER, 0));
        assertEquals("Ctrl+Shift+0", EditorKeybindings.chord(InputConstants.KEY_0, ctrl | GLFW.GLFW_MOD_SHIFT));
        assertEquals("F13", EditorKeybindings.chord(InputConstants.KEY_F13, 0));
    }

    @Test
    void editableBindingsKeepDraftsAndInvalidFilesIsolated(@TempDir Path root) throws IOException {
        var files = WorkspaceFiles.preferences(root);
        var defaults = WorkspaceFiles.preferences(root.resolve("defaults"));
        var draft = EditorKeybindings.edit();
        assertTrue(draft.assign(Action.DESIGN, "B").contains(Action.OVERHEAD.title));
        assertEquals("V", draft.label(Action.DESIGN));
        assertNull(draft.assign(Action.DESIGN, "Ctrl+K"));
        assertNull(draft.assign(Action.DESELECT, ""));
        assertEquals("V", Action.DESIGN.key());
        try {
            draft.save(files);
            assertEquals("Ctrl+K", Action.DESIGN.key());
            EditorKeybindings.load(defaults);
            assertEquals("V", Action.DESIGN.key());
            EditorKeybindings.load(files);
            assertEquals("未绑定", Action.DESELECT.key());
            assertEquals(Action.DESIGN, EditorKeybindings.match(InputConstants.KEY_K, GLFW.GLFW_MOD_CONTROL));
            assertNull(EditorKeybindings.match(InputConstants.KEY_V, 0));
            Path config = root.resolve("keybindings.json");
            Files.writeString(config, Files.readString(config).replace("Ctrl+K", "B"));
            assertThrows(IOException.class, () -> EditorKeybindings.load(files));
            assertEquals("Ctrl+K", Action.DESIGN.key());
        } finally {
            EditorKeybindings.load(defaults);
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
