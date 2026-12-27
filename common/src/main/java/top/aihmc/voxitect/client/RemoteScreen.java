// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiPopupFlags;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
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
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Keep the world visible without the menu blur.
    }

    private int scale() {
        return Math.min(2, minecraft.getWindow().getGuiScale());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        var player = minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState;
        player.firstPersonHandsAndItems.handRenderSelection = null;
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
        boolean wantsText = focused && io.getWantTextInput();
        if (textInput != wantsText) {
            textInput = wantsText;
            minecraft.onTextInputFocusChange(this, textInput);
        }
    }

    @Override
    public boolean isInputCaptured() {
        return textInput;
    }

    @Override
    public void mouseMoved(double x, double y) {
        io.addMousePosEvent((float) x * scale(), (float) y * scale());
    }

    private boolean mouseButton(MouseButtonEvent event, boolean down) {
        mouseMoved(event.x(), event.y());
        ImGuiInput.modifiers(io, event);
        int button = ImGuiInput.button(event.button());
        if (button >= 0) {
            io.addMouseButtonEvent(button, down);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseButton(event, true);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return mouseButton(event, false);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        mouseMoved(x, y);
        io.addMouseWheelEvent((float) dx, (float) dy);
        return true;
    }

    private boolean key(KeyEvent event, boolean down) {
        ImGuiInput.modifiers(io, event);
        int key = ImGuiInput.key(event.key());
        if (key != ImGuiKey.None) {
            io.addKeyEvent(key, down);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // This SDK forwards repeats without an action field on KeyEvent.
        if (!heldKeys.add(event.key())) return true;
        if (panel.shortcuts.visible()) {
            if (panel.shortcuts.capture(event.key(), event.modifiers())) return true;
            return key(event, true);
        }
        if (editor.library.visible) {
            if (!textInput && !popup && event.isEscape()) {
                if (!editor.busy) {
                    editor.library.visible = false;
                }
                return true;
            }
            return key(event, true);
        }
        if (!textInput && !popup) {
            Action action = EditorKeybindings.match(event.key(), event.modifiers());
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
            if (event.isEscape()) {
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
            if (event.isConfirmation()) {
                if (!editor.busy && !editor.hasDraft() && editor.camera.design.drawing()) {
                    architecture.preview(editor.camera.design, editor::construct);
                } else {
                    editor.confirm();
                }
                return true;
            }
        }
        return key(event, true);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        heldKeys.remove(event.key());
        return key(event, false);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (textInput && event.isAllowedChatCharacter()) {
            io.addInputCharacter(event.codepoint());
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
