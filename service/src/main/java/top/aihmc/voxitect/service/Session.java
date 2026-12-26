package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

final class Session {
    final Object connection;
    final String world;
    final long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    final String server;
    Set<String> grants;
    long revision;
    long sequence;
    Message last;
    boolean opened;
    Selection selection;
    Draft draft;

    Session(Peer peer, String server, Set<String> grants) {
        connection = peer.connection();
        world = peer.dimension();
        this.server = server;
        this.grants = grants;
    }

    boolean current(Peer peer) {
        return connection == peer.connection() && world.equals(peer.dimension());
    }

    Message reply(Op op, String status) {
        return Message.of(op, sequence, id, revision, Map.of("status", status));
    }

    Message info(Peer peer, Op op, String status) {
        var fields = new HashMap<String, String>();
        fields.put("instance", server);
        fields.put("server", peer.platform());
        fields.put("engine", peer.engine());
        fields.put("world", world);
        fields.put("minY", Integer.toString(peer.actor().getWorld().getMinY()));
        fields.put("maxY", Integer.toString(peer.actor().getWorld().getMaxY()));
        fields.put("frame", Integer.toString(Message.LIMIT));
        fields.put("grants", String.join(",", grants));
        fields.put("status", status);
        if (selection != null) selection.describe(fields);
        return Message.of(op, sequence, id, revision, fields);
    }

    void require(String action) {
        if (!grants.contains(action)) throw new IllegalArgumentException("没有此操作的权限");
    }

    Selection requireSelection() {
        if (selection == null) throw new IllegalStateException("请先选择区域");
        return selection;
    }

    private void invalidateDraft() {
        draft = null;
        revision++;
    }

    Message state(Op op, String status) {
        var fields = new HashMap<String, String>();
        fields.put("status", status);
        fields.put("snapshot", "true");
        if (selection != null) selection.describe(fields);
        if (draft == null) return Message.of(op, sequence, id, revision, fields);
        fields.put("tool", draft.tool);
        fields.put("changes", Integer.toString(draft.after.size()));
        return new Message(op, sequence, id, revision, fields, draft.samples());
    }

    private Message materials(Message request) {
        var registry = Engine.materials();
        int start = Integer.parseInt(request.get("start", "0"));
        if (start < 0 || start > registry.size()) throw new IllegalArgumentException("材料分页无效");
        int end = Math.min(registry.size(), start + 96);
        return Message.of(Op.MATERIALS, sequence, id, revision, Map.of(
                "items", String.join("\n", registry.subList(start, end)),
                "start", Integer.toString(start), "total", Integer.toString(registry.size())));
    }

    private Message analyze(Engine engine) {
        require("analysis.distr");
        var totals = new TreeMap<String, Integer>();
        var selected = requireSelection();
        selected.visit(p -> {
            engine.peer.check(p);
            var block = engine.peer.actor().getWorld().getBlock(Engine.vector(p));
            totals.merge(block.getBlockType().getId(), 1, Integer::sum);
        });
        var lines = new StringBuilder();
        totals.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(32)
                .forEach(entry -> lines.append(entry.getKey()).append(" × ").append(entry.getValue()).append('\n'));
        return Message.of(Op.ANALYZE, sequence, id, revision, Map.of("status",
                selected.size() + " 格 · " + totals.size() + " 种方块", "distribution", lines.toString()));
    }

    private Message operate(Engine engine, Message request) {
        if (request.op() == Op.OPEN) {
            opened = true;
            selection = Selection.read(engine);
            invalidateDraft();
            return info(engine.peer, Op.STATE, "已连接");
        }
        if (!opened) return reply(Op.ERROR, "请先打开编辑器");
        if (request.op() == Op.MATERIALS) return materials(request);
        engine.requireCurrentWorld();
        var current = Selection.read(engine);
        if (!Objects.equals(selection, current)) {
            selection = current;
            invalidateDraft();
            return state(Op.STATE, "WorldEdit 选区已变更，已刷新");
        }
        return switch (request.op()) {
            case SELECT -> {
                selection = Selection.select(engine, this, request);
                invalidateDraft();
                yield state(Op.STATE, "已选择 " + selection.size() + " 格");
            }
            case CLEAR -> {
                Selection.clear(engine);
                selection = null;
                invalidateDraft();
                yield state(Op.STATE, "已取消选择");
            }
            case ANALYZE -> analyze(engine);
            case SAMPLE -> {
                if (!grants.contains("region.set") && !grants.contains("region.replace")) require("analysis.distr");
                var point = Cell.parse(request.require("p"));
                engine.peer.check(point);
                var value = engine.peer.actor().getWorld().getBlock(Engine.vector(point)).getAsString();
                yield Message.of(Op.SAMPLE, sequence, id, revision, Map.of("block", value, "status", "取样 · " + value));
            }
            case PREVIEW -> {
                var next = Draft.fill(engine, this, request);
                draft = next;
                revision++;
                yield state(Op.STATE, "预览 " + draft.after.size() + " 格 · Enter 确认");
            }
            case CONFIRM -> {
                if (draft == null) throw new IllegalStateException("没有待确认的预览");
                var pending = draft;
                invalidateDraft();
                yield state(Op.RESULT, pending.confirm(engine, this));
            }
            case CANCEL -> {
                invalidateDraft();
                yield state(Op.STATE, "已取消预览");
            }
            case UNDO, REDO -> {
                if (draft != null) throw new IllegalStateException("请先确认或取消当前预览");
                boolean redo = request.op() == Op.REDO;
                require(redo ? "redo" : "undo");
                revision++;
                yield state(Op.RESULT, engine.history(redo));
            }
            case STATUS -> state(Op.STATE, "已刷新");
            default -> reply(Op.ERROR, "服务端不支持此操作");
        };
    }

    Message handle(Peer peer, Message request) {
        return Engine.run(peer, engine -> operate(engine, request));
    }
}
