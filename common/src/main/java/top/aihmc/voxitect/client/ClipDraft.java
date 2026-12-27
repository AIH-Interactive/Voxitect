// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.ClipboardOps;
import top.aihmc.voxitect.world.Placement;

final class ClipDraft {
    private final EditorState editor;
    ClipboardOps.Info info;
    ClipboardOps.Mode action = ClipboardOps.Mode.PASTE;
    BlockVector3 origin;
    BlockVector3 landing;
    int turns;
    boolean mirrorX;
    boolean mirrorZ;
    boolean ignoreAir;
    boolean entities;
    boolean biomes;
    String backfill = "minecraft:air";

    ClipDraft(EditorState editor) {
        this.editor = editor;
    }

    void read() {
        editor.invalidateEdit();
        editor.run(ClipboardOps::inspect, result -> {
            info = result;
            editor.status = info == null ? "剪贴板为空，可先复制选区" : "已读取 WorldEdit 剪贴板";
        });
    }

    private ClipboardOps.Options options() {
        return new ClipboardOps.Options(ignoreAir, entities, biomes);
    }

    void copy() {
        var selected = editor.selection;
        var pivot = origin;
        var options = options();
        editor.invalidateEdit();
        editor.run(ctx -> ClipboardOps.copy(ctx, selected, pivot, options), result -> {
            info = result;
            action = ClipboardOps.Mode.PASTE;
            origin = null;
            editor.status = "已复制到 WorldEdit 剪贴板，未改动源区";
        });
    }

    Box bounds() {
        if (editor.tool != EditorState.Tool.CLIPBOARD || action == ClipboardOps.Mode.CUT || landing == null) {
            return null;
        }
        boolean paste = action == ClipboardOps.Mode.PASTE;
        var source = paste ? info == null ? null : info.bounds() : editor.frame();
        if (source == null) {
            return null;
        }
        var pivot = origin != null ? origin : paste ? info.origin() : source.min();
        try {
            return new Placement(landing, turns, mirrorX, mirrorZ).project(source, pivot);
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
            return null;
        }
    }

    void preview() {
        if (landing == null && action != ClipboardOps.Mode.CUT) {
            editor.error = "请在视口或面板指定落点";
            return;
        }
        var selected = editor.selection;
        try {
            var place = new Placement(landing == null ? BlockVector3.ZERO : landing, turns, mirrorX, mirrorZ);
            var request = new ClipboardOps.Request(action, origin, place, options(), backfill);
            editor.preview(ctx -> ClipboardOps.preview(ctx, selected, request));
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }
}
