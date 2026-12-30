// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;

import java.util.Map;

final class RemoteLink {
    private ClientPacketListener connection;
    private RemoteEditor editor;
    private final EditorClient platform;
    private long deadline;
    private long session;
    private long request;
    private boolean offered;
    private String instance;
    private Object level;

    RemoteLink(EditorClient platform) {
        this.platform = platform;
    }

    void accept(Minecraft client, BridgePayload payload) {
        if (connection == null || connection != client.getConnection()) return;
        try {
            receive(client, Message.decode(payload.data()));
        } catch (IllegalArgumentException invalid) {
            fail(client, invalid.getMessage());
        }
    }

    void reset(ClientPacketListener next) {
        connection = next;
        offered = false;
        instance = null;
        session = deadline = 0;
        editor = null;
        level = null;
    }

    private void fail(Minecraft client, String reason) {
        if (deadline != 0 || editor != null) {
            client.gui.getChat().addMessage(Component.literal("Voxitect · " + reason));
        }
        session = deadline = 0;
        editor = null;
    }

    void tick(Minecraft client) {
        if (connection != null && connection != client.getConnection()) reset(null);
        if (level != null && client.level != level) reset(client.getConnection());
        if (deadline != 0 && System.nanoTime() > deadline) fail(client, "服务端响应超时，请重新打开");
        if (editor != null) editor.tick();
    }

    void open(Minecraft client) {
        if (deadline != 0 || connection == null) return;
        if (!offered && !platform.canSend(connection)) {
            client.player.displayClientMessage(Component.literal("该服务器未提供 Voxitect Bridge"), true);
            return;
        }
        level = client.level;
        session = 0;
        send(Message.of(Op.HELLO, ++request, 0, 0, Map.of(
                "game", SharedConstants.getCurrentVersion().getName(), "review", "1", "frame", String.valueOf(Message.LIMIT))));
    }

    private void send(Message message) {
        if (message.op() == Op.CLOSE) {
            editor = null;
            deadline = 0;
        } else {
            deadline = System.nanoTime() + 15_000_000_000L;
        }
        request = message.request();
        platform.send(new BridgePayload(message.encode()));
    }

    private void receive(Minecraft client, Message message) {
        if (message.session() == 0 && (message.op() == Op.TOOL || message.op() == Op.ERROR)
                && client.screen instanceof VoxitectScreen screen && !screen.isRemote()) {
            screen.session().extensions.receive(message);
            return;
        }
        if (message.op() == Op.OFFER) {
            if (instance != null && !instance.equals(message.get("instance", ""))) {
                fail(client, "后端已切换，请重新打开编辑器");
                instance = null;
            }
            offered = true;
            return;
        }
        if (message.op() == Op.INVALIDATE && session == message.session()) {
            fail(client, message.get("status", "连接已改变"));
            return;
        }
        if (message.op() == Op.ERROR && message.request() == 0 && deadline != 0) {
            fail(client, message.get("status", "服务端拒绝连接"));
            return;
        }
        if (message.op() == Op.STATUS && message.request() == 0) {
            if (editor != null && session == message.session()
                    && client.screen instanceof VoxitectScreen screen && screen.owns(editor)) {
                editor.update(message);
            }
            return;
        }
        if (deadline == 0 || message.request() != request) return;
        if (message.op() == Op.ERROR && editor == null) {
            fail(client, message.get("status", "无法连接编辑服务"));
        } else if (message.op() == Op.WELCOME && session == 0 && message.session() != 0) {
            instance = message.require("instance");
            session = message.session();
            send(Message.of(Op.OPEN, ++request, session, message.revision(), Map.of()));
        } else if (session != 0 && session == message.session()) {
            if (editor == null && message.op() == Op.STATE) {
                if (client.screen != null || client.level != level || client.player == null) {
                    send(Message.of(Op.CLOSE, ++request, session, message.revision(), Map.of()));
                    return;
                }
                long expected = session;
                var root = platform.blueprintRoot();
                editor = new RemoteEditor(message, () -> session == expected && editor != null, this::send, root,
                        client.getCurrentServer() == null ? "local" : client.getCurrentServer().ip);
                deadline = 0;
                platform.show(client, editor);
                if (editor != null) editor.start();
            } else if (editor != null && client.screen instanceof VoxitectScreen screen && screen.owns(editor)) {
                deadline = message.op() == Op.QUEUED ? System.nanoTime() + 60_000_000_000L : 0;
                editor.receive(message);
            }
        }
    }
}
