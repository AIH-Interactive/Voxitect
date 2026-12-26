package top.aihmc.voxitect.client;

import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.Samples;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Game-thread state. No WorldEdit, server-side or loader classes are reachable through this API. */
public final class RemoteEditor {
    final EditorCamera camera = new EditorCamera();
    final RemoteGizmo gizmo = new RemoteGizmo();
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
    Map<Cell, String> samples = Map.of();
    private boolean sampleFilter;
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

    public RemoteEditor(Message state, BooleanSupplier current, Consumer<Message> sender) {
        this.current = current;
        this.sender = sender;
        session = state.session();
        sequence = state.request();
        server = state.require("server");
        dimension = state.require("world");
        engine = state.require("engine");
        permissions = permissions(state);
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

    public void start() {
        if (allowed("region.set") || allowed("region.replace")) {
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
            send(Op.CLEAR, Map.of());
        }
    }

    void analyze() {
        if (allowed("analysis.distr") && box != null) send(Op.ANALYZE, Map.of());
    }

    void sample(Cell point, boolean filter) {
        if (busy || point == null || !(allowed("region.set") || allowed("region.replace"))) return;
        sampleFilter = filter;
        send(Op.SAMPLE, Map.of("p", point.toString()));
    }

    void fill(boolean replace) {
        String action = replace ? "region.replace" : "region.set";
        if (!allowed(action) || box == null || !materialsReady) return;
        send(Op.PREVIEW, Map.of("tool", action, "block", block, "from", from));
    }

    void confirm() {
        if (hasDraft() && allowed(preview)) send(Op.CONFIRM, Map.of());
    }

    void cancel() {
        if (hasDraft()) send(Op.CANCEL, Map.of());
    }

    void history(boolean redo) {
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
        preview = state.get("tool", "");
        changes = Integer.parseInt(state.get("changes", "0"));
        samples = Samples.decode(state.data());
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
        if (!active() || busy) return;
        busy = true;
        sender.accept(Message.of(op, ++sequence, session, revision, values));
    }

    public void receive(Message response) {
        if (!active() || response.session() != session || response.request() != sequence) return;
        busy = false;
        revision = response.revision();
        if (response.fields().containsKey("grants")) permissions = permissions(response);
        status = response.get("status", "已连接");
        if (response.fields().containsKey("snapshot")) snapshot(response);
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
