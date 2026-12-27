// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.world.HistoryBook;

final class HistoryDraft {
    private final EditorState editor;
    HistoryBook.Timeline timeline;
    int row = -1;
    int target = -1;

    HistoryDraft(EditorState editor) {
        this.editor = editor;
    }

    void refresh() {
        refresh(false);
    }

    void refresh(boolean keepResult) {
        if (editor.busy() || editor.preview != null) {
            return;
        }
        target = -1;
        var error = editor.error;
        editor.run(ctx -> ctx.edits().book().read(ctx), view -> {
            sync(view);
            if (keepResult) {
                editor.error = error;
            } else {
                editor.status = "共享历史 · " + view.cursor() + " 已执行，" + (view.rows().size() - view.cursor()) + " 可重做";
            }
        });
    }

    private void sync(HistoryBook.Timeline view) {
        timeline = view;
        row = view.rows().isEmpty() ? -1 : Math.max(0, view.cursor() - 1);
        target = -1;
    }

    HistoryBook.Row selected() {
        return timeline == null || row < 0 || row >= timeline.rows().size() ? null : timeline.rows().get(row);
    }

    void mark(String name) {
        var selected = selected();
        if (selected != null && !editor.busy() && !editor.hasDraft()) {
            long version = timeline.version();
            editor.run(ctx -> ctx.edits().book().mark(ctx, version, selected.index(), name), view -> {
                sync(view);
                row = selected.index();
                editor.status = name.isBlank() ? "已移除里程碑" : "已标记里程碑 · " + name;
            });
        }
    }

    String label() {
        int steps = target - timeline.cursor();
        return "定位到第 " + target + " 笔后 · " + (steps < 0 ? "撤销" : "重做") + Math.abs(steps) + " 步";
    }

    void stage(int index) {
        if (editor.busy() || editor.hasDraft() || timeline == null || index < 0 || index > timeline.rows().size()
                || index == timeline.cursor()) {
            return;
        }
        target = index;
        editor.error = null;
        editor.status = label() + " · 确认将依次修改世界";
    }

    void confirm() {
        var view = timeline;
        int boundary = target;
        target = -1;
        editor.stats = null;
        editor.run(ctx -> ctx.edits().book().seek(ctx, view.version(), boundary), position -> {
            sync(position.timeline());
            editor.applied(position.result());
        });
    }

    void reverse() {
        var selected = selected();
        if (selected != null && !editor.busy() && !editor.hasDraft()) {
            long version = timeline.version();
            editor.preview(ctx -> ctx.edits().book().reverse(ctx, version, selected.index()));
        }
    }
}
