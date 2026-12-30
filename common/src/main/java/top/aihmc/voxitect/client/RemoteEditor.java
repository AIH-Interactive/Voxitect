// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.api.tool.ToolContext;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSpec;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.protocol.Conflicts;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.PathPoints;
import top.aihmc.voxitect.protocol.Samples;
import top.aihmc.voxitect.protocol.Tool;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Game-thread state. No WorldEdit, server-side or loader classes are reachable through this API. */
public final class RemoteEditor {
    final EditorCamera camera = new EditorCamera();
    final RemoteGizmo gizmo = new RemoteGizmo();
    final RemoteScatter scatter = new RemoteScatter();
    final RemoteSettings materialOptions = new RemoteSettings();
    final RemoteScene scene;
    Cell reference;
    boolean analyzeStates;
    String shelf = "";
    final RemoteTools tools = new RemoteTools(this);
    final RemotePalette palette = new RemotePalette(this);
    boolean showGuides = true;
    RemoteLibrary library;
    private final java.nio.file.Path localRoot;
    private Message librarySettings;
    final RemoteHistory timeline = new RemoteHistory(this);
    List<Cell> members = List.of();
    int cursor;
    int steps;
    private Op lastOp;
    private Boolean pointStep;
    final Set<String> materials = new HashSet<>();
    boolean materialsReady;
    Cell.Bounds box;
    Cell.Bounds dragging;
    Cell hover;
    Cell anchor;
    long volume;
    boolean composite;
    String block = "minecraft:stone";
    String from = "minecraft:air";
    String distribution = "";
    String preview = "";
    int changes;
    Conflicts conflicts = Conflicts.NONE;
    int skipped;
    int masked;
    Map<Cell, String> samples = Map.of();
    private boolean sampleFilter;
    final boolean extended;
    final boolean construction;
    final ToolPalette extensions;
    final String server;
    final String dimension;
    final String engine;
    final long session;
    private final BooleanSupplier current;
    private final Consumer<Message> sender;
    private long sequence;
    private Set<String> permissions;
    boolean hideSelf = true;
    String status = "已连接";
    long revision;
    boolean busy;

    public RemoteEditor(Message state, BooleanSupplier current, Consumer<Message> sender, java.nio.file.Path localRoot) {
        this(state, current, sender, localRoot, state.require("server"));
    }

    public RemoteEditor(Message state, BooleanSupplier current, Consumer<Message> sender,
                        java.nio.file.Path localRoot, String address) {
        this.current = current;
        this.localRoot = localRoot;
        this.sender = sender;
        session = state.session();
        sequence = state.request();
        server = state.require("server");
        dimension = state.require("world");
        engine = state.require("engine");
        var key = java.util.UUID.nameUUIDFromBytes((address + "/" + server + "/" + dimension)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        scene = new RemoteScene(this, WorkspaceFiles.preferences(localRoot.toAbsolutePath().resolveSibling("remote").resolve(key.toString())));
        scene.load();
        extended = state.get(Tool.FEATURE, "").equals("1");
        construction = state.get(Construction.FEATURE, "").equals("1");
        permissions = permissions(state);
        extensions = new ToolPalette(ToolRegistry.HOST, new ToolContext(ToolSpec.Mode.REMOTE, permissions),
                state.get(ToolRegistry.FEATURE, ""));
        extensions.sender = message -> send(Op.TOOL, message.fields());
        library = new RemoteLibrary(this, state, localRoot);
        revision = state.revision();
        snapshot(state);
    }

    private static Set<String> permissions(Message message) {
        var grants = message.get("grants", "");
        return grants.isEmpty() ? Set.of() : Set.copyOf(java.util.Arrays.asList(grants.split(",")));
    }

    boolean allowed(String action) {
        return permissions.contains(action);
    }

    boolean active() {
        return current.getAsBoolean();
    }

    public void tick() {
        library.tick();
        if (!busy && librarySettings != null) {
            var previous = library;
            library = new RemoteLibrary(this, librarySettings, localRoot);
            librarySettings = null;
            status = "蓝图设置已重载";
            if (previous.visible) library.open(library.canBrowse(previous.scope) ? previous.scope : "private");
        }
    }

    public void start() {
        if (allowed("region.set") || allowed("region.replace") || allowed("region.line") || allowed("region.walls")
                || allowed("region.faces") || allowed("biome.set")
                || allowed("selection.pos") && allowed("analysis.distr")) {
            send(Op.MATERIALS, Map.of("start", "0"));
        }
    }

    boolean hasDraft() {
        return !preview.isEmpty();
    }

    void select(Cell a, Cell b, String mode) {
        if (!active() || busy || hasDraft()) return;
        if (mode.equals("box") && !allowed("selection.pos")) return;
        if (mode.equals("shift") && !allowed("selection.shift")) return;
        send(Op.SELECT, Map.of("a", a.toString(), "b", b.toString(), "mode", mode));
    }

    void clear() {
        if (!busy) {
            anchor = null;
            dragging = null;
            gizmo.cancel();
            tools.reset();
            send(Op.CLEAR, Map.of());
        }
    }

    void analyze() {
        if (allowed("analysis.distr") && box != null) send(Op.ANALYZE, Map.of("states", Boolean.toString(analyzeStates)));
    }

    void sample(Cell point, boolean filter) {
        if (busy || point == null || !(allowed("region.set") || allowed("region.replace"))) return;
        sampleFilter = filter;
        send(Op.SAMPLE, Map.of("p", point.toString()));
    }

    void fill(boolean replace) {
        String action = replace ? "region.replace" : "region.set";
        if (!allowed(action) || box == null || !materialsReady) return;
        var fields = new java.util.HashMap<>(Map.of("tool", action, "block", block, "from", from));
        if (extended) materialOptions.describe(null, fields);
        send(Op.PREVIEW, fields);
    }

    void copy() {
        if (!allowed("clipboard.copy") || box == null || hasDraft()) return;
        var fields = new java.util.HashMap<String, String>();
        if (extended && palette.selected() == EditorTool.CLIPBOARD) tools.settings.describe(null, fields);
        send(Op.COPY, fields);
    }

    boolean canConfirm() {
        if (!hasDraft() || busy || steps > 0 && cursor == 0) return false;
        if (preview.startsWith("region.") || preview.equals("history.reverse")) return allowed(preview);
        if (Construction.WALL.equals(preview)) return construction && allowed("region.walls");
        if (Construction.PRISM.equals(preview)) return construction && allowed("region.set");
        return tools.allowed(Tool.parse(preview));
    }

    int estimatedChanges() {
        if (conflicts.total() == 0) return changes;
        if (!preview.equals("history.reverse")) return 0;
        return Math.max(0, changes - Math.max(0, conflicts.total() - skipped));
    }

    int highlighted() {
        if (conflicts.truncated()) return 0;
        int shown = samples.size();
        for (var point : conflicts.points()) {
            if (samples.containsKey(point)) shown--;
        }
        return shown;
    }

    String previewLabel() {
        return switch (preview) {
            case "" -> "";
            case "region.set" -> "填充";
            case "region.replace" -> "替换";
            case "history.reverse" -> "独立恢复";
            case Construction.WALL -> "路径墙体";
            case Construction.PRISM -> "轮廓拉伸";
            default -> Tool.parse(preview).label;
        };
    }

    void construct(Construction shape, String material) {
        if (!construction || busy || hasDraft() || !allowed(shape.permission()) || !materialsReady) {
            camera.design.message = "请先完成当前操作，确认权限及材料已就绪";
            return;
        }
        send(Op.PREVIEW, shape.fields(material), PathPoints.encode(shape.points()));
    }

    void confirm() {
        if (canConfirm()) send(Op.CONFIRM, Map.of());
        else if (!hasDraft() && tools.canSubmit() && !tools.standardBox()) tools.submit();
    }

    void cancel() {
        if (hasDraft()) send(Op.CANCEL, Map.of());
        else conflicts = Conflicts.NONE;
    }

    boolean canHistory(boolean redo) {
        if (busy) return false;
        if (steps > 0) return redo ? cursor < steps : cursor > 0;
        if (!tools.points.isEmpty() || tools.canStep(true)) return tools.canStep(redo);
        return !hasDraft() && allowed(redo ? "redo" : "undo");
    }

    void history(boolean redo) {
        if (busy) return;
        if (steps > 0) {
            if (canHistory(redo)) send(Op.STEP, Map.of("redo", Boolean.toString(redo)));
            return;
        }
        if (!tools.points.isEmpty() || tools.canStep(true)) {
            if (!tools.canStep(redo)) return;
            if (hasDraft()) {
                pointStep = redo;
                cancel();
            } else {
                tools.step(redo);
            }
            return;
        }
        if (hasDraft()) {
            status = "请先确认或取消预览";
            return;
        }
        if (allowed(redo ? "redo" : "undo")) send(redo ? Op.REDO : Op.UNDO, Map.of());
    }

    private void snapshot(Message state) {
        var a = state.get("a", "");
        box = a.isEmpty() ? null : Cell.parse(a).to(Cell.parse(state.require("b")));
        volume = Long.parseLong(state.get("volume", "0"));
        composite = Boolean.parseBoolean(state.get("composite", "false"));
        shelf = state.get("shelf", "");
        preview = state.get("tool", "");
        conflicts = Conflicts.read(state);
        skipped = Integer.parseInt(state.get("skipped", "0"));
        masked = Integer.parseInt(state.get("masked", "0"));
        changes = Integer.parseInt(state.get("changes", "0"));
        cursor = Integer.parseInt(state.get("cursor", "0"));
        steps = Integer.parseInt(state.get("steps", "0"));
        if (cursor < 0 || steps < cursor || steps > 128) throw new IllegalArgumentException("预览步数无效");
        if (hasDraft()) previewLabel();
        members = composite && !hasDraft() ? PathPoints.decode(state.data()) : List.of();
        samples = hasDraft() ? Samples.decode(state.data()) : Map.of();
        anchor = null;
        dragging = null;
        gizmo.cancel();
        distribution = "";
    }

    private void catalog(Message response) {
        int start = Integer.parseInt(response.require("start"));
        int total = Integer.parseInt(response.require("total"));
        if (start != materials.size() || total < start || total > 131072) {
            throw new IllegalArgumentException("无效的服务器材料目录");
        }
        var page = response.require("items");
        if (!page.isEmpty()) {
            for (String id : page.split("\n")) {
                if (id.length() > 160 || !materials.add(id)) throw new IllegalArgumentException("材料目录损坏");
            }
        }
        if (materials.size() > total || materials.size() == start && start < total) {
            throw new IllegalArgumentException("材料目录长度不一致");
        }
        materialsReady = materials.size() == total;
        if (!materialsReady) send(Op.MATERIALS, Map.of("start", Integer.toString(materials.size())));
    }

    void send(Message.Op op, Map<String, String> values) {
        send(op, values, new byte[0]);
    }

    void send(Op op, Map<String, String> values, byte[] data) {
        if (!active() || busy) return;
        var request = new Message(op, sequence + 1, session, revision, values, data);
        try {
            request.encode();
        } catch (IllegalArgumentException invalid) {
            status = invalid.getMessage();
            return;
        }
        sequence++;
        lastOp = op;
        busy = true;
        sender.accept(request);
    }

    /** Unsolicited reviews never complete a command or change the current request sequence. */
    public void update(Message response) {
        if (!active() || response.session() != session || response.op() != Op.STATUS || response.request() != 0) return;
        if (response.get("library", "").equals("1")) librarySettings = response;
        if (hasDraft() && response.revision() == revision && response.fields().containsKey("conflicts")) {
            conflicts = Conflicts.read(response);
        }
    }

    public void receive(Message response) {
        if (!active() || response.session() != session || response.request() != sequence || !busy) return;
        if (response.op() == Op.QUEUED) {
            status = response.get("status", "服务端正在执行");
            return;
        }
        busy = false;
        revision = response.revision();
        if (response.fields().containsKey("grants")) permissions = permissions(response);
        status = response.get("status", "已连接");
        if (response.fields().containsKey("snapshot")) {
            snapshot(response);
            if (response.op() != Op.ERROR && (steps > 0 || lastOp == Op.SELECT || lastOp == Op.CONFIRM)) {
                tools.reset();
            }
            if (lastOp == Op.CANCEL && pointStep != null) {
                if (!hasDraft()) tools.step(pointStep);
                pointStep = null;
            }
        }
        if (lastOp == Op.TOOL) extensions.receive(response);
        if (response.op() == Op.COPY) scatter.receive(this, response);
        timeline.receive(response, lastOp);
        library.receive(response, lastOp);
        if (lastOp == Op.STATUS) palette.saved(response.op() == Op.STATE);
        switch (response.op()) {
            case MATERIALS -> catalog(response);
            case ANALYZE -> distribution = response.require("distribution");
            case SAMPLE -> {
                if (sampleFilter) from = response.require("block");
                else block = response.require("block");
            }
            default -> { }
        }
    }

    void close() {
        if (active()) sender.accept(Message.of(Message.Op.CLOSE, ++sequence, session, revision, Map.of()));
    }
}
