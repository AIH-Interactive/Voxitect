// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.api.tool.ToolContext;
import top.aihmc.voxitect.api.tool.ToolObject;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSpec.Capability;
import top.aihmc.voxitect.api.tool.ToolSpec.Mode;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.ToolData;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/** Forge logical-server entry shared by integrated and remote clients. */
public final class ToolService {
    private final Path root;
    private final Function<UUID, Peer> players;

    public ToolService(Path root, Function<UUID, Peer> players) {
        this.root = root;
        this.players = players;
    }

    public Message local(Peer peer, Message request) {
        try {
            return Engine.run(peer, engine -> handle(engine, request, Mode.LOCAL));
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            String reason = rejected.getMessage();
            if (reason == null || reason.length() > 512) reason = "扩展参数无效";
            return Message.of(Message.Op.ERROR, request.request(), 0, 0, java.util.Map.of("status", reason));
        }
    }

    static void requireEditor(Peer peer) {
        if (!peer.permission().test("tools.edit")) throw new IllegalStateException("需要 voxitect.tools.edit");
    }

    Message handle(Engine engine, Message request, Mode mode) {
        var peer = engine.peer;
        requireEditor(peer);
        engine.requireCurrentWorld();
        if (!peer.dimension().equals(request.require("world"))) throw new IllegalStateException("已离开原维度");
        String action = request.require("action");
        String id = request.require("extension");
        String key = request.require("key");
        var grants = Access.grants(peer.actor()::hasPermission, peer.permission());
        ToolLayer.authorize(grants, action, false);
        var context = new ToolContext(mode, grants);
        var entry = ToolRegistry.HOST.require(id, context);
        var capabilities = entry.spec().capabilities();
        if (!capabilities.contains(Capability.LAYERS) || !entry.signature().equals(request.require("signature"))) {
            throw new IllegalStateException("扩展能力不匹配");
        }
        var layer = new ToolLayer(root, peer.dimension(), id, key);
        long expected = Long.parseLong(request.require("base"));
        String status = switch (action) {
            case "read" -> "已读取";
            case "save" -> {
                if (capabilities.contains(Capability.SELECTION)) verifySelection(engine, request);
                var value = ToolData.read(request.fields());
                var delta = layer.plan(expected, value);
                if (delta.before().value() != null) checkPoints(peer, delta.before().value());
                checkPoints(peer, value);
                var edits = entry.tool().validate(context, Optional.ofNullable(delta.before().value()), value);
                if (edits.size() > 256 || !edits.isEmpty() && !capabilities.contains(Capability.BLOCKS)) {
                    throw new IllegalArgumentException("工具未声明方块能力或超过 256 格");
                }
                ToolLayer.authorize(grants, action, !edits.isEmpty());
                new ToolChange(layer, delta, id, key, peer, mode, players, edits).commit(engine);
                yield "已确认 · 关联方块 " + edits.size() + " 格";
            }
            case "undo", "redo" -> {
                layer.require(expected);
                boolean redo = action.equals("redo");
                ToolChange.checkCursor(engine, redo, id, key);
                engine.history(redo);
                yield redo ? "已重做" : "已撤销";
            }
            case "export" -> {
                if (!capabilities.contains(Capability.EXPORT)) throw new IllegalArgumentException("未声明导出能力");
                yield "已导出 · " + root.relativize(layer.export(expected));
            }
            default -> throw new IllegalArgumentException("未知的扩展操作");
        };
        var result = layer.read();
        var fields = new HashMap<String, String>();
        fields.put("extension", id);
        fields.put("key", key);
        fields.put("base", Long.toString(result.revision()));
        fields.put("status", status);
        if (result.value() != null) ToolData.write(fields, result.value());
        return Message.of(Message.Op.TOOL, request.request(), request.session(), request.revision(), fields);
    }

    private static void verifySelection(Engine engine, Message request) {
        var current = Selection.read(engine);
        String actual = current == null ? "" : (current.members() == null ? "box:" : "composite:")
                + current.box().min() + ";" + current.box().max();
        if (!actual.equals(request.require("selection"))) {
            throw new IllegalStateException("WorldEdit 选区已变化，请刷新后重新选择工具");
        }
    }

    private static void checkPoints(Peer peer, ToolObject value) {
        for (var point : value.points()) peer.check(new Cell(point.x(), point.y(), point.z()));
    }
}
