package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.ClipboardOps;
import top.aihmc.voxitect.world.Placement;

final class FileDraft {
    private final EditorState editor;
    BlueprintLibrary.Model model;
    BlockVector3 origin;
    BlockVector3 landing;
    int turns;
    boolean mirrorX;
    boolean mirrorZ;
    boolean ignoreAir = true;
    boolean entities;
    boolean biomes;

    FileDraft(EditorState editor) {
        this.editor = editor;
    }

    boolean active() {
        return model != null;
    }

    void start() {
        var library = editor.library;
        var tile = library.tile(library.selected);
        if (editor.busy() || tile == null || tile.mesh() == null) {
            return;
        }
        model = tile.model();
        origin = model.origin();
        turns = 0;
        mirrorX = mirrorZ = entities = biomes = false;
        ignoreAir = true;
        landing = null;
        editor.error = null;
        editor.status = "移动鼠标预放置，左键确定落点，Esc 返回图库";
    }

    void clear() {
        model = null;
        landing = null;
        origin = null;
    }

    BlockVector3 location() {
        if (landing != null) {
            return landing;
        }
        return editor.hover == null ? null : editor.hover.add(0, 1, 0);
    }

    void drag(BlockVector3 point) {
        editor.invalidateEdit();
        landing = point;
        editor.error = null;
        editor.status = "预放置 " + point + " · 松开核对目标";
    }

    void changed() {
        editor.invalidateEdit();
        editor.error = null;
        if (landing != null) {
            preview();
        }
    }

    private Placement placement() {
        return new Placement(location(), turns, mirrorX, mirrorZ);
    }

    private BlueprintMesh mesh() {
        var tile = editor.library.tile(model.revision().entry());
        return tile != null && tile.model() != null && tile.model().revision().equals(model.revision())
                ? tile.mesh() : null;
    }

    Box bounds() {
        if (!active() || location() == null) {
            return null;
        }
        try {
            return placement().project(model.bounds(), origin);
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
            return null;
        }
    }

    EditorView.Layer layer() {
        if (bounds() == null) {
            return null;
        }
        var mesh = mesh();
        return mesh == null ? null : new WorldGhost(mesh, origin, placement());
    }

    void preview() {
        if (landing == null || mesh() == null) {
            editor.error = "请检查蓝图文件并指定落点";
            return;
        }
        var expected = editor.selection;
        var file = model.revision();
        var pivot = origin;
        var options = new ClipboardOps.Options(ignoreAir, entities, biomes);
        try {
            var place = placement();
            editor.preview(ctx -> BlueprintLibrary.preview(ctx, expected, file, pivot, place, options));
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }
}
