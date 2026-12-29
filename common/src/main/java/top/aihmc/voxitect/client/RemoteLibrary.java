// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.util.Util;
import top.aihmc.voxitect.protocol.Blueprint;
import top.aihmc.voxitect.protocol.BlueprintFiles;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.LibraryPage;
import top.aihmc.voxitect.protocol.LibraryPage.Row;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.Samples;
import top.aihmc.voxitect.protocol.Sponge;
import top.aihmc.voxitect.protocol.Tool;
import top.aihmc.voxitect.protocol.Transfer;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Tracks a single editor's catalogue, immutable save source and at most one in-flight transfer. */
final class RemoteLibrary {
    record Model(String size, String offset, String format, String icon, Map<Cell, String> cells) {}
    private record Save(String destination, String scope, String path, Row source, Row replace, String hash) {}
    private record LocalPage(LibraryPage page, Map<String, BlueprintFiles.Entry> files) {}

    @FunctionalInterface
    private interface Disk<T> { T run() throws IOException; }

    private final RemoteEditor editor;
    private final BlueprintFiles local;
    private final Blueprint.Limits uploadLimits;
    private final boolean supported;
    private final boolean engine;
    final long maxBytes;
    final long maxCells;
    final int format;
    final String libraryId;

    boolean visible;
    String scope = "local";
    String folder = "";
    boolean all = true;
    String query = "";
    LibraryPage page = LibraryPage.EMPTY;
    Row selected;
    private final Map<String, Model> models = new HashMap<>();
    private Map<String, BlueprintFiles.Entry> entries = Map.of();
    private CompletableFuture<Runnable> job;
    private Runnable next;
    private Transfer transfer;
    private String token;
    private int sent;
    private boolean abortRequested;
    private String requested;
    private Tool afterLoad;
    private Save saving;
    private Save retry;
    private boolean retryServer;
    private boolean retryLocal;
    String serverResult = "";
    String localResult = "";
    String status = "";

    RemoteLibrary(RemoteEditor editor, Message info, Path root) {
        this.editor = editor;
        local = new BlueprintFiles(root);
        supported = info.get("library", "").equals("1");
        engine = Boolean.parseBoolean(info.get("engineLibrary", "false"));
        libraryId = info.get("libraryId", "");
        maxBytes = Long.parseLong(info.get("maxBytes", "16777216"));
        maxCells = Long.parseLong(info.get("maxCells", "262144"));
        format = Integer.parseInt(info.get("format", "3"));
        uploadLimits = editor.allowed("admin") ? Blueprint.Limits.UNLIMITED : new Blueprint.Limits(maxBytes, maxCells);
    }

    private boolean allowed(String name) {
        return supported && editor.active() && editor.allowed("blueprint." + name);
    }

    boolean canBrowse(String source) {
        return switch (source) {
            case "local" -> true;
            case "private", "public" -> allowed("list");
            case "engine" -> engine && allowed("list") && editor.allowed("schematic.list");
            default -> false;
        };
    }

    boolean canRead() {
        return scope.equals("local") || allowed("read") && (!scope.equals("engine") || editor.allowed("schematic.load"));
    }

    boolean canLoad() {
        return supported && editor.allowed("schematic.load") && canRead()
                && (!scope.equals("local") || allowed("upload"));
    }

    boolean canDelete() {
        return selected != null && selected.mine() && allowed("delete")
                && (scope.equals("private") || scope.equals("public") && allowed("publish"));
    }

    boolean canPublish() {
        return allowed("publish") && allowed("save");
    }

    boolean canSave(String destination, boolean fromSelection) {
        boolean fromDisk = fromSelection && scope.equals("local");
        if (fromSelection ? !canRead() : !editor.allowed("schematic.save")
                || !(editor.allowed("clipboard.copy") || editor.allowed("schematic.load"))) return false;
        boolean toLocal = fromDisk || allowed("download");
        boolean toServer = allowed("list") && allowed("save") && (!fromDisk || allowed("upload"));
        return switch (destination) {
            case "local" -> toLocal;
            case "server" -> toServer;
            case "both" -> toLocal && toServer;
            default -> false;
        };
    }

    boolean canRetryLocal() { return retry != null && retryLocal; }
    boolean canRetryServer() { return retry != null && retryServer; }
    boolean transferring() { return transfer != null; }
    boolean ready() { return !editor.busy && !editor.hasDraft() && editor.active(); }
    Model model(Row row) { return row == null ? null : models.get(row.id()); }

    void open(String source) {
        if (!canBrowse(source) || !ready()) return;
        visible = true;
        scope = source;
        folder = "";
        query = "";
        refresh(0);
    }

    void navigate(String path) {
        if (!ready()) return;
        folder = path;
        all = false;
        refresh(0);
    }

    private <T> void disk(Disk<T> task, Consumer<T> finish) {
        editor.busy = true;
        job = CompletableFuture.supplyAsync(() -> {
            try {
                var result = task.run();
                return () -> finish.accept(result);
            } catch (IOException | IllegalArgumentException failure) {
                return () -> failed(failure instanceof FileAlreadyExistsException ? "同名文件已存在，请确认覆盖或更换名称"
                        : failure.getMessage() == null ? "无法读取蓝图" : failure.getMessage());
            }
        }, Util.ioPool());
    }

    void tick() {
        if (!editor.active()) return;
        if (job != null && job.isDone()) {
            var complete = job;
            job = null;
            editor.busy = false;
            complete.join().run();
        } else if (next != null) {
            var action = next;
            next = null;
            editor.busy = false;
            action.run();
        }
    }

    private void defer(Runnable step) {
        editor.busy = true;
        next = step;
    }

    private LocalPage scan(int start, String query, boolean all, String folder) throws IOException {
        var rows = new ArrayList<Row>();
        var mapping = new HashMap<String, BlueprintFiles.Entry>();
        for (var entry : local.entries()) {
            String id = entry.revision();
            rows.add(new Row(id, id, entry.path(), entry.bytes(), "", true));
            mapping.put(id, entry);
        }
        return new LocalPage(LibraryPage.select(rows, start, query, all, folder), mapping);
    }

    void refresh(int start) {
        if (!ready() || !canBrowse(scope)) return;
        page = LibraryPage.EMPTY;
        selected = null;
        models.clear();
        status = "读取中…";
        if (scope.equals("local")) {
            String filter = query;
            String directory = folder;
            boolean recursive = all;
            disk(() -> scan(start, filter, recursive, directory), result -> {
                page = result.page();
                entries = result.files();
                status = "共 " + page.total() + " 项";
            });
        } else {
            editor.send(Op.LIST, Map.of("scope", scope, "start", Integer.toString(start),
                    "all", Boolean.toString(all), "folder", folder, "query", query));
        }
    }

    private BlueprintFiles.Entry file(Row row) {
        var entry = entries.get(row.id());
        if (entry == null || !entry.revision().equals(row.version())) throw new IllegalArgumentException("请刷新本地目录");
        return entry;
    }

    private static Model preview(Blueprint data) {
        var samples = data.model();
        return new Model(data.width() + "," + data.height() + "," + data.length(), data.offset().toString(),
                "Sponge v" + data.format(), samples.values().stream().findFirst().orElse("minecraft:air"), samples);
    }

    void select(Row row) {
        if (!ready() || !page.rows().contains(row)) return;
        if (row.folder()) {
            navigate(row.path());
            return;
        }
        selected = row;
        if (!canRead() || models.containsKey(row.id())) return;
        requested = row.id();
        status = "正在读取模型";
        if (scope.equals("local")) {
            var item = file(row);
            disk(() -> preview(Sponge.read(local.read(item, Blueprint.Limits.UNLIMITED), Blueprint.Limits.UNLIMITED)),
                    this::previewReady);
        } else {
            editor.send(Op.MODEL, row.reference());
        }
    }

    private void previewReady(Model model) {
        models.put(requested, model);
        requested = null;
        status = model.format() + " · " + model.size().replace(",", " × ");
    }

    private boolean addScatter;
    private boolean roadProfile;

    void addToScatter() {
        addScatter = true;
        load(Tool.STAMP);
    }

    void useRoad() {
        roadProfile = true;
        load(Tool.PASTE);
    }

    void load(Tool tool) {
        if (!ready() || selected == null || !canLoad() || !tool.readsClipboard() || !editor.tools.allowed(tool)) return;
        afterLoad = tool;
        if (scope.equals("local")) {
            var item = file(selected);
            disk(() -> {
                byte[] data = local.read(item, uploadLimits);
                Sponge.read(data, uploadLimits);
                return data;
            }, bytes -> upload(bytes, Map.of("purpose", "load")));
        } else {
            editor.send(Op.LOAD, selected.reference());
        }
    }

    void delete() {
        if (ready() && canDelete()) editor.send(Op.DELETE, selected.reference());
    }

    private static boolean localSource(Save save) {
        return save.source() != null && save.source().id().equals(save.source().version());
    }

    private static boolean server(Save save) { return !save.destination().equals("local"); }
    private static boolean disk(Save save) { return !save.destination().equals("server"); }

    boolean canOverwrite(String destination, String target, String name) {
        if (selected == null || !selected.mine()) return false;
        try {
            if (!selected.path().equals(BlueprintFiles.name(name))) return false;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        if (scope.equals("local")) return !destination.equals("server");
        return !destination.equals("local") && scope.equals(target) && canDelete();
    }

    private Save pendingCopy;
    boolean selectionOrigin;

    boolean canCopySelection() {
        return editor.extended && editor.box != null && editor.allowed("clipboard.copy")
                && editor.allowed("schematic.save") && !editor.hasDraft();
    }

    boolean hasReference() {
        return editor.reference != null;
    }

    void saveSelection(String destination, String target, String path, boolean overwrite) {
        if (!ready() || !canCopySelection() || !canSave(destination, false)) return;
        if (overwrite && !canOverwrite(destination, target, path)) return;
        try {
            path = BlueprintFiles.name(path.strip());
        } catch (IllegalArgumentException invalid) {
            status = invalid.getMessage();
            return;
        }
        pendingCopy = new Save(destination, target, path, null, overwrite ? selected : null, "");
        editor.send(Op.COPY, selectionOrigin && hasReference()
                ? Map.of("origin", editor.reference.toString()) : Map.of());
    }

    void save(String destination, String target, String path, boolean fromSelection, boolean overwrite) {
        if (!ready() || !canSave(destination, fromSelection) || fromSelection && selected == null) return;
        if (!destination.equals("local") && !(target.equals("private") || target.equals("public") && canPublish())) return;
        if (overwrite && !canOverwrite(destination, target, path)) {
            status = "请选中同名目标后再确认覆盖";
            return;
        }
        retry = null;
        retryServer = retryLocal = false;
        serverResult = localResult = "";
        startSave(destination, target, path, fromSelection ? selected : null, overwrite ? selected : null, "");
    }

    void retry(boolean localOnly, String newPath) {
        if (!ready() || retry == null || !(localOnly ? retryLocal : retryServer)) return;
        var original = retry;
        startSave(localOnly ? "local" : "server", original.scope(), newPath, original.source(), null, original.hash());
    }

    private void startSave(String destination, String target, String path, Row source, Row replace, String hash) {
        try {
            path = BlueprintFiles.name(path.strip());
        } catch (IllegalArgumentException invalid) {
            status = invalid.getMessage();
            return;
        }
        var action = new Save(destination, target, path, source, replace, hash);
        saving = action;
        if (server(action)) serverResult = "服务器 · 处理中";
        if (disk(action)) localResult = "本地 · 处理中";
        var fields = new HashMap<String, String>();
        fields.put("to", destination);
        if (server(action)) {
            fields.put("scope", target);
            fields.put("path", path);
            if (replace != null && !replace.id().equals(replace.version())) {
                fields.put("replace", replace.id());
                fields.put("previous", replace.version());
            }
        }
        if (!hash.isEmpty()) fields.put("retryHash", hash);
        if (!localSource(action)) {
            if (source != null) fields.putAll(source.reference());
            editor.send(Op.SAVE, fields);
            return;
        }
        var item = entries.get(source.id());
        if (item == null) {
            failed("本地来源已变化，请重新选择");
            return;
        }
        fields.put("to", "server");
        fields.put("purpose", "save");
        disk(() -> {
            var bytes = local.read(item, Blueprint.Limits.UNLIMITED);
            Sponge.read(bytes, Blueprint.Limits.UNLIMITED);
            String digest = Transfer.digest(bytes);
            if (!hash.isEmpty() && !hash.equals(digest)) throw new IOException("本地来源已变化，请重新确认");
            String problem = disk(action) ? write(action, bytes) : "";
            return new LocalSave(bytes, digest, problem);
        }, result -> {
            recordHash(result.hash());
            if (disk(action)) localFinished(result.problem());
            if (server(action)) {
                try {
                    uploadLimits.checkBytes(result.bytes().length);
                    upload(result.bytes(), fields);
                } catch (IllegalArgumentException denied) {
                    failed(denied.getMessage());
                }
            } else {
                saving = null;
            }
        });
    }

    private record LocalSave(byte[] bytes, String hash, String problem) {}

    private String write(Save action, byte[] bytes) {
        var row = action.replace();
        BlueprintFiles.Entry expected = row != null && row.id().equals(row.version())
                ? new BlueprintFiles.Entry(row.path(), row.bytes(), row.version()) : null;
        try {
            local.write(action.path(), bytes, expected);
            return "";
        } catch (FileAlreadyExistsException collision) {
            return "同名文件已存在，请换名或选中后确认覆盖";
        } catch (IOException | IllegalArgumentException rejected) {
            return rejected.getMessage() == null ? "文件不可写" : rejected.getMessage();
        }
    }

    private void recordHash(String hash) {
        retry = new Save(saving.destination(), saving.scope(), saving.path(), saving.source(), null, hash);
    }

    private void localFinished(String failure) {
        retryLocal = !failure.isEmpty();
        localResult = retryLocal ? "本地失败 · " + failure : "本地已保存 · " + saving.path();
        status = localResult;
    }

    private void failed(String reason) {
        status = reason;
        if (saving != null) {
            if (server(saving) && serverResult.endsWith("处理中")) {
                serverResult = "服务器失败 · " + reason;
                retryServer = retry != null;
            }
            if (disk(saving) && localResult.endsWith("处理中")) localFinished(reason);
        }
        saving = null;
        transfer = null;
        addScatter = false;
        roadProfile = false;
        afterLoad = null;
        requested = null;
        token = null;
        next = null;
    }

    private void upload(byte[] bytes, Map<String, String> options) {
        transfer = Transfer.sending(bytes);
        var fields = new HashMap<>(options);
        fields.put("size", Integer.toString(bytes.length));
        fields.put("hash", transfer.hash());
        sent = 0;
        status = "开始上传";
        token = null;
        editor.send(Op.BEGIN, fields);
    }

    private void sendChunk(Message response) {
        if (transfer == null || transfer.receiving()) throw new IllegalArgumentException("上传状态无效");
        if (token == null) token = response.require("token");
        int index = Integer.parseInt(response.require("index"));
        if (!token.equals(response.require("token")) || index != sent || index > transfer.chunks()) {
            throw new IllegalArgumentException("上传会话无效");
        }
        if (index == transfer.chunks()) {
            defer(() -> editor.send(Op.FINISH, Map.of("token", token)));
        } else {
            status = "上传 " + (index + 1) + " / " + transfer.chunks();
            var bytes = transfer.slice(index);
            sent++;
            defer(() -> editor.send(Op.CHUNK, Map.of("token", token, "index", Integer.toString(index)), bytes));
        }
    }

    private void saved(Message response) {
        if (saving == null) throw new IllegalArgumentException("没有待处理的保存任务");
        transfer = null;
        recordHash(response.require("hash"));
        if (server(saving)) {
            retryServer = !Boolean.parseBoolean(response.require("serverOK"));
            serverResult = response.require("server");
            status = serverResult;
        }
        if (disk(saving) && !localSource(saving)) {
            if (response.fields().containsKey("token")) {
                token = response.require("token");
                transfer = Transfer.receiving(Integer.parseInt(response.require("size")),
                        response.require("hash"), uploadLimits);
                download();
                return;
            }
            localFinished(response.get("local", "未能下载"));
        }
        saving = null;
        token = null;
    }

    private void download() {
        if (transfer.next() == transfer.chunks()) {
            defer(() -> editor.send(Op.FINISH, Map.of("token", token)));
        } else {
            status = "下载 " + (transfer.next() + 1) + " / " + transfer.chunks();
            defer(() -> editor.send(Op.ACK, Map.of("token", token, "index", Integer.toString(transfer.next()))));
        }
    }

    private void received() {
        if (transfer == null || !transfer.receiving() || saving == null || !disk(saving)) {
            throw new IllegalArgumentException("下载会话无效");
        }
        var file = transfer;
        var action = saving;
        transfer = null;
        token = null;
        disk(() -> {
            byte[] bytes = file.finish();
            Sponge.read(bytes, uploadLimits);
            return write(action, bytes);
        }, problem -> {
            localFinished(problem);
            saving = null;
        });
    }

    void abort() {
        if (transfer == null) return;
        if (next != null) {
            next = null;
            editor.busy = false;
        }
        if (!editor.busy) editor.send(Op.ABORT, Map.of());
        else abortRequested = true;
    }

    void receive(Message response, Op last) {
        if (last == Op.COPY && pendingCopy != null) {
            var action = pendingCopy;
            pendingCopy = null;
            if (response.op() == Op.STATE && response.get("status", "").startsWith("已复制")) {
                save(action.destination(), action.scope(), action.path(), false, action.replace() != null);
            } else status = editor.status;
            return;
        }
        if (last == null || !switch (last) {
            case SAVE, LOAD, LIST, MODEL, DELETE, CHUNK, ACK, FINISH, ABORT, BEGIN -> true;
            default -> false;
        }) return;
        if (response.op() == Op.ERROR || response.op() == Op.ABORT) {
            abortRequested = false;
            failed(editor.status);
            return;
        }
        if (abortRequested) {
            abortRequested = false;
            if (response.op() == Op.ACK || response.op() == Op.CHUNK) {
                editor.send(Op.ABORT, Map.of());
                return;
            }
        }
        switch (response.op()) {
            case LIST -> {
                if (!scope.equals(response.require("scope"))) throw new IllegalArgumentException("蓝图库来源不一致");
                page = LibraryPage.decode(response);
                status = "共 " + page.total() + " 项";
            }
            case MODEL -> {
                if (!response.require("id").equals(requested)) throw new IllegalArgumentException("蓝图已变化");
                previewReady(new Model(response.require("size"), response.require("offset"),
                        "Sponge v" + response.require("format"), response.require("icon"), Samples.decode(response.data())));
            }
            case LOAD -> {
                transfer = null;
                token = null;
                if (afterLoad != null) {
                    editor.palette.activate(roadProfile ? Tool.ROAD : afterLoad);
                    if (roadProfile) {
                        editor.tools.settings.set("profile", "true");
                        roadProfile = false;
                    }
                    if (addScatter) {
                        addScatter = false;
                        editor.send(Op.COPY, Map.of("scatter", "add"));
                    }
                    editor.tools.reset();
                    afterLoad = null;
                    visible = false;
                }
                status = editor.status = response.require("status");
            }
            case DELETE -> {
                editor.status = response.require("status");
                refresh(0);
            }
            case SAVE -> saved(response);
            case ACK -> sendChunk(response);
            case CHUNK -> {
                if (transfer == null || !response.require("token").equals(token)) {
                    throw new IllegalArgumentException("下载会话无效");
                }
                transfer.append(Integer.parseInt(response.require("index")), response.data());
                download();
            }
            case FINISH -> received();
            default -> throw new IllegalArgumentException("蓝图库响应与请求不一致");
        }
    }
}
