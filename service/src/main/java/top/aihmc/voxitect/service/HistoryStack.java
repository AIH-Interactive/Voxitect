// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.history.changeset.ChangeSet;
import com.sk89q.worldedit.world.World;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Collection;
import java.util.concurrent.locks.ReentrantLock;

/** Read-only view. All mutations remain in LocalSession.undo/redo/remember. */
record HistoryStack(Object[] entries, int cursor, boolean fast) {
    private static final int MAX_ENTRIES = 4096;

    private static VarHandle field(MethodHandles.Lookup lookup, String name) throws ReflectiveOperationException {
        return lookup.unreflectVarHandle(LocalSession.class.getDeclaredField(name));
    }

    static HistoryStack read(Engine engine) {
        LocalSession local = engine.local;
        try {
            var lookup = MethodHandles.privateLookupIn(LocalSession.class, MethodHandles.lookup());
            var items = field(lookup, "history");
            boolean fast = engine.peer.engine().startsWith("FastAsyncWorldEdit ");
            if (!fast) {
                int pointer = (int) field(lookup, "historyPointer").get(local);
                return copy((Collection<?>) items.get(local), pointer, false);
            }

            var lock = (ReentrantLock) field(lookup, "historyWriteLock").get(local);
            if (!lock.tryLock()) throw new IllegalStateException("FAWE 正在更新历史，请稍后刷新");
            try {
                var rows = (Collection<?>) items.get(local);
                var world = (World) field(lookup, "currentWorld").get(local);
                if (world == null || !world.equals(engine.peer.actor().getWorld())) {
                    throw new IllegalStateException("FAWE 尚未加载本世界的历史，可使用单步撤销和重做");
                }
                Integer undone = (Integer) field(lookup, "historyNegativeIndex").getVolatile(local);
                return copy(rows, rows.size() - (undone == null ? 0 : undone), true);
            } finally {
                lock.unlock();
            }
        } catch (ReflectiveOperationException | ClassCastException | SecurityException unavailable) {
            throw new IllegalStateException("引擎不支持读取历史列表，可使用单步撤销和重做", unavailable);
        }
    }

    private static HistoryStack copy(Collection<?> rows, int cursor, boolean fast) {
        if (rows.size() > MAX_ENTRIES) throw new IllegalStateException("历史列表过长，请使用单步撤销或重做");
        // FAWE's indexed get() materializes disk entries and mutates the stack. toArray() does neither.
        var entries = rows.toArray();
        if (cursor < 0 || cursor > entries.length || rows.size() != entries.length) {
            throw new IllegalStateException("引擎历史正在变更，请刷新");
        }
        return new HistoryStack(entries, cursor, fast);
    }

    void verify(HistoryStack current, int expectedCursor) {
        if (current.cursor != expectedCursor || current.entries.length != entries.length || fast != current.fast) {
            throw stale();
        }
        for (int i = 0; i < entries.length; i++) {
            if (entries[i] != current.entries[i]) throw stale();
        }
    }

    private static IllegalStateException stale() {
        return new IllegalStateException("WorldEdit 历史已变化，请刷新后重试");
    }

    boolean available(int index, World world) {
        var entry = entries[index];
        return fast ? entry instanceof ChangeSet : entry instanceof EditSession edit && world.equals(edit.getWorld());
    }

    boolean canReach(int target, World world) {
        if (target < 0 || target > entries.length) return false;
        for (int i = Math.min(cursor, target); i < Math.max(cursor, target); i++) {
            if (!available(i, world)) return false;
        }
        return true;
    }
}
