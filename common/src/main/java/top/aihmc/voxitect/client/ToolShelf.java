// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.client.EditorState.Tool;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.BuildOps;
import top.aihmc.voxitect.world.Cells;
import top.aihmc.voxitect.world.ClipboardOps;
import top.aihmc.voxitect.world.Materials;
import top.aihmc.voxitect.world.Placement;
import top.aihmc.voxitect.world.Selections;
import top.aihmc.voxitect.world.ShapeOps;
import top.aihmc.voxitect.world.Sightline;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static top.aihmc.voxitect.client.WorkspaceFiles.WorldJson.JSON;

/** One local draft per tool. Serialized data never contains a server operation, preview ID or clipboard content. */
final class ToolShelf {
    record Entry(Tool tool, long savedAt, Box selection, JsonElement data) {
        Entry {
            if (tool == null || data == null || data.isJsonNull()) {
                throw new IllegalArgumentException("工具草稿不完整");
            }
        }

        <T> T read(Class<T> type) {
            return JSON.fromJson(data, type);
        }
    }

    record Page(int version, List<Entry> entries) {
        Page {
            entries = List.copyOf(entries);
            if (version != 1 || entries.size() > Tool.values().length) {
                throw new IllegalArgumentException("无法识别草稿版本或数量");
            }
        }
    }

    private record Geometry(ShapeOps.Mode mode, Cells.Combine combine, List<BlockVector3> points,
                            int below, int above, int gap, int limit, boolean exact, boolean within, ShapeOps.Filter filter,
                            boolean horizontalOnly, boolean bySight, Sightline.View view, int depth, boolean nonSolid) {}
    private record Building(BuildOps.Mode mode, List<BuildDraft.Hit> points, BlockVector3 direction,
                            BuildOps.Symmetry symmetry, String material, int radius, int count, int step, int grow,
                            boolean shell, boolean skipAir, boolean entities, boolean within, boolean moveFace,
                            boolean replaceable, boolean onFace, boolean followFace, ShapeOps.Filter filter) {}
    private record Transfer(ClipboardOps.Mode action, BlockVector3 origin, Placement placement,
                            ClipboardOps.Options options, String backfill, BlueprintLibrary.Revision file) {}
    private record Mark(SceneNotes.Kind kind, String text, String tag, int color, String image,
                        List<BlockVector3> points, int active) {}

    private static final String FILE = "drafts.json";
    private final EditorState editor;
    private final WorkspaceFiles files;
    private boolean readable = true;
    List<Entry> entries = List.of();
    private Entry restored;
    String message = "";

    ToolShelf(EditorState editor, WorkspaceFiles files) {
        this.editor = editor;
        this.files = files;
    }

    void load() {
        try {
            entries = files.read(FILE, Page.class, new Page(1, List.of())).entries;
        } catch (IOException failure) {
            readable = false;
            message = "草稿读取失败，已保留原文件 · " + failure.getMessage();
        }
    }

    private Object snapshot() {
        var shape = editor.shape;
        var build = editor.build;
        var file = editor.file;
        var clip = editor.clip;
        var scene = editor.scene;
        boolean preview = editor.preview != null;
        return switch (editor.tool) {
            case INSPECT -> editor.draft;
            case SELECT, SHIFT -> editor.frameDraft;
            case MATERIAL -> preview ? editor.material : null;
            case SHAPE -> shape.points.isEmpty() && shape.pending == null ? null
                    : new Geometry(shape.mode, shape.combine, shape.points, shape.below, shape.above, shape.gap,
                    shape.limit, shape.exactState, shape.within, shape.filter(), shape.horizontalOnly,
                    shape.bySight, shape.view, shape.depth, shape.nonSolid);
            case BUILD -> build.points.isEmpty() && !preview ? null
                    : new Building(build.mode, build.points, build.direction, new BuildOps.Symmetry(build.pivot(),
                    build.mirrorX, build.mirrorY, build.mirrorZ, build.rotations), build.material,
                    build.radius, build.count, build.step, build.grow, build.shell, build.skipAir, build.entities,
                    build.within, build.moveFace, build.replaceable, build.onFace, build.followFace,
                    build.useFilter ? shape.filter() : null);
            case BRUSH -> editor.brush.points.isEmpty() ? null : editor.brush.snapshot();
            case PATH -> editor.path.nodes.isEmpty() ? null : editor.path.snapshot();
            case CLIPBOARD -> clip.landing == null && !preview ? null : new Transfer(clip.action, clip.origin,
                    clip.landing == null ? null : new Placement(clip.landing, clip.turns, clip.mirrorX, clip.mirrorZ),
                    new ClipboardOps.Options(clip.ignoreAir, clip.entities, clip.biomes), clip.backfill, null);
            case LIBRARY -> !file.active() || file.landing == null ? null : new Transfer(ClipboardOps.Mode.PASTE,
                    file.origin, new Placement(file.landing, file.turns, file.mirrorX, file.mirrorZ),
                    new ClipboardOps.Options(file.ignoreAir, file.entities, file.biomes), "", file.model.revision());
            case SCATTER -> editor.scatter.stamps.isEmpty() ? null : editor.scatter.snapshot();
            case EXPRESSION, FLUID -> editor.advanced.points.isEmpty() && !preview ? null : editor.advanced.snapshot();
            case RULER, NOTE -> scene.points.isEmpty() ? null
                    : new Mark(scene.mode(), scene.text, scene.tag, scene.color, scene.image, scene.points, scene.active);
            default -> null;
        };
    }

    boolean capture() {
        if (editor.busy()) {
            return false;
        }
        try {
            Object snapshot = snapshot();
            if (snapshot == null) {
                return true;
            }
            if (!readable) {
                editor.error = message + "。按 Esc 放弃当前草稿";
                return false;
            }
            var list = new ArrayList<>(entries);
            list.removeIf(entry -> entry.tool == editor.tool);
            var bounds = editor.selection == null ? null : editor.selection.bounds();
            var entry = new Entry(editor.tool, System.currentTimeMillis(), bounds, JSON.toJsonTree(snapshot));
            list.add(0, entry);
            write(list);
            restored = entry;
            message = "已保存 " + editor.tool.label + " 草稿";
            return true;
        } catch (IllegalArgumentException | JsonParseException | IOException invalid) {
            editor.error = "草稿无法保存 · " + invalid.getMessage() + " · 按 Esc 可放弃";
            return false;
        }
    }

    private void write(List<Entry> list) throws IOException {
        var page = new Page(1, list);
        files.write(FILE, page);
        entries = page.entries;
    }

    void discard(Entry entry) {
        if (!readable || editor.busy()) {
            return;
        }
        var list = new ArrayList<>(entries);
        if (list.remove(entry)) {
            try {
                write(list);
                message = "已移除 " + entry.tool.label + " 草稿";
            } catch (IOException failure) {
                editor.error = "未能移除草稿 · " + failure.getMessage();
            }
        }
    }

    void consumed() {
        if (restored != null && restored.tool == editor.tool) {
            discard(restored);
            restored = null;
        }
    }

    void restore(Entry entry) {
        if (editor.busy() || !entries.contains(entry)) {
            return;
        }
        editor.run(Selections::read, selection -> {
            editor.cancel();
            editor.sync(selection);
            editor.tool = entry.tool;
            editor.status = "已恢复 " + entry.tool.label + " · 仅参数，按当前世界重新预览";
            try {
                apply(entry);
                restored = entry;
            } catch (JsonParseException | IllegalArgumentException | NullPointerException invalid) {
                editor.cancel();
                editor.tool = Tool.DRAFTS;
                editor.error = "草稿内容无效 · " + invalid.getMessage();
            }
        });
    }

    private void apply(Entry entry) {
        switch (entry.tool) {
            case INSPECT -> editor.pick(entry.read(BlockVector3.class));
            case SELECT, SHIFT -> {
                var box = entry.read(Box.class);
                editor.setBox(box.first(), box.second());
            }
            case MATERIAL -> {
                var input = entry.read(Materials.Request.class);
                editor.restoredMaterial = input;
                editor.previewMaterial(input.mode(), input.source(), input.target(), input.mask(), input.preserve());
            }
            case SHAPE -> restoreGeometry(entry.read(Geometry.class));
            case BUILD -> restoreBuilding(entry.read(Building.class));
            case BRUSH -> editor.brush.restore(entry.read(BrushDraft.Saved.class));
            case PATH -> editor.path.restore(entry.read(PathDraft.Saved.class));
            case CLIPBOARD, LIBRARY -> restoreTransfer(entry.read(Transfer.class));
            case SCATTER -> editor.scatter.restore(entry.read(ScatterDraft.Saved.class));
            case EXPRESSION, FLUID -> editor.advanced.restore(entry.read(AdvancedDraft.Saved.class));
            case RULER, NOTE -> {
                var saved = entry.read(Mark.class);
                var scene = editor.scene;
                if (!scene.ruler()) {
                    scene.mode(saved.kind);
                }
                scene.text = saved.text;
                scene.tag = saved.tag;
                scene.image = saved.image;
                scene.color = saved.color;
                scene.active = saved.active;
                if (saved.kind == SceneNotes.Kind.MOVE && scene.selected() == null) {
                    throw new IllegalArgumentException("原标注已移除");
                }
                scene.points.addAll(saved.points);
            }
            default -> throw new IllegalArgumentException("该工具没有可恢复的草稿");
        }
    }

    private void restoreGeometry(Geometry saved) {
        var shape = editor.shape;
        shape.mode = saved.mode;
        shape.combine = saved.combine;
        shape.points.addAll(saved.points);
        shape.below = saved.below;
        shape.above = saved.above;
        shape.gap = saved.gap;
        shape.limit = saved.limit;
        shape.exactState = saved.exact;
        shape.within = saved.within;
        shape.horizontalOnly = saved.horizontalOnly;
        shape.bySight = saved.bySight;
        shape.view = saved.view;
        shape.depth = saved.depth;
        shape.nonSolid = saved.nonSolid;
        shape.filter(saved.filter);
        if (shape.points.size() >= shape.mode.minimum) {
            shape.preview();
        }
    }

    private void restoreBuilding(Building saved) {
        var build = editor.build;
        build.mode = saved.mode;
        build.points.addAll(saved.points);
        build.direction = saved.direction;
        build.pivot = saved.symmetry.pivot();
        build.mirrorX = saved.symmetry.x();
        build.mirrorY = saved.symmetry.y();
        build.mirrorZ = saved.symmetry.z();
        build.rotations = saved.symmetry.rotations();
        build.material = saved.material;
        build.radius = saved.radius;
        build.count = saved.count;
        build.step = saved.step;
        build.grow = saved.grow;
        build.shell = saved.shell;
        build.skipAir = saved.skipAir;
        build.entities = saved.entities;
        build.within = saved.within;
        build.moveFace = saved.moveFace;
        build.replaceable = saved.replaceable;
        build.onFace = saved.onFace;
        build.followFace = saved.followFace;
        build.useFilter = saved.filter != null;
        if (build.useFilter) {
            editor.shape.filter(saved.filter);
        }
        build.release();
    }

    private void restoreTransfer(Transfer saved) {
        if (editor.tool == Tool.LIBRARY) {
            editor.run(ctx -> {
                var model = BlueprintLibrary.inspect(ctx, saved.file.entry());
                if (!model.revision().equals(saved.file)) {
                    throw new IOException("蓝图已经变化，请重新选取");
                }
                return model;
            }, model -> {
                editor.file.restore(model, saved.origin, saved.placement, saved.options);
                editor.library.refresh();
            });
            return;
        }
        var clip = editor.clip;
        clip.action = saved.action;
        clip.origin = saved.origin;
        clip.backfill = saved.backfill;
        clip.ignoreAir = saved.options.ignoreAir();
        clip.entities = saved.options.entities();
        clip.biomes = saved.options.biomes();
        clip.landing = saved.placement == null ? null : saved.placement.target();
        if (saved.placement != null) {
            clip.turns = saved.placement.turns();
            clip.mirrorX = saved.placement.mirrorX();
            clip.mirrorZ = saved.placement.mirrorZ();
        }
        editor.run(ClipboardOps::inspect, info -> {
            clip.info = info;
            clip.preview();
        });
    }
}
