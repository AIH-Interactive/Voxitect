// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.world.block.BaseBlock;
import top.aihmc.voxitect.protocol.Cell;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Only successful edits by this connected player can supply an independent inverse. */
final class Reversals {
    record Change(Cell point, BaseBlock before, BaseBlock after) {}

    record Entry(WeakReference<Object> identity, String world, String tool, Set<String> permissions, List<Change> changes) {
        boolean authorized(Session session) {
            return session.world.equals(world) && session.grants.contains("history.reverse")
                    && session.grants.containsAll(permissions);
        }

        Draft preview(Engine engine, Session session) {
            session.require("history.reverse");
            permissions.forEach(session::require);
            if (!session.world.equals(world)) throw new IllegalStateException("无法跨世界恢复历史");
            var required = new HashSet<>(permissions);
            required.add("history.reverse");
            var draft = new Draft(engine, "history.reverse", required);
            for (var change : changes) {
                var point = change.point();
                if (!BlockValues.same(draft.read(engine, point), change.after())) {
                    draft.skipped.add(point);
                } else if (!draft.allows(point)) {
                    draft.masked++;
                } else {
                    draft.put(engine, point, change.before());
                }
            }
            return draft;
        }
    }

    private final ArrayDeque<Entry> records = new ArrayDeque<>();
    private int cells;

    void add(Session session, Draft draft, EditSession edit, List<Change> changes, boolean fast) {
        if (changes.isEmpty()) return;
        Object identity = fast ? edit.getChangeSet() : edit;
        if (identity == null) return;
        while (!records.isEmpty() && (records.size() >= 16 || cells + changes.size() > Selection.MAX_CELLS)) {
            cells -= records.removeFirst().changes().size();
        }
        records.addLast(new Entry(new WeakReference<>(identity), session.world, draft.tool, draft.permissions,
                List.copyOf(changes)));
        cells += changes.size();
    }

    Entry lookup(Object identity) {
        for (var entry : records) {
            if (entry.identity().get() == identity) return entry;
        }
        return null;
    }
}
