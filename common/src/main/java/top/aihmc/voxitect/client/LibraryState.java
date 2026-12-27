// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.ClipboardOps;
import top.aihmc.voxitect.world.SchematicFiles;
import top.aihmc.voxitect.world.SchematicFiles.Entry;
import top.aihmc.voxitect.world.WorldAccess;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

final class LibraryState {
    record Tile(BlueprintLibrary.Model model, BlueprintMesh mesh, String message) {}

    private static final int CACHE_LIMIT = 16;
    private final EditorState editor;
    private final WorldAccess world;
    private final LinkedHashMap<Entry, Tile> cache = new LinkedHashMap<>(16, 0.75f, true);
    private final LinkedHashSet<Entry> requested = new LinkedHashSet<>();
    private CompletableFuture<?> decoding;
    private BlockStateModelSet resources;
    private SchematicFiles.Index index = new SchematicFiles.Index(List.of(), List.of());
    private long started;
    private boolean first;
    private long selectedAt;
    boolean all = true;
    String folder = "";
    Entry selected;
    float yaw;
    float pitch;
    float zoom;

    LibraryState(EditorState editor, WorldAccess world) {
        this.editor = editor;
        this.world = world;
        reset();
    }

    void reset() {
        yaw = 35;
        pitch = 28;
        zoom = 1;
    }

    void refresh() {
        if (editor.busy()) {
            return;
        }
        started = System.nanoTime();
        first = true;
        editor.status = "正在扫描 WorldEdit 蓝图目录";
        editor.run(BlueprintLibrary::index, result -> {
            index = result;
            if (!index.folders().contains(folder)) {
                folder = "";
            }
            cache.clear();
            if (selected != null && !index.files().contains(selected)) {
                selected = null;
            }
            editor.status = "共 " + index.files().size() + " 份蓝图 · " + index.folders().size() + " 个文件夹";
        });
    }

    List<Entry> files(String query) {
        return index.view(all, folder, query);
    }

    List<String> folders() {
        return index.children(folder);
    }

    void choose(Entry entry) {
        if (!entry.equals(selected)) {
            selectedAt = System.nanoTime();
            selected = entry;
            reset();
        }
    }

    Tile tile(Entry entry) {
        if (entry == null) {
            return null;
        }
        if (requested.size() < CACHE_LIMIT - 1 || entry.equals(selected)) {
            requested.add(entry);
        }
        return cache.get(entry);
    }

    void beginFrame(Minecraft client) {
        requested.clear();
        var models = client.getModelManager().getBlockStateModelSet();
        if (models != resources) {
            resources = models;
            cache.clear();
        }
    }

    void endFrame(Minecraft client) {
        if (decoding != null && !decoding.isDone() || editor.busy()) {
            return;
        }
        Entry next = selected != null && !cache.containsKey(selected) ? selected
                : requested.stream().filter(file -> !cache.containsKey(file)).findFirst().orElse(null);
        if (next == null) {
            return;
        }
        var current = index;
        var modelSet = resources;
        decoding = world.submit(ctx -> BlueprintLibrary.inspect(ctx, next)).whenComplete((model, failure) -> {
            if (current != index || modelSet != resources || !world.isCurrent()) {
                return;
            }
            Tile tile;
            if (failure != null) {
                String message = failure.getMessage();
                tile = new Tile(null, null, message != null && message.startsWith("超出") ? message
                        : "无法读取 · " + (message == null ? "蓝图损坏" : message));
            } else {
                tile = build(client, model);
            }
            cache.put(next, tile);
            if (cache.size() > CACHE_LIMIT) {
                var victim = cache.keySet().stream().filter(e -> !e.equals(selected) && !e.equals(next))
                        .findFirst().orElseThrow();
                cache.remove(victim);
            }
            if (tile.mesh != null && (first || next.equals(selected))) {
                long elapsed = (System.nanoTime() - (first ? started : selectedAt)) / 1_000_000;
                editor.status = (first ? "首张缩略图" : "选中模型") + "已就绪 · " + elapsed + " ms";
                first = false;
            }
        });
    }

    private static Tile build(Minecraft client, BlueprintLibrary.Model model) {
        if (model.blocks() == 0) {
            return new Tile(model, null, "空蓝图 · 无非空气方块");
        }
        if (model.voxels().isEmpty()) {
            return new Tile(model, null, "超出模型上限 " + BlueprintLibrary.MODEL_LIMIT + " 格");
        }
        try {
            var voxels = model.voxels().stream()
                    .map(v -> new BlueprintMesh.Voxel(new Cell(v.point().x(), v.point().y(), v.point().z()), v.state()))
                    .toList();
            var mesh = new BlueprintMesh(client, voxels);
            if (mesh.faces.isEmpty()) {
                return new Tile(model, null, "当前资源包无可绘制的静态模型");
            }
            return new Tile(model, mesh, mesh.missing == 0 ? "" : mesh.missing + " 格缺少静态模型");
        } catch (IllegalArgumentException limit) {
            return new Tile(model, null, limit.getMessage());
        }
    }

    private String destination(String name) {
        return !all && !folder.isEmpty() ? folder + "/" + name : name;
    }

    Entry existing(String name) {
        String path = destination(name.strip()).replace('\\', '/');
        String output = path.toLowerCase(Locale.ROOT).endsWith(".schem") ? path : path + ".schem";
        return index.files().stream().filter(entry -> entry.path().equalsIgnoreCase(output)).findFirst().orElse(null);
    }

    void export(String name, boolean convert, boolean useAnchor, boolean entities, boolean biomes, Entry overwrite) {
        var file = destination(name.strip());
        var selection = editor.selection;
        var origin = useAnchor ? editor.anchor : null;
        var options = new ClipboardOps.Options(false, entities, biomes);
        WorldAccess.Task<Entry> write;
        if (convert) {
            var tile = cache.get(selected);
            if (tile == null || tile.model == null) {
                editor.error = "请先选择可读取的蓝图";
                return;
            }
            var source = tile.model.revision();
            write = ctx -> BlueprintLibrary.convert(ctx, source, file, overwrite);
        } else {
            write = ctx -> BlueprintLibrary.save(ctx, selection, origin, options, file, overwrite);
        }
        editor.run(write, result -> {
            choose(result);
            refresh();
        });
    }

    void close() {
        if (decoding != null) {
            decoding.cancel(false);
        }
        cache.clear();
    }
}
