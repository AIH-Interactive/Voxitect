// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/** Confined to the platform's server thread. No player identity comes from the wire. */
public final class Endpoint {
    private final String instance = UUID.randomUUID().toString();
    private final Map<UUID, Session> sessions = new HashMap<>();
    final Map<UUID, Reversals> reversals = new HashMap<>();
    final Map<UUID, ServerLibrary.Binding> clipboards = new HashMap<>();
    private final Path directory;
    final ToolService tools;
    LibraryConfig config;

    public Endpoint(Path directory) {
        this(directory, null);
    }

    public Endpoint(Path directory, ToolService tools) {
        this.tools = tools;
        this.directory = directory;
        try {
            config = LibraryConfig.open(directory);
        } catch (IllegalStateException invalid) {
            System.getLogger("Voxitect").log(System.Logger.Level.ERROR, invalid.getMessage(), invalid);
        }
    }

    /** Prepare every replacement before publishing anything. Only called on the server thread. */
    public String reload() {
        var next = LibraryConfig.read(directory);
        if (!pending.isEmpty()) throw new IllegalStateException("有操作正在执行，请稍后再重载");
        var replacements = new HashMap<Session, ServerLibrary>();
        for (var session : sessions.values()) replacements.put(session, session.library.reconfigured(next));
        config = next;
        replacements.forEach((session, library) -> {
            session.library = library;
            session.libraryChanged = true;
            // Never replay cached models, download fragments or upload acknowledgements under new settings.
            session.last = null;
        });
        return "Voxitect 已重载 · " + config.summary();
    }

    boolean authorized(Peer peer, Session session) {
        return sessions.get(peer.id()) == session && session.current(peer)
                && session.grants.equals(Access.grants(peer.actor()::hasPermission, peer.permission()));
    }

    void reserve(int bytes) {
        long total = bytes;
        for (var session : sessions.values()) total += session.library.reserved();
        if (total > Runtime.getRuntime().maxMemory() / 4) {
            throw new IllegalStateException("服务端传输内存不足，请稍后重试");
        }
    }

    private record Pending(String world, Set<Cell> cells) {}

    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Budget> budgets = new HashMap<>();

    private static final class Budget {
        private long second;
        private int count;

        int take() {
            long now = System.nanoTime() / 1_000_000_000L;
            if (now != second) {
                second = now;
                count = 0;
            }
            return ++count;
        }
    }

    public Message offer() {
        return Message.of(Op.OFFER, 0, 0, 0, Map.of("instance", instance));
    }

    public void leave(UUID player) {
        sessions.remove(player);
        budgets.remove(player);
        clipboards.remove(player);
        reversals.remove(player);
    }

    public boolean active(UUID player) {
        return sessions.containsKey(player);
    }

    public Message request(Peer peer, Message message) {
        int received = budgets.computeIfAbsent(peer.id(), ignored -> new Budget()).take();
        var session = sessions.get(peer.id());
        if (received > 64) {
            if (received > 66) return null;
            return Message.of(Op.ERROR, message.request(), message.session(), session == null ? 0 : session.revision,
                    Map.of("status", "请求过于频繁，请稍后重试"));
        }
        if (pending.containsKey(peer.id()) && message.op() != Op.CLOSE) {
            if (session != null && session.current(peer) && message.session() == session.id
                    && message.request() == session.sequence) return session.last;
            return error(message, "上次操作仍在执行，请稍后查询");
        }
        if (config == null) return error(message, "蓝图配置不可用，请联系服主修复后执行 /voxitect reload");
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
            session = new Session(this, peer, instance, grants);
            session.liveReview = message.get("review", "").equals("1");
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
        Message changed = checkAccess(peer);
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

    void checkIdle(String dimension, Set<Cell> cells) {
        for (var task : pending.values()) {
            if (task.world().equals(dimension) && !task.cells().isEmpty()
                    && (cells == null || !Collections.disjoint(cells, task.cells()))) {
                throw new IllegalStateException("区域有提交正在执行，请稍后重试");
            }
        }
    }

    void checkCapacity() {
        if (pending.size() >= 16) throw new IllegalStateException("服务端队列已满");
    }

    <T> Message submit(Peer peer, Session session, Set<Cell> cells, Executor executor, Supplier<T> work,
                       BiFunction<T, Throwable, Message> finish, String label) {
        checkCapacity();
        var owner = peer.id();
        pending.put(owner, new Pending(peer.dimension(), cells));
        try {
            CompletableFuture.supplyAsync(work, executor).whenCompleteAsync((value, error) -> {
                pending.remove(owner);
                Message result;
                try {
                    result = finish.apply(value, error);
                } catch (IllegalArgumentException | IllegalStateException rejected) {
                    String reason = rejected.getMessage();
                    result = session.state(Op.ERROR, reason == null ? "操作已被拒绝" : reason);
                } catch (RuntimeException failure) {
                    System.getLogger("Voxitect").log(System.Logger.Level.ERROR, "Task completion failed", failure);
                    result = session.reply(Op.ERROR, "服务端任务结算失败，请检查世界与历史");
                }
                if (sessions.get(owner) != session) return;
                session.last = result;
                peer.jobs().deliver().accept(result);
            }, peer.jobs().main());
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            pending.remove(owner);
            throw new IllegalStateException("服务端暂时无法安排任务", rejected);
        }
        return session.reply(Op.QUEUED, label);
    }

    /** Called by the platform timer, never once per incoming packet. */
    public Message refresh(Peer peer) {
        var invalid = checkAccess(peer);
        var session = sessions.get(peer.id());
        if (invalid != null || session == null || pending.containsKey(peer.id())) return invalid;
        try {
            return session.review(peer);
        } catch (IllegalStateException | IllegalArgumentException unavailable) {
            sessions.remove(peer.id());
            return session.reply(Op.INVALIDATE, unavailable.getMessage() + "，请重新打开编辑器");
        }
    }

    private Message checkAccess(Peer peer) {
        var session = sessions.get(peer.id());
        if (session == null) return null;
        if (session.libraryChanged && !session.liveReview) {
            sessions.remove(peer.id());
            return session.reply(Op.INVALIDATE, "蓝图设置已重载，请重新打开编辑器");
        }
        session.library.reserved();
        if (authorized(peer, session)) {
            return null;
        }
        sessions.remove(peer.id());
        return session.reply(Op.INVALIDATE, "世界或权限已变更，请重新打开编辑器");
    }

    private static Message error(Message request, String reason) {
        return Message.of(Op.ERROR, request.request(), request.session(), 0, Map.of("status", reason));
    }
}
