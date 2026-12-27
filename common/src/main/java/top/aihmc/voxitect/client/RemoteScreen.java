// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import com.mojang.blaze3d.platform.InputConstants;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiPopupFlags;
import net.minecraft.util.StringUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.Set;

public final class RemoteScreen extends Screen implements EditorView {
    private final ImGuiRenderer renderer;
    private final DraftPanel architecture = new DraftPanel();
    private final ImGuiIO io;
    private final RemoteEditor editor;
    private final RemotePanel panel = new RemotePanel();
    private final RemoteViewport viewport = new RemoteViewport();
    private final Set<Integer> heldKeys = new HashSet<>();
    private boolean textInput;
    private boolean focused;
    private boolean popup;

    public RemoteScreen(ImGuiRenderer renderer, RemoteEditor editor) {
        super(Component.literal("Voxitect"));
        this.renderer = renderer;
        this.io = renderer.io();
        this.editor = editor;
    }

    RemoteEditor editor() {
        return editor;
    }

    @Override
    public boolean hideSelf() {
        return editor.hideSelf;
    }

    @Override
    public EditorCamera camera() {
        return editor.camera;
    }

    @Override
    public Layer layer() {
        return null;
    }

    @Override
    public void tick() {
        if (!editor.active()) {
            onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Keep the world visible without the menu blur.
    }

    private int scale() {
        return Math.min(2, (int) minecraft.getWindow().getGuiScale());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        editor.camera.guides.clear();
        if (focused != minecraft.isWindowActive()) {
            focused = minecraft.isWindowActive();
            if (!focused) heldKeys.clear();
            if (!focused) panel.shortcuts.lostFocus();
            io.addFocusEvent(focused);
        }
        renderer.frame(graphics, width, height, scale(), () -> {
            panel.draw(editor, renderer, this::overhead, this::resetCamera, this::onClose);
            if (!editor.library.visible) {
                architecture.draw(editor.camera, editor.box, renderer, editor.busy || editor.hasDraft(),
                        editor.construction && editor.allowed("region.walls"),
                        editor.construction && editor.allowed("region.set"), editor.materials,
                        editor.block, editor::construct, editor.hasDraft(), editor.conflicts.total());
            }
            popup = ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup);
            if (!panel.shortcuts.visible()) viewport.frame(minecraft, editor, io);
            RemoteGizmoOverlay.draw(editor.gizmo);
        });
        textInput = focused && io.getWantTextInput();
    }

    @Override
    public void mouseMoved(double x, double y) {
        io.addMousePosEvent((float) x * scale(), (float) y * scale());
    }

    private boolean mouseButton(double x, double y, int code, boolean down) {
        mouseMoved(x, y);
        ImGuiInput.modifiers(io, hasControlDown(), hasShiftDown(), hasAltDown());
        int button = ImGuiInput.button(code);
        if (button >= 0) {
            io.addMouseButtonEvent(button, down);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return mouseButton(x, y, button, true);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return mouseButton(x, y, button, false);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        mouseMoved(x, y);
        io.addMouseWheelEvent((float) dx, (float) dy);
        return true;
    }

    private boolean key(int code, int modifiers, boolean down) {
        ImGuiInput.modifiers(io, modifiers);
        int key = ImGuiInput.key(code);
        if (key != ImGuiKey.None) {
            io.addKeyEvent(key, down);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int code, int scanCode, int modifiers) {
        if (!heldKeys.add(code)) return true;
        if (panel.shortcuts.visible()) {
            if (panel.shortcuts.capture(code, modifiers)) return true;
            return key(code, modifiers, true);
        }
        if (editor.library.visible) {
            if (!textInput && !popup && code == InputConstants.KEY_ESCAPE) {
                if (!editor.busy) {
                    editor.library.visible = false;
                }
                return true;
            }
            return key(code, modifiers, true);
        }
        if (!textInput && !popup) {
            Action action = EditorKeybindings.match(code, modifiers);
            if (action == Action.UNDO || action == Action.REDO) {
                if (!editor.busy && !editor.hasDraft() && editor.camera.design.drawing()) {
                    editor.camera.design.step(action == Action.REDO);
                } else {
                    editor.history(action == Action.REDO);
                }
                return true;
            }
            if (action == Action.DESELECT) {
                editor.clear();
                return true;
            }
            if (action == Action.DESIGN) {
                editor.camera.design.open = !editor.camera.design.open;
                return true;
            }
            if (action == Action.OVERHEAD) {
                overhead();
                return true;
            }
            if (action == Action.RESET_CAMERA) {
                resetCamera();
                return true;
            }
            if (code == InputConstants.KEY_ESCAPE) {
                if (!editor.busy && !editor.hasDraft() && editor.camera.design.escape()) return true;
                if (!editor.busy) {
                    if (editor.hasDraft() || editor.conflicts.total() != 0) {
                        editor.cancel();
                    } else if (!editor.tools.points.isEmpty() || editor.anchor != null) {
                        editor.tools.reset();
                        editor.anchor = null;
                        editor.dragging = null;
                        editor.status = "已清空控制点";
                    } else {
                        onClose();
                    }
                }
                return true;
            }
            if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) {
                if (!editor.busy && !editor.hasDraft() && editor.camera.design.drawing()) {
                    architecture.preview(editor.camera.design, editor::construct);
                } else {
                    editor.confirm();
                }
                return true;
            }
        }
        return key(code, modifiers, true);
    }

    @Override
    public boolean keyReleased(int code, int scanCode, int modifiers) {
        heldKeys.remove(code);
        return key(code, modifiers, false);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (textInput && StringUtil.isAllowedChatCharacter(character)) {
            io.addInputCharacterUTF16((short) character);
        }
        return true;
    }

    private void overhead() {
        if (minecraft != null && minecraft.player != null) {
            if (editor.box != null) editor.camera.orient(180, 90, editor.box, true);
            else editor.camera.overhead(minecraft.player.position(), 20);
            editor.status = "俯视 · Home 复位";
        }
    }

    private void resetCamera() {
        editor.camera.reset();
        editor.status = "已回到玩家视角";
    }

    @Override
    public void removed() {
        FloorSlice.install(null);
        editor.close();
        renderer.releaseInput();
    }
}
