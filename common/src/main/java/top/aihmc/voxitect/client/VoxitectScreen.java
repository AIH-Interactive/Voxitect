// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import com.mojang.blaze3d.platform.InputConstants;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiPopupFlags;
import imgui.flag.ImGuiKey;
import net.minecraft.util.StringUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import top.aihmc.voxitect.world.WorldAccess;

import java.util.HashSet;
import java.util.Set;

public final class VoxitectScreen extends Screen implements EditorView {
    private final ImGuiRenderer renderer;
    private final DraftPanel architecture = new DraftPanel();
    private final ImGuiIO io;
    private final WorldAccess world;
    private final WorldPanel panel = new WorldPanel();
    private final EditorState editor;
    private final Viewport viewport = new Viewport();
    private final Set<Integer> heldKeys = new HashSet<>();
    private boolean textInput;
    private boolean focused;
    private boolean popup;

    public VoxitectScreen(ImGuiRenderer renderer, WorldAccess world) {
        super(Component.literal("Voxitect"));
        this.renderer = renderer;
        this.io = renderer.io();
        this.world = world;
        this.editor = new EditorState(world, new WorkspaceFiles(world.workspace()));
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
        if (editor.tool == EditorState.Tool.FLUID || editor.conflicts.total() != 0) {
            return null;
        }
        return editor.file.active() ? editor.file.layer() : editor.candidates.layer(minecraft, editor);
    }

    @Override
    public void added() {
        editor.refresh();
        editor.scene.load();
        editor.shelf.load();
    }

    @Override
    public void tick() {
        if (!world.isCurrent() || editor.exitRequested && !editor.busy()) {
            onClose();
        } else {
            editor.reviewPreview();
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
        // Two design pixels per game GUI unit, except at native 1:1 scale.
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
            editor.library.beginFrame(minecraft);
            panel.draw(editor, renderer);
            if (editor.tool == EditorState.Tool.LIBRARY) {
                editor.library.endFrame(minecraft);
                editor.file.resumePreview();
            }
            architecture.draw(editor.camera, editor.designBounds(), renderer,
                    editor.busy() || editor.hasDraft() || editor.previewHistory() || editor.file.active(),
                    true, true, null, editor.build.material, editor::construct, editor.preview != null,
                    editor.conflicts.total());
            popup = ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup);
            if (!panel.shortcuts.visible()) viewport.frame(minecraft, editor, io);
            SceneOverlay.draw(editor, renderer);
            GizmoOverlay.draw(editor.gizmo);
        });
        textInput = focused && io.getWantTextInput();
    }

    public boolean isInputCaptured() {
        return textInput;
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
        if (!textInput && !popup) {
            Action action = EditorKeybindings.match(code, modifiers);
            if (action == Action.UNDO || action == Action.REDO) {
                if (!editor.busy() && !editor.hasDraft() && editor.camera.design.drawing()) {
                    editor.camera.design.step(action == Action.REDO);
                } else {
                    editor.history(action == Action.REDO);
                }
                return true;
            }
            if (action == Action.DESELECT) {
                editor.deselect();
                return true;
            }
            if (action == Action.PIN && editor.tool == EditorState.Tool.NOTE
                    && !editor.busy() && editor.hover != null) {
                editor.scene.mode(SceneNotes.Kind.PIN);
                editor.scene.point(editor.hover, true);
                return true;
            }
            if (action == Action.DESIGN) {
                editor.camera.design.open = !editor.camera.design.open;
                return true;
            }
            if (action == Action.OVERHEAD) {
                editor.overhead();
                return true;
            }
            if (action == Action.RESET_CAMERA) {
                editor.resetCamera();
                return true;
            }
            if (code == InputConstants.KEY_ESCAPE) {
                if (!editor.busy() && !editor.hasDraft() && editor.camera.design.escape()) return true;
                if (!editor.busy() && !editor.cancel()) {
                    onClose();
                }
                return true;
            }
            if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) {
                if (!editor.busy() && !editor.hasDraft() && editor.camera.design.drawing()) {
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

    @Override
    public void removed() {
        FloorSlice.install(null);
        editor.close();
        renderer.releaseInput();
    }
}
