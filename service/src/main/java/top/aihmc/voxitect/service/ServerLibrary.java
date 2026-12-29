// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.session.ClipboardHolder;
import top.aihmc.voxitect.protocol.Blueprint;
import top.aihmc.voxitect.protocol.BlueprintFiles;
import top.aihmc.voxitect.protocol.LibraryPage;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.Samples;
import top.aihmc.voxitect.protocol.Sponge;
import top.aihmc.voxitect.protocol.Transfer;
import top.aihmc.voxitect.service.LibraryStore.Stored;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.WeakReference;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Operations for one live editor session. Files, compression and NBT parsing use the platform I/O pool. */
final class ServerLibrary {
    private record Source(byte[] bytes, Blueprint data, Stored entry) {}
    private record Page(LibraryPage page, Map<String, Stored> references) {}
    private record Destination(String scope, String name, Stored expected, boolean server, boolean local,
                               String retryHash) {}
    private record Saved(Source source, Stored stored, String failure, String hash) {}
    record Binding(WeakReference<ClipboardHolder> holder, Stored entry, long bytes, int volume, String world) {}

    @FunctionalInterface
    private interface Work<T> {
        T run() throws IOException;
    }

    private final Session session;
    private final UUID player;
    private final boolean fawe;
    private final LibraryStore files;
    private final Blueprint.Limits limits;
    private final Map<String, Stored> references = new LinkedHashMap<>();
    private Transfer transfer;
    private String token;
    private Message upload;
    private int sent;

    ServerLibrary(Session session, Peer peer, LibraryConfig config) {
        this(session, peer.id(), peer.engine().startsWith("FastAsyncWorldEdit "), config);
    }

    private ServerLibrary(Session session, UUID player, boolean fawe, LibraryConfig config) {
        this.session = session;
        this.player = player;
        this.fawe = fawe;
        limits = config.limits(session.grants.contains("admin"));
        files = new LibraryStore(config, player, engineFolder(config));
    }

    ServerLibrary reconfigured(LibraryConfig next) {
        return new ServerLibrary(session, player, fawe, next);
    }

    private LibraryStore.EngineFolder engineFolder(LibraryConfig config) {
        if (!config.engineReadOnly() || !session.grants.containsAll(Set.of("schematic.list", "blueprint.list"))) {
            return null;
        }
        var we = WorldEdit.getInstance();
        boolean personal = false;
        if (fawe) {
            try {
                var type = Class.forName("com.fastasyncworldedit.core.configuration.Settings");
                var paths = type.getField("PATHS").get(type.getMethod("settings").invoke(null));
                personal = paths.getClass().getField("PER_PLAYER_SCHEMATICS").getBoolean(paths);
            } catch (ReflectiveOperationException unsupported) {
                System.getLogger("Voxitect").log(System.Logger.Level.WARNING, "Cannot verify FAWE directories", unsupported);
                return null;
            }
        }
        return new LibraryStore.EngineFolder(we.getWorkingDirectoryPath(we.getConfiguration().saveDir),
                personal, session.grants.contains("schematic.load.other"));
    }

    void describe(Map<String, String> fields) {
        fields.put("library", "1");
        fields.put("engineLibrary", Boolean.toString(files.engine() != null));
        fields.put("maxBytes", Long.toString(files.config().standard().bytes()));
        fields.put("maxCells", Long.toString(files.config().standard().cells()));
        fields.put("format", Integer.toString(BlueprintClipboard.format()));
        fields.put("dataVersion", Integer.toString(BlueprintClipboard.dataVersion()));
        fields.put("libraryId", session.server);
    }

    long reserved() {
        if (transfer != null && transfer.expired()) abort();
        return transfer == null ? 0 : transfer.total();
    }

    private void begin(Transfer next) {
        if (reserved() != 0) throw new IllegalStateException("已有进行中的蓝图传输");
        session.host.reserve(next.total());
        transfer = next;
        token = UUID.randomUUID().toString();
        sent = 0;
    }

    private void abort() {
        transfer = null;
        upload = null;
        token = null;
        sent = 0;
    }

    private Message reply(Op op, Map<String, String> fields, byte[] bytes) {
        return new Message(op, session.sequence, session.id, session.revision, fields, bytes);
    }

    private static String failure(Throwable error) {
        if (error instanceof java.util.concurrent.CompletionException) error = error.getCause();
        if (error instanceof UncheckedIOException io) error = io.getCause();
        if (error instanceof FileAlreadyExistsException) return "同名蓝图已存在，请选中后确认覆盖或更换名称";
        if (error instanceof FileSystemException) return "文件不可用或无权访问，请刷新后检查目录";
        if (error instanceof IOException || error instanceof IllegalArgumentException || error instanceof IllegalStateException) {
            var reason = error.getMessage();
            if (reason != null && !reason.isBlank() && reason.length() <= 512) return reason;
            return "蓝图数据损坏或不受支持";
        }
        System.getLogger("Voxitect").log(System.Logger.Level.ERROR, "Blueprint operation failed", error);
        return "蓝图处理失败，请检查服务端日志";
    }

    private <T> Message queue(Engine engine, Work<T> job, Function<T, Message> complete) {
        var peer = engine.peer;
        return session.host.submit(peer, session, Set.of(), peer.jobs().files(), () -> {
            try {
                return job.run();
            } catch (IOException invalid) {
                throw new UncheckedIOException(invalid);
            }
        }, (value, error) -> {
            if (error != null) return session.reply(Op.ERROR, failure(error));
            if (!session.host.authorized(peer, session)) return session.reply(Op.INVALIDATE, "蓝图库权限或连接已改变");
            return Engine.run(peer, current -> {
                current.requireCurrentWorld();
                return complete.apply(value);
            });
        }, "正在处理蓝图");
    }

    private Stored reference(String id, String version) {
        var entry = references.get(id);
        if (entry == null || !entry.entry().revision().equals(version)) {
            throw new IllegalArgumentException("蓝图引用已失效，请重新选择");
        }
        return entry;
    }

    private Stored entry(Message request) {
        return reference(request.require("id"), request.require("version"));
    }

    private void authorizeRead(Stored file) {
        session.require("blueprint.read");
        if (file.scope().equals("engine")) {
            if (files.engine() == null) throw new IllegalArgumentException("原引擎目录未授权");
            session.require("schematic.list");
            session.require("schematic.load");
        }
    }

    private Source read(Stored file) throws IOException {
        var bytes = files.read(file, limits);
        return new Source(bytes, Sponge.read(bytes, limits), file);
    }

    private Page page(Message request) throws IOException {
        var entries = files.entries(request.require("scope"));
        var candidates = new HashMap<String, Stored>();
        var rows = new ArrayList<LibraryPage.Row>();
        for (var item : entries) {
            String id = UUID.randomUUID().toString();
            candidates.put(id, item);
            boolean mine = player.equals(item.author());
            String owner = item.author() == null ? "" : item.author().toString().substring(0, 8);
            rows.add(new LibraryPage.Row(id, item.entry().revision(), item.entry().path(), item.entry().bytes(), owner, mine));
        }
        var page = LibraryPage.select(rows, Integer.parseInt(request.get("start", "0")), request.get("query", ""),
                Boolean.parseBoolean(request.get("all", "true")), request.get("folder", ""));
        var found = new HashMap<String, Stored>();
        for (var row : page.rows()) if (!row.folder()) found.put(row.id(), candidates.get(row.id()));
        return new Page(page, found);
    }

    private void register(String id, Stored file) {
        if (references.size() >= 128) references.remove(references.keySet().iterator().next());
        references.put(id, file);
    }

    private Message list(Engine engine, Message request) {
        session.require("blueprint.list");
        return queue(engine, () -> page(request), result -> {
            result.references().forEach(this::register);
            var fields = result.page().encode();
            fields.put("scope", request.require("scope"));
            return reply(Op.LIST, fields, new byte[0]);
        });
    }

    private Message model(Engine engine, Message request) {
        var file = entry(request);
        authorizeRead(file);
        return queue(engine, () -> {
            var source = read(file);
            var data = source.data();
            var fields = new HashMap<>(Map.of("id", request.require("id"), "version", file.entry().revision(),
                    "format", Integer.toString(data.format()), "dataVersion", Integer.toString(data.dataVersion()),
                    "size", data.width() + "," + data.height() + "," + data.length(),
                    "offset", data.offset().toString(), "hash", Transfer.digest(source.bytes())));
            var samples = data.model();
            fields.put("icon", samples.values().stream().findFirst().orElse("minecraft:air"));
            return Map.entry(fields, Samples.encode(samples));
        }, result -> reply(Op.MODEL, result.getKey(), result.getValue()));
    }

    private void verify(Stored file) {
        authorizeRead(file);
        try {
            files.verify(file);
        } catch (IOException stale) {
            throw new IllegalStateException("蓝图已变化，请重新加载", stale);
        }
    }

    void checkClipboard(ClipboardHolder holder) {
        var binding = session.host.clipboards.get(player);
        if (binding == null || binding.holder().get() != holder) return;
        checkBinding(binding);
    }

    void checkBinding(Binding binding) {
        if (!session.world.equals(binding.world())) throw new IllegalStateException("请在当前世界重新加载蓝图");
        session.require("schematic.load");
        limits.checkBytes(binding.bytes());
        if (binding.volume() > limits.cells()) throw new IllegalArgumentException("当前蓝图超过服务器体积限制");
        if (binding.entry() != null) verify(binding.entry());
        else session.require("blueprint.upload");
    }

    private Message load(Engine engine, Source source) {
        session.require("schematic.load");
        if (source.entry() != null) verify(source.entry());
        var palette = BlueprintClipboard.resolve(engine, source.data());
        var holder = BlueprintClipboard.create(source.data(), palette);
        engine.local.setClipboard(holder);
        session.host.clipboards.put(player, new Binding(new WeakReference<>(holder), source.entry(),
                source.bytes().length, source.data().volume(), session.world));
        session.revision++;
        return session.reply(Op.LOAD, "已加载 " + source.data().volume() + " 格至 WorldEdit 剪贴板");
    }

    private Destination destination(Message request) {
        String target = request.get("to", "server");
        boolean local = target.equals("local") || target.equals("both");
        boolean server = target.equals("server") || target.equals("both");
        if (!local && !server) throw new IllegalArgumentException("保存位置无效");
        if (local) session.require("blueprint.download");
        String scope = request.get("scope", "private");
        String name = "";
        Stored expected = null;
        if (server) {
            session.require("blueprint.save");
            if (scope.equals("public")) session.require("blueprint.publish");
            else if (!scope.equals("private")) throw new IllegalArgumentException("只能写入个人库或公共库");
            name = BlueprintFiles.name(request.require("path"));
            if (request.fields().containsKey("replace")) {
                session.require("blueprint.delete");
                expected = reference(request.require("replace"), request.require("previous"));
                if (!scope.equals(expected.scope()) || !player.equals(expected.author()) || !name.equals(expected.entry().path())) {
                    throw new IllegalArgumentException("只能覆盖本人已确认的蓝图");
                }
            }
        }
        return new Destination(scope, name, expected, server, local, request.get("retryHash", ""));
    }

    private Saved save(Source source, Destination target) throws IOException {
        String hash = Transfer.digest(source.bytes());
        if (!target.retryHash().isEmpty() && !target.retryHash().equals(hash)) {
            throw new IOException("来源已变化，请重新确认保存");
        }
        Stored stored = null;
        String problem = "";
        if (target.server()) {
            try {
                stored = files.save(target.scope(), target.name(), source.bytes(), target.expected());
            } catch (IOException rejected) {
                problem = failure(rejected);
            }
        }
        return new Saved(source, stored, problem, hash);
    }

    private Message saved(Destination target, Saved saved) {
        var fields = new HashMap<String, String>();
        fields.put("hash", saved.hash());
        fields.put("serverOK", Boolean.toString(saved.stored() != null));
        if (saved.stored() != null) {
            var file = saved.stored();
            String id = UUID.randomUUID().toString();
            register(id, file);
            fields.put("id", id);
            fields.put("version", file.entry().revision());
            fields.put("server", "服务器已保存 · " + file.entry().path());
        } else if (target.server()) {
            fields.put("server", "服务器保存失败 · " + saved.failure());
        }
        if (target.local()) {
            try {
                begin(Transfer.sending(saved.source().bytes()));
                fields.put("token", token);
                fields.put("size", Integer.toString(transfer.total()));
                fields.put("local", "准备下载");
            } catch (IllegalStateException unavailable) {
                fields.put("local", "无法下载 · " + unavailable.getMessage());
            }
        }
        fields.put("status", fields.getOrDefault("server", fields.getOrDefault("local", "")));
        return reply(Op.SAVE, fields, new byte[0]);
    }

    private Message save(Engine engine, Message request) {
        var target = destination(request);
        Work<Source> source;
        if (request.fields().containsKey("id")) {
            var file = entry(request);
            authorizeRead(file);
            source = () -> read(file);
        } else {
            session.require("schematic.save");
            var holder = Clipboards.current(engine);
            checkClipboard(holder);
            if (!session.grants.contains("clipboard.copy") && !session.grants.contains("schematic.load")) {
                throw new IllegalArgumentException("请先获得复制或加载蓝图的权限");
            }
            var data = BlueprintClipboard.capture(holder, limits);
            source = () -> new Source(Sponge.write(data, data.format(), limits), data, null);
        }
        return queue(engine, () -> save(source.run(), target), result -> saved(target, result));
    }

    private Message delete(Engine engine, Message request) {
        session.require("blueprint.delete");
        var file = entry(request);
        if (file.scope().equals("public")) session.require("blueprint.publish");
        return queue(engine, () -> {
            files.delete(file);
            return file;
        }, removed -> {
            references.values().removeIf(removed::equals);
            return session.reply(Op.DELETE, "已删除 " + file.entry().path());
        });
    }

    private Message startUpload(Message request) {
        session.require("blueprint.upload");
        if (request.get("purpose", "").equals("load")) session.require("schematic.load");
        else if (request.get("purpose", "").equals("save") && request.get("to", "server").equals("server")) {
            destination(request);
        } else {
            throw new IllegalArgumentException("上传目标无效");
        }
        begin(Transfer.receiving(Integer.parseInt(request.require("size")), request.require("hash"), limits));
        upload = request;
        return reply(Op.ACK, Map.of("token", token, "index", "0"), new byte[0]);
    }

    private Message fragment(Engine engine, Message request) {
        if (reserved() == 0 || !token.equals(request.require("token"))) {
            throw new IllegalArgumentException("蓝图传输已过期");
        }
        if (transfer.receiving()) session.require("blueprint.upload");
        else session.require("blueprint.download");
        if (request.op() == Op.CHUNK) {
            transfer.append(Integer.parseInt(request.require("index")), request.data());
            return reply(Op.ACK, Map.of("token", token, "index", Integer.toString(transfer.next())), new byte[0]);
        }
        if (request.op() == Op.ACK) {
            int index = Integer.parseInt(request.require("index"));
            if (index != sent) throw new IllegalArgumentException("下载顺序无效");
            byte[] part = transfer.slice(index);
            sent++;
            return reply(Op.CHUNK, Map.of("token", token, "index", Integer.toString(index)), part);
        }
        var current = transfer;
        var original = upload;
        int downloaded = sent;
        abort();
        if (!current.receiving()) {
            if (downloaded != current.chunks()) throw new IllegalArgumentException("下载尚未完成");
            return session.reply(Op.FINISH, "服务器传输完成");
        }
        Work<Source> source = () -> {
            byte[] bytes = current.finish();
            return new Source(bytes, Sponge.read(bytes, limits), null);
        };
        if (original.require("purpose").equals("load")) {
            session.require("schematic.load");
            return queue(engine, source, result -> load(engine, result));
        }
        var target = destination(original);
        return queue(engine, () -> save(source.run(), target), result -> saved(target, result));
    }

    Message handle(Engine engine, Message request) {
        if (session.draft != null) throw new IllegalStateException("请先确认或取消当前预览");
        if (request.op() == Op.ABORT) {
            abort();
            return session.reply(Op.ABORT, "已取消传输");
        }
        if (request.op() == Op.CHUNK || request.op() == Op.ACK || request.op() == Op.FINISH) {
            try {
                return fragment(engine, request);
            } catch (IllegalArgumentException | IllegalStateException rejected) {
                abort();
                throw rejected;
            }
        }
        if (reserved() != 0) throw new IllegalStateException("请等待传输结束或取消传输");
        return switch (request.op()) {
            case LIST -> list(engine, request);
            case MODEL -> model(engine, request);
            case LOAD -> {
                var file = entry(request);
                authorizeRead(file);
                session.require("schematic.load");
                yield queue(engine, () -> read(file), source -> load(engine, source));
            }
            case SAVE -> save(engine, request);
            case DELETE -> delete(engine, request);
            case BEGIN -> startUpload(request);
            default -> throw new IllegalArgumentException("无效的蓝图操作");
        };
    }
}
