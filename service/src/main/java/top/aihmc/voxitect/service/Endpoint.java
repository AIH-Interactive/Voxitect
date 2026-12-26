package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Confined to the platform's server thread. No player identity comes from the wire. */
public final class Endpoint {
    private final String instance = UUID.randomUUID().toString();
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, Budget> budgets = new HashMap<>();

    private static final class Budget {
        private long second;
        private int count;

        boolean take() {
            long now = System.nanoTime() / 1_000_000_000L;
            if (now != second) {
                second = now;
                count = 0;
            }
            return ++count <= 64;
        }
    }

    public Message offer() {
        return Message.of(Op.OFFER, 0, 0, 0, Map.of("instance", instance));
    }

    public void leave(UUID player) {
        sessions.remove(player);
        budgets.remove(player);
    }

    public boolean active(UUID player) {
        return sessions.containsKey(player);
    }

    public Message request(Peer peer, Message message) {
        if (!budgets.computeIfAbsent(peer.id(), ignored -> new Budget()).take()) return null;
        var session = sessions.get(peer.id());
        if (message.op() == Op.HELLO && message.session() == 0) {
            if (message.request() == 0 || !message.get("frame", String.valueOf(Message.LIMIT))
                    .equals(String.valueOf(Message.LIMIT))) {
                return error(message, "通信帧大小不兼容，请更新 Voxitect");
            }
            var grants = Access.grants(peer.actor()::hasPermission, peer.permission());
            if (!grants.contains("use")) {
                sessions.remove(peer.id());
                return error(message, "没有 voxitect.use 权限");
            }
            session = new Session(peer, instance, grants);
            session.sequence = message.request();
            sessions.put(peer.id(), session);
            return session.info(peer, Op.WELCOME, "已连接");
        }
        if (session == null || !session.current(peer) || session.id != message.session()) {
            return error(message, "会话已失效，请重新打开编辑器");
        }
        if (message.op() == Op.CLOSE) {
            sessions.remove(peer.id());
            return null;
        }
        Message changed = refresh(peer);
        if (changed != null) return changed;
        if (message.request() == session.sequence && session.last != null) return session.last;
        if (message.request() <= session.sequence) return error(message, "请求已过期");
        session.sequence = message.request();
        try {
            session.last = message.revision() == session.revision
                    ? session.handle(peer, message) : session.state(Op.ERROR, "预览已过期，请刷新");
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            String reason = rejected.getMessage();
            if (reason == null || reason.length() > 512 || rejected instanceof NumberFormatException) reason = "请求参数无效";
            session.last = session.state(Op.ERROR, reason);
        }
        return session.last;
    }

    public Message refresh(Peer peer) {
        var session = sessions.get(peer.id());
        if (session == null) return null;
        if (session.current(peer) && session.grants.equals(Access.grants(peer.actor()::hasPermission, peer.permission()))) {
            return null;
        }
        leave(peer.id());
        return session.reply(Op.INVALIDATE, "世界或权限已变更，请重新打开编辑器");
    }

    private static Message error(Message request, String reason) {
        return Message.of(Op.ERROR, request.request(), request.session(), 0, Map.of("status", reason));
    }
}
