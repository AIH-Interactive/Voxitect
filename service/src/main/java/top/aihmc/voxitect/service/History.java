// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.HistoryPage;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;
import top.aihmc.voxitect.protocol.Tool;

import java.util.ArrayList;

/** A client can address only a row from its own most recent checked view. */
final class History {
    final Reversals saved;
    private HistoryStack stack;
    private HistoryPage page;
    private long version;
    private final java.util.Map<Object, String> milestones = new java.util.WeakHashMap<>();

    History(Reversals saved) {
        this.saved = saved;
    }

    Message handle(Engine engine, Session session, Message request) {
        if (!session.grants.contains("undo")) session.require("redo");
        if (session.draft != null) throw new IllegalStateException("请先确认或取消当前预览");
        session.host.checkIdle(session.world, null);
        String action = request.get("action", "list");
        if (action.equals("list")) {
            engine.prepareHistory();
            return list(engine, session, "本人 WorldEdit 历史");
        }
        if (action.equals("reverse")) session.require("history.reverse");
        if (page == null || page.version() != Long.parseLong(request.require("version"))) {
            throw new IllegalStateException("请刷新历史列表");
        }
        int target = Integer.parseInt(request.require("position"));
        var row = page.rows().stream().filter(r -> r.position() == target).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("历史位置超出当前列表"));
        var snapshot = stack;
        snapshot.verify(HistoryStack.read(engine), snapshot.cursor());
        if (action.equals("mark") || action.equals("unmark")) {
            if (target <= 0 || !snapshot.available(target - 1, engine.peer.actor().getWorld())) {
                throw new IllegalArgumentException("不能标记此记录");
            }
            var entry = snapshot.entries()[target - 1];
            if (action.equals("mark")) {
                String title = request.get("title", "").strip();
                if (title.length() > 32 || title.contains("|") || title.chars().anyMatch(Character::isISOControl)) {
                    throw new IllegalArgumentException("里程碑名称最多 32 字");
                }
                milestones.put(entry, title.isEmpty() ? "里程碑" : title);
            } else milestones.remove(entry);
            return list(engine, session, "里程碑已更新");
        }
        if (action.equals("reverse") && row.reverse()) {
            var record = saved.lookup(snapshot.entries()[target - 1]);
            if (record == null) throw new IllegalStateException("本次会话没有可核对的写入记录");
            var draft = record.preview(engine, session);
            draft.validateSource = () -> snapshot.verify(HistoryStack.read(engine), snapshot.cursor());
            session.draft = draft;
            session.revision++;
            return session.state(Op.STATE, "独立恢复 #" + target + " · 可恢复 " + draft.after.size() + " 格" + draft.report());
        }
        if (!action.equals("seek") || !row.seek()) throw new IllegalArgumentException("该位置不支持此操作");
        boolean redo = target > snapshot.cursor();
        session.require(redo ? "redo" : "undo");
        session.revision++;
        stack = null;
        page = null;
        int cursor = snapshot.cursor();
        try {
            while (cursor != target) {
                engine.history(redo);
                cursor += redo ? 1 : -1;
                snapshot.verify(HistoryStack.read(engine), cursor);
            }
        } catch (IllegalStateException problem) {
            throw new IllegalStateException("历史定位中断，请刷新核对实际结果 · " + problem.getMessage(), problem);
        }
        return list(engine, session, "已定位到 #" + target + " · " + (redo ? "重做 " : "撤销 ")
                + Math.abs(target - snapshot.cursor()) + " 步");
    }

    private Message list(Engine engine, Session session, String status) {
        var snapshot = HistoryStack.read(engine);
        int size = snapshot.entries().length;
        int cursor = snapshot.cursor();
        int first = Math.max(0, Math.min(size - HistoryPage.LIMIT, cursor - HistoryPage.LIMIT / 2));
        var world = engine.peer.actor().getWorld();
        var rows = new ArrayList<HistoryPage.Row>();
        for (int pos = first; pos <= Math.min(first + HistoryPage.LIMIT, size); pos++) {
            boolean seek = pos != cursor && session.grants.contains(pos < cursor ? "undo" : "redo")
                    && snapshot.canReach(pos, world);
            if (pos == first) {
                rows.add(new HistoryPage.Row(pos, first == 0 ? "起点" : "本页起点", -1, seek, false));
                continue;
            }
            var entry = snapshot.entries()[pos - 1];
            if (!snapshot.available(pos - 1, world)) {
                rows.add(new HistoryPage.Row(pos, entry instanceof Integer ? "磁盘记录 · 仅单步" : "其他世界或未知记录",
                        -1, seek, false));
                continue;
            }
            var savedEdit = saved.lookup(entry);
            String label = savedEdit == null ? "引擎记录 · 仅定位" : label(savedEdit.tool());
            if (milestones.containsKey(entry)) label = "★ " + milestones.get(entry) + " · " + label;
            int count = savedEdit == null ? -1 : savedEdit.changes().size();
            boolean reverse = pos <= cursor && savedEdit != null && savedEdit.authorized(session);
            rows.add(new HistoryPage.Row(pos, label, count, seek, reverse));
        }
        page = new HistoryPage(++version, cursor, size, rows);
        stack = snapshot;
        return Message.of(Op.HISTORY, session.sequence, session.id, session.revision, page.fields(status));
    }

    private static String label(String tool) {
        return switch (tool) {
            case top.aihmc.voxitect.protocol.Construction.WALL -> "路径墙体";
            case top.aihmc.voxitect.protocol.Construction.PRISM -> "轮廓拉伸";
            case "region.set" -> "填充";
            case "region.replace" -> "替换";
            case "history.reverse" -> "独立恢复";
            default -> Tool.parse(tool).label;
        };
    }
}
