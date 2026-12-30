// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.api.tool.SelectionSnapshot;
import top.aihmc.voxitect.api.tool.ToolObject;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSession;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.ToolData;

import java.util.HashMap;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Client-side revision and pending request. Only an authoritative response confirms a draft. */
final class ToolDocument {
    private final ToolRegistry.Entry entry;
    private final ToolSession draft;
    private final SelectionSnapshot source;
    private final Consumer<Message> sender;
    private Message pending;
    private long deadline;
    String key = "";
    long revision;
    String status = "";
    boolean confirmed;

    ToolDocument(ToolRegistry.Entry entry, ToolSession draft, SelectionSnapshot source, Consumer<Message> sender) {
        this.entry = entry;
        this.draft = draft;
        this.source = source;
        this.sender = sender;
    }

    boolean pending() {
        if (pending != null && System.nanoTime() > deadline) {
            pending = null;
            confirmed = false;
            status = "未收到回执，请读取对象核对结果";
        }
        return pending != null;
    }

    void request(String action, String name, SelectionSnapshot current) {
        if (pending()) return;
        try {
            var fields = new HashMap<String, String>();
            fields.put("world", source.dimension());
            fields.put("extension", entry.spec().id());
            fields.put("signature", entry.signature());
            fields.put("action", action);
            fields.put("key", name);
            fields.put("base", Long.toString(key.equals(name) ? revision : 0));
            if (action.equals("save")) {
                source.requireCurrent(current.dimension(), current.revision());
                String prefix = source.kind() == SelectionSnapshot.Kind.COMPOSITE ? "composite:" : "box:";
                fields.put("selection", source.bounds().map(box -> prefix + ToolData.encode(box.min())
                        + ";" + ToolData.encode(box.maxInclusive())).orElse(""));
                ToolData.write(fields, new ToolObject(draft.points(), draft.submit()));
            }
            long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
            var message = Message.of(Message.Op.TOOL, id, 0, source.revision(), fields);
            message.encode();
            pending = message;
            deadline = System.nanoTime() + 15_000_000_000L;
            status = "等待服务端确认";
            sender.accept(message);
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            pending = null;
            status = rejected.getMessage();
        }
    }

    void receive(Message reply) {
        if (pending == null || reply.session() == 0 && reply.request() != pending.request()) return;
        var sent = pending;
        pending = null;
        status = reply.get("status", "未收到有效的扩展回执");
        if (reply.op() != Message.Op.TOOL || !entry.spec().id().equals(reply.get("extension", ""))
                || !sent.require("key").equals(reply.get("key", ""))) {
            confirmed = false;
            return;
        }
        key = reply.require("key");
        revision = Long.parseLong(reply.require("base"));
        if (sent.require("action").equals("export")) return;
        confirmed = reply.fields().containsKey("points");
        draft.load(confirmed ? Optional.of(ToolData.read(reply.fields())) : Optional.empty());
    }
}
