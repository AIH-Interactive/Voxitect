// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiPopupFlags;
import imgui.flag.ImGuiKey;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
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
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Keep the world visible without the menu blur.
    }

    private int scale() {
        // Two design pixels per game GUI unit, except at native 1:1 scale.
        return Math.min(2, minecraft.getWindow().getGuiScale());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Vanilla extracts a fresh hand selection before the screen on every frame.
        var player = minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState;
        player.firstPersonHandsAndItems.handRenderSelection = null;
        if (focused != minecraft.isWindowActive()) {
            focused = minecraft.isWindowActive();
            if (!focused) heldKeys.clear();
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
            viewport.frame(minecraft, editor, io);
            SceneOverlay.draw(editor, renderer);
            GizmoOverlay.draw(editor.gizmo);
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
        if (!textInput && !popup) {
            if (event.hasControlDown() && !event.hasAltDown() && !event.hasShiftDown()
                    && (event.key() == InputConstants.KEY_Z || event.key() == InputConstants.KEY_Y)) {
                if (!editor.busy() && !editor.hasDraft() && editor.camera.design.drawing()) {
                    editor.camera.design.step(event.key() == InputConstants.KEY_Y);
                } else {
                    editor.history(event.key() == InputConstants.KEY_Y);
                }
                return true;
            }
            if (ImGuiInput.isDeselect(event)) {
                editor.deselect();
                return true;
            }
            if (event.key() == InputConstants.KEY_N && editor.tool == EditorState.Tool.NOTE
                    && !editor.busy() && editor.hover != null) {
                editor.scene.mode(SceneNotes.Kind.PIN);
                editor.scene.point(editor.hover, true);
                return true;
            }
            if (event.key() == InputConstants.KEY_V && !event.hasControlDown() && !event.hasAltDown() && !event.hasShiftDown()) {
                editor.camera.design.open = !editor.camera.design.open;
                return true;
            }
            if (event.key() == InputConstants.KEY_B) {
                editor.overhead();
                return true;
            }
            if (event.key() == InputConstants.KEY_HOME) {
                editor.resetCamera();
                return true;
            }
            if (event.isEscape()) {
                if (!editor.busy() && !editor.hasDraft() && editor.camera.design.escape()) return true;
                if (!editor.busy() && !editor.cancel()) {
                    onClose();
                }
                return true;
            }
            if (event.isConfirmation()) {
                if (!editor.busy() && !editor.hasDraft() && editor.camera.design.drawing()) {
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

    @Override
    public void removed() {
        FloorSlice.install(null);
        editor.close();
        renderer.releaseInput();
    }
}
