// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;

/** Observes the active game screen in the isolated clientTest mod. */
public final class EditorProbe {
    private EditorProbe() {}

    static EditorState state(Minecraft client) {
        try {
            var field = VoxitectScreen.class.getDeclaredField("editor");
            field.setAccessible(true);
            return (EditorState) field.get((VoxitectScreen) client.gui.screen());
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    public static boolean loaded(Minecraft client) {
        var editor = state(client);
        if (editor.error != null) {
            throw new AssertionError(editor.error);
        }
        var library = editor.library;
        if (editor.busy() || library.files("").isEmpty()) {
            return false;
        }
        var visible = library.files("");
        for (var entry : visible.subList(0, Math.min(4, visible.size()))) {
            var tile = library.tile(entry);
            if (tile == null) {
                return false;
            }
            if (tile.mesh() == null) {
                throw new AssertionError(entry + " " + tile.message());
            }
        }
        System.out.println("LIBRARY_TILES " + editor.status + " files=" + library.files("").size());
        return true;
    }

    public static void detail(Minecraft client, boolean transformed) {
        var library = state(client).library;
        if (library.selected == null || library.tile(library.selected).mesh() == null) {
            throw new AssertionError("Failed to select a valid tile");
        }
        if (transformed && (library.zoom == 1 || Math.abs(library.yaw - 85.7f) > 2
                || Math.abs(library.pitch - 47.5f) > 2)) {
            throw new AssertionError("Inspector camera unchanged " + library.yaw + " " + library.zoom);
        }
        System.out.println("LIBRARY_DETAIL " + library.selected.path() + " yaw=" + library.yaw + " zoom=" + library.zoom);
    }

    public static void nested(Minecraft client) {
        var library = state(client).library;
        if (!library.folder.equals("Houses/Loft") || library.files("").size() != 1
                || library.yaw != 35 || library.zoom != 1) {
            throw new AssertionError("Subfolder navigation or camera reset " + library.folder);
        }
        System.out.println("LIBRARY_NESTED PASS " + library.files("").getFirst().path());
    }

    public static boolean ready(Minecraft client) {
        var editor = state(client);
        if (editor.error != null) {
            throw new AssertionError(editor.error);
        }
        return !editor.busy();
    }

    public static void checkGhost(Minecraft client) {
        var editor = state(client);
        if (editor.file.turns != 1 || !editor.file.mirrorX
                || editor.preview == null || editor.preview.changes() != 164 || editor.file.layer() == null
                || !editor.file.landing.equals(editor.selection.bounds().min().add(8, 1, 8))) {
            throw new AssertionError("Wrong preview at " + editor.file.landing + " " + editor.status);
        }
        System.out.println("GHOST_READY " + editor.status + " target=" + editor.file.landing);
        editor.camera.pan(new net.minecraft.world.phys.Vec3(1, -5, 15));
        editor.camera.look(0, -317);
    }

    public static void shape(Minecraft client, boolean preview) {
        var editor = state(client);
        if (editor.tool != EditorState.Tool.SHAPE || editor.selection.cells().members().size() != 18) {
            throw new AssertionError("Wrong selection");
        }
        if (preview) {
            var result = editor.shape.pending;
            if (result == null || result.cells().members().size() != 17 || result.air() != 0) {
                throw new AssertionError("Wrong wand " + editor.error + " " + result);
            }
            System.out.println("WAND_CHECK PASS " + editor.status);
        } else {
            editor.shape.within = true;
        }
    }

    public static top.aihmc.voxitect.world.Edits.Preview pen(Minecraft client) {
        var e = state(client);
        if (e.preview == null || e.preview.changes() < 4 || ((VoxitectScreen) client.gui.screen()).layer() == null) {
            throw new AssertionError("Missing painted stroke " + e.status);
        }
        return e.preview;
    }

    public static void folder(Minecraft client) {
        var library = state(client).library;
        if (library.all || library.folders().isEmpty()) {
            throw new AssertionError("Folder view not selected");
        }
    }
}
