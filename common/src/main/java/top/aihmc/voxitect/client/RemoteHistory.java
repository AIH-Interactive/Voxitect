// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.protocol.HistoryPage;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Message.Op;

import java.util.Map;

final class RemoteHistory {
    private final RemoteEditor editor;
    HistoryPage page;
    String error = "";

    RemoteHistory(RemoteEditor editor) {
        this.editor = editor;
    }

    boolean available() {
        return editor.allowed("undo") || editor.allowed("redo");
    }

    boolean ready() {
        return available() && !editor.busy && !editor.hasDraft() && editor.tools.points.isEmpty();
    }

    void refresh() {
        if (ready()) editor.send(Op.HISTORY, Map.of("action", "list"));
    }

    void seek(HistoryPage.Row row) {
        if (page == null || !row.seek()) return;
        if (editor.allowed(row.position() < page.cursor() ? "undo" : "redo")) act(row, "seek");
    }

    void mark(HistoryPage.Row row, String title) {
        if (!editor.extended || !ready() || page == null || !page.rows().contains(row)) return;
        boolean marked = row.label().startsWith("★ ");
        if (title.contains("|") || title.length() > 32) {
            error = "名称最多 32 个字符，不能包含 |";
            return;
        }
        editor.send(Op.HISTORY, Map.of("action", marked ? "unmark" : "mark", "title", title,
                "version", Long.toString(page.version()), "position", Integer.toString(row.position())));
    }

    void reverse(HistoryPage.Row row) {
        if (row.reverse() && editor.allowed("history.reverse")) act(row, "reverse");
    }

    private void act(HistoryPage.Row row, String action) {
        if (ready() && page != null && page.rows().contains(row)) {
            editor.send(Op.HISTORY, Map.of("action", action, "version", Long.toString(page.version()),
                    "position", Integer.toString(row.position())));
        }
    }

    void receive(Message response, Op requested) {
        if (response.op() == Op.HISTORY) {
            page = HistoryPage.read(response);
            error = "";
        } else if (requested == Op.HISTORY && response.op() == Op.ERROR) {
            page = null;
            error = response.get("status", "请刷新历史列表");
        } else if (requested == Op.UNDO || requested == Op.REDO || requested == Op.CONFIRM) {
            page = null;
            error = "";
        }
    }
}
