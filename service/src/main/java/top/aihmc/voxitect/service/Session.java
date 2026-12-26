package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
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
        return Message.of(op, sequence, id, revision, fields);
    }

    void require(String action) {
        if (!grants.contains(action)) throw new IllegalArgumentException("没有此操作的权限");
    }

    Message handle(Peer peer, Message request) {
        if (request.op() == Op.OPEN) {
            opened = true;
            return info(peer, Op.STATE, "已连接");
        }
        if (!opened) return reply(Op.ERROR, "请先打开编辑器");
        return reply(Op.ERROR, "服务端不支持此操作");
    }
}
