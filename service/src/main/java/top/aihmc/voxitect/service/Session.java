// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.api.tool.ToolContext;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSpec;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.protocol.Conflicts;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.PathPoints;
import top.aihmc.voxitect.protocol.Tool;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

final class Session {
    final Endpoint host;
    final Object connection;
    final String world;
    final long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    final String server;
    Set<String> grants;
    long revision;
    long sequence;
    Message last;
    boolean opened;
    boolean liveReview;
    Selection selection;
    Draft draft;
    Strokes strokes = new Strokes();
    private record SavedDraft(Draft draft, Strokes strokes, Selection selection) {}
    private final Map<Integer, SavedDraft> shelf = new java.util.LinkedHashMap<>();
    private int nextDraft;
    ServerLibrary library;
    boolean libraryChanged;
    final History history;
    final Scatter scatter = new Scatter();

    Session(Endpoint host, Peer peer, String server, Set<String> grants) {
        this.host = host;
        connection = peer.connection();
        world = peer.dimension();
        this.server = server;
        this.grants = grants;
        library = new ServerLibrary(this, peer, host.config);
        history = new History(host.reversals.computeIfAbsent(peer.id(), ignored -> new Reversals()));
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
        fields.put(Construction.FEATURE, "1");
        fields.put(Tool.FEATURE, "1");
        if (host.tools != null && peer.permission().test("tools.edit")) {
            String tools = ToolRegistry.HOST.offer(new ToolContext(ToolSpec.Mode.REMOTE, grants));
            if (!tools.isEmpty()) fields.put(ToolRegistry.FEATURE, tools);
        }
        fields.put("grants", String.join(",", grants));
        library.describe(fields);
        fields.put("status", status);
        if (selection != null) selection.describe(fields);
        return selectionState(op, fields);
    }

    private Message selectionState(Op op, Map<String, String> fields) {
        if (selection == null || selection.members() == null) return Message.of(op, sequence, id, revision, fields);
        return new Message(op, sequence, id, revision, fields,
                PathPoints.encode(selection.members().stream().limit(PathPoints.LIMIT).toList()));
    }

    void require(String action) {
        if (!grants.contains(action)) throw new IllegalArgumentException("没有此操作的权限");
    }

    Selection requireSelection() {
        if (selection == null) throw new IllegalStateException("请先选择区域");
        return selection;
    }

    private void invalidateDraft() {
        strokes.clear();
        draft = null;
        revision++;
    }

    Message review(Peer peer) {
        if (libraryChanged) {
            var fields = new HashMap<String, String>();
            library.describe(fields);
            libraryChanged = false;
            return Message.of(Op.STATUS, 0, id, revision, fields);
        }
        if (!liveReview || draft == null) return null;
        return Engine.run(peer, engine -> {
            var markers = draft.review(engine, this);
            if (markers == null) return null;
            var fields = new HashMap<String, String>();
            markers.describe(fields);
            return Message.of(Op.STATUS, 0, id, revision, fields);
        });
    }

    Message state(Op op, String status) {
        return state(op, status, draft == null ? Conflicts.NONE : draft.markers());
    }

    Message state(Op op, String status, Conflicts markers) {
        var fields = new HashMap<String, String>();
        if (liveReview && markers.total() > 0) markers.describe(fields);
        fields.put("status", status);
        fields.put("snapshot", "true");
        fields.put("shelf", shelf.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue().draft.tool
                + ":" + e.getValue().draft.size()).collect(java.util.stream.Collectors.joining(",")));
        if (selection != null) selection.describe(fields);
        if (draft == null) return selectionState(op, fields);
        fields.put("cursor", Integer.toString(strokes.cursor()));
        fields.put("steps", Integer.toString(strokes.size()));
        fields.put("tool", draft.tool);
        fields.put("changes", Integer.toString(draft.size()));
        if (liveReview && draft.tool.equals("history.reverse")) {
            fields.put("skipped", Integer.toString(draft.skipped.snapshot().total()));
            fields.put("masked", Integer.toString(draft.masked));
        }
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

    private Message shelf(Message request) {
        String action = request.require("shelf");
        if (action.equals("save")) {
            if (draft == null || draft.size() == 0) throw new IllegalStateException("当前没有可暂存的预览");
            int reads = shelf.values().stream().mapToInt(e -> e.draft.before.size()).sum();
            if (shelf.size() >= 8 || reads + draft.before.size() > Selection.MAX_CELLS) {
                throw new IllegalStateException("草稿架已满，请先恢复或丢弃旧草稿");
            }
            shelf.put(++nextDraft, new SavedDraft(draft, strokes, selection));
            strokes = new Strokes();
            draft = null;
        } else {
            int key = Integer.parseInt(request.require("id"));
            var saved = shelf.get(key);
            if (saved == null) throw new IllegalArgumentException("草稿不存在");
            if (action.equals("restore")) {
                if (draft != null) throw new IllegalStateException("请先处理当前预览");
                if (!Objects.equals(selection, saved.selection)) throw new IllegalStateException("请先恢复原选区");
                saved.draft.permissions.forEach(this::require);
                draft = saved.draft;
                strokes = saved.strokes;
            } else if (!action.equals("discard")) throw new IllegalArgumentException("未知草稿操作");
            shelf.remove(key);
        }
        revision++;
        return state(Op.STATE, "草稿架已更新 · " + shelf.size() + " 笔");
    }

    private Message analyze(Engine engine, Message request) {
        require("analysis.distr");
        boolean states = Boolean.parseBoolean(request.get("states", "false"));
        var totals = new TreeMap<String, Integer>();
        var selected = requireSelection();
        selected.visit(p -> {
            engine.peer.check(p);
            var block = engine.peer.actor().getWorld().getBlock(Engine.vector(p));
            totals.merge(states ? block.getAsString() : block.getBlockType().getId(), 1, Integer::sum);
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
        switch (request.op()) {
            case LIST, MODEL, LOAD, SAVE, DELETE, BEGIN, CHUNK, ACK, FINISH, ABORT -> {
                return library.handle(engine, request);
            }
            default -> {
                if (library.reserved() != 0) throw new IllegalStateException("蓝图传输进行中");
            }
        }
        var current = Selection.read(engine);
        if (!Objects.equals(selection, current)) {
            selection = current;
            invalidateDraft();
            return state(Op.STATE, "WorldEdit 选区已变更，已刷新");
        }
        return switch (request.op()) {
            case TOOL -> {
                if (host.tools == null) throw new IllegalStateException("服务端未启用扩展工具");
                if (draft != null) throw new IllegalStateException("请先处理当前预览");
                host.checkIdle(world, null);
                yield host.tools.handle(engine, request, ToolSpec.Mode.REMOTE);
            }
            case SELECT -> {
                if (draft != null) throw new IllegalStateException("请先处理当前预览");
                selection = request.fields().containsKey("tool")
                        ? Shapes.apply(engine, this, request) : Selection.select(engine, this, request);
                invalidateDraft();
                yield state(Op.STATE, "已选择 " + selection.size() + " 格");
            }
            case CLEAR -> {
                Selection.clear(engine);
                selection = null;
                invalidateDraft();
                yield state(Op.STATE, "已取消选择");
            }
            case ANALYZE -> analyze(engine, request);
            case SAMPLE -> {
                if (!grants.contains("region.set") && !grants.contains("region.replace")) require("analysis.distr");
                var point = Cell.parse(request.require("p"));
                engine.peer.check(point);
                var value = engine.peer.actor().getWorld().getBlock(Engine.vector(point)).getAsString();
                yield Message.of(Op.SAMPLE, sequence, id, revision, Map.of("block", value, "status", "取样 · " + value));
            }
            case COPY -> {
                if (draft != null) throw new IllegalStateException("请先处理当前预览");
                if (request.fields().containsKey("scatter")) yield scatter.handle(engine, this, request);
                if (request.fields().containsKey("inspect")) {
                    if (!grants.contains("clipboard.copy")) require("clipboard.paste");
                    var holder = Clipboards.current(engine);
                    library.checkClipboard(holder);
                    var clip = holder.getClipboard();
                    yield reply(Op.COPY, "剪贴板 " + clip.getDimensions() + " · 原点 " + clip.getOrigin()
                            + " · 实体 " + clip.getEntities().size() + (clip.hasBiomes() ? " · 含群系" : ""));
                }
                Clipboards.copy(engine, this, request);
                revision++;
                yield state(Op.STATE, "已复制 " + selection.size() + " 格至 WorldEdit 剪贴板");
            }
            case PREVIEW -> {
                draft = preview(engine, request);
                revision++;
                yield state(Op.STATE, "预览 " + draft.size() + " 格 · Enter 确认" + draft.detail);
            }
            case STEP -> {
                draft = strokes.move(engine, Boolean.parseBoolean(request.get("redo", "false")));
                revision++;
                yield state(Op.STATE, "预览第 " + strokes.cursor() + " / " + strokes.size() + " 笔");
            }
            case CONFIRM -> {
                if (draft == null) throw new IllegalStateException("没有待确认的预览");
                host.checkIdle(world, draft.before.keySet());
                var pending = draft;
                invalidateDraft();
                yield pending.confirm(engine, this);
            }
            case CANCEL -> {
                invalidateDraft();
                yield state(Op.STATE, "已取消预览");
            }
            case HISTORY -> history.handle(engine, this, request);
            case UNDO, REDO -> {
                if (draft != null) throw new IllegalStateException("请先确认或取消当前预览");
                host.checkIdle(world, null);
                boolean redo = request.op() == Op.REDO;
                require(redo ? "redo" : "undo");
                revision++;
                yield state(Op.RESULT, engine.history(redo));
            }
            case STATUS -> request.fields().containsKey("shelf") ? shelf(request) : state(Op.STATE, "已刷新");
            default -> reply(Op.ERROR, "服务端不支持此操作");
        };
    }

    private Draft preview(Engine engine, Message request) {
        String tool = request.require("tool");
        if (draft != null && strokes.size() == 0) throw new IllegalStateException("请先处理当前预览");
        if (Construction.WALL.equals(tool) || Construction.PRISM.equals(tool)) {
            if (draft != null) throw new IllegalStateException("请先确认或取消当前笔迹");
            require(Construction.WALL.equals(tool) ? "region.walls" : "region.set");
            var plan = Construction.decode(request);
            for (var point : plan.points()) engine.peer.check(point);
            var material = engine.parse(request.require("block"));
            var result = new Draft(engine, tool, Set.of(plan.permission()));
            for (var cell : plan.blocks()) result.put(engine, cell, material);
            return result;
        }
        if (tool.equals("region.set") || tool.equals("region.replace")) {
            if (draft != null) throw new IllegalStateException("请先确认或取消当前笔迹");
            return Draft.fill(engine, this, request);
        }
        var gesture = Gesture.read(engine, this, request);
        if (draft != null && !gesture.tool().stroke()) throw new IllegalStateException("请先处理当前笔迹");
        var action = gesture.tool();
        if (action == Tool.STAMP && gesture.flag("layout")) return scatter.preview(engine, this, gesture);
        if (action.extended() || gesture.flag(Tool.FEATURE)) {
            if (action == Tool.STACK && gesture.points().isEmpty()) throw new IllegalArgumentException("请指定堆叠方向");
            if (action.group == Tool.Group.DRAW || action.group == Tool.Group.BRUSH
                    || action.group == Tool.Group.TERRAIN || action.pathEditor()) {
                var plan = new BlockPlan(engine, this, gesture);
                Draft result = switch (action.group) {
                    case DRAW -> BuildOps.preview(plan, gesture);
                    case BRUSH, TERRAIN -> BrushOps.preview(plan, gesture);
                    case PATH -> PathOps.preview(plan, gesture);
                    default -> throw new IllegalArgumentException("此工具不支持预览");
                };
                return action.stroke() ? strokes.append(engine, result) : result;
            }
        }
        if (gesture.tool().group == Tool.Group.CLIPBOARD || gesture.tool().readsClipboard()
                || gesture.tool() == Tool.STACK) {
            return Clipboards.prepare(engine, this, gesture);
        }
        var next = gesture.tool().group == Tool.Group.ADVANCED
                ? Advanced.plan(engine, this, gesture) : new Painting(engine, this, gesture).plan();
        return gesture.tool().stroke() ? strokes.append(engine, next) : next;
    }

    Message handle(Peer peer, Message request) {
        return Engine.run(peer, engine -> operate(engine, request));
    }
}
