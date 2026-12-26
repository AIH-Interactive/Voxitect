package top.aihmc.voxitect.client;

import top.aihmc.voxitect.protocol.Message;

import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Game-thread state. No WorldEdit, server-side or loader classes are reachable through this API. */
public final class RemoteEditor {
    final EditorCamera camera = new EditorCamera();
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
    }

    void close() {
        if (active()) sender.accept(Message.of(Message.Op.CLOSE, ++sequence, session, revision, Map.of()));
    }
}
