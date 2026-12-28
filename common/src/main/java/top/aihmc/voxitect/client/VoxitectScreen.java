// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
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

import java.util.HashSet;
import java.util.Set;

public final class VoxitectScreen extends Screen implements EditorView {
    private final ImGuiRenderer renderer;
    private final DraftPanel architecture = new DraftPanel();
    private final ImGuiIO io;
    private final EditorSession session;
    private final EditorPanel panel;
    private final Set<Integer> heldKeys = new HashSet<>();
    private boolean textInput;
    private boolean focused;
    private boolean popup;

    public VoxitectScreen(ImGuiRenderer renderer, EditorSession session) {
        super(Component.literal("Voxitect"));
        this.renderer = renderer;
        this.io = renderer.io();
        this.session = session;
        this.panel = new EditorPanel(session);
    }

    public static VoxitectScreen remote(ImGuiRenderer renderer, RemoteEditor editor) {
        return new VoxitectScreen(renderer, new RemoteSession(editor));
    }

    public boolean owns(RemoteEditor editor) {
        return editor != null && session.remote() == editor;
    }

    public boolean isRemote() {
        return session.remote() != null;
    }

    EditorSession session() {
        return session;
    }

    @Override
    public boolean hideSelf() {
        return session.hideSelf();
    }

    @Override
    public EditorCamera camera() {
        return session.camera;
    }

    @Override
    public Layer layer() {
        return session.layer(minecraft);
    }

    @Override
    public void added() {
        session.added();
    }

    @Override
    public void tick() {
        if (!session.active() || session.exitRequested && !session.busy()) {
            onClose();
        } else {
            session.tick();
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
            if (!focused) panel.shortcuts.lostFocus();
            io.addFocusEvent(focused);
        }
        renderer.frame(graphics, width, height, scale(), () -> {
            session.beforeFrame(minecraft);
            panel.draw(renderer);
            session.afterFrame(minecraft);
            if (!session.modalLibrary()) session.drawDesign(architecture, renderer);
            popup = ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup);
            if (!panel.shortcuts.visible()) session.viewport.frame(minecraft, io);
            session.overlay(renderer);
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
        if (!textInput && !popup) {
            Action action = EditorKeybindings.match(event.key(), event.modifiers());
            if (session.modalLibrary()) {
                if (event.isEscape()) {
                    if (!session.busy()) session.cancel();
                    return true;
                }
                return key(event, true);
            }
            if (action == Action.UNDO || action == Action.REDO) {
                session.step(action == Action.REDO);
                return true;
            }
            if (action == Action.DESELECT) {
                session.deselect();
                return true;
            }
            if (action == Action.PIN && session.pin()) return true;
            if (action == Action.DESIGN) {
                session.camera.design.open = !session.camera.design.open;
                return true;
            }
            if (action == Action.OVERHEAD) {
                session.overhead();
                return true;
            }
            if (action == Action.RESET_CAMERA) {
                session.resetCamera();
                return true;
            }
            if (event.isEscape()) {
                if (!session.busy() && !session.hasDraft() && session.camera.design.escape()) return true;
                if (!session.busy() && !session.cancel()) {
                    onClose();
                }
                return true;
            }
            if (event.isConfirmation()) {
                if (!session.busy() && !session.hasDraft() && session.camera.design.drawing()) {
                    architecture.preview(session.camera.design, session::construct);
                } else {
                    session.confirm();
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
        session.close();
        renderer.releaseInput();
    }
}
