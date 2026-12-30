// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import com.mojang.blaze3d.platform.InputConstants;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiPopupFlags;
import imgui.flag.ImGuiKey;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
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
        return session.extensions.selected == null ? session.layer(minecraft) : null;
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
    public void renderBackground(GuiGraphics graphics) {
        // Keep the world visible without the menu blur.
    }

    private int scale() {
        // Two design pixels per game GUI unit, except at native 1:1 scale.
        return Math.min(2, (int) minecraft.getWindow().getGuiScale());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        session.camera.guides.clear();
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
            if (!session.modalLibrary() && session.extensions.selected == null) session.drawDesign(architecture, renderer);
            popup = ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup);
            if (session.extensions.selected == null) {
                if (!panel.shortcuts.visible()) session.viewport.frame(minecraft, io);
                session.overlay(renderer);
            } else if (!panel.shortcuts.visible()) {
                session.extensions.viewport.frame(minecraft, io);
            }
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
    public boolean mouseScrolled(double x, double y, double dy) {
        mouseMoved(x, y);
        io.addMouseWheelEvent(0, (float) dy);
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
            if (session.extensions.selected != null && action != Action.OVERHEAD && action != Action.RESET_CAMERA) {
                if (session.busy()) return true;
                if (code == InputConstants.KEY_ESCAPE) session.extensions.cancel();
                else if (action == Action.UNDO || action == Action.REDO) {
                    session.extensions.request(action == Action.UNDO ? "undo" : "redo", session);
                } else if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) {
                    session.extensions.request("save", session);
                }
                return true;
            }
            if (session.modalLibrary()) {
                if (code == InputConstants.KEY_ESCAPE) {
                    if (!session.busy()) session.cancel();
                    return true;
                }
                return key(code, modifiers, true);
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
            if (code == InputConstants.KEY_ESCAPE) {
                if (!session.busy() && !session.hasDraft() && session.camera.design.escape()) return true;
                if (!session.busy() && !session.cancel()) {
                    onClose();
                }
                return true;
            }
            if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) {
                if (!session.busy() && !session.hasDraft() && session.camera.design.drawing()) {
                    architecture.preview(session.camera.design, session::construct);
                } else {
                    session.confirm();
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
        if (textInput && SharedConstants.isAllowedChatCharacter(character)) {
            io.addInputCharacterUTF16((short) character);
        }
        return true;
    }

    @Override
    public void removed() {
        FloorSlice.install(null);
        session.extensions.cancel();
        session.close();
        renderer.releaseInput();
    }
}
