// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Construction;

/** One editor binding. The common screen must link without an installed WorldEdit. */
public abstract class EditorSession {
    final EditorCamera camera;
    final EditorViewport viewport;
    final ToolPalette extensions;
    boolean exitRequested;

    EditorSession(EditorCamera camera, EditorViewport viewport, ToolPalette extensions) {
        this.camera = camera;
        this.viewport = viewport;
        this.extensions = extensions;
    }

    abstract boolean active();
    abstract boolean busy();
    abstract boolean hasDraft();
    abstract boolean hideSelf();
    abstract void toggleSelf();
    abstract boolean guides();
    abstract void toggleGuides();
    abstract void refresh();
    abstract void close();
    abstract void overhead();
    abstract void resetCamera();
    abstract void construct(Construction shape, String material);
    abstract void drawDesign(DraftPanel design, ImGuiRenderer renderer);
    abstract void overlay(ImGuiRenderer renderer);

    abstract EditorTool tool();
    abstract boolean visible(EditorTool tool);
    abstract boolean canSelect(EditorTool tool);
    String tooltip(EditorTool tool) { return tool.tooltip(); }
    abstract void select(EditorTool tool);
    abstract boolean canDeselect();
    abstract void deselect();
    abstract EditorChrome.Command analysis();
    abstract EditorChrome.Command history(boolean redo);
    abstract boolean previewHistory();
    abstract boolean canConfirm();
    abstract void confirm();
    abstract boolean cancel();
    abstract EditorPanel.Prompt prompt(boolean compact);
    abstract void inspector(ImGuiRenderer renderer, boolean compact);
    abstract void center(ImGuiRenderer renderer, float x, float y, float width, float height, boolean compact);
    abstract void status();

    void added() {}
    void tick() {}
    void beforeFrame(Minecraft client) {}
    void afterFrame(Minecraft client) {}
    void selectionExtras() {}
    void menuExtras(float width, boolean compact) {}
    boolean pin() { return false; }
    boolean modalLibrary() { return false; }
    boolean canCancel() { return hasDraft(); }
    RemoteEditor remote() { return null; }
    EditorView.Layer layer(Minecraft client) { return null; }

    final void requestExit() {
        if (!busy()) exitRequested = true;
    }

    final void step(boolean redo) {
        if (!busy() && !hasDraft() && camera.design.drawing()) {
            camera.design.step(redo);
        } else {
            var command = history(redo);
            if (command != null && command.enabled()) command.action().run();
        }
    }
}
