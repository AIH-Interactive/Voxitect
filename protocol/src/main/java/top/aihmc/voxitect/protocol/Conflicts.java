// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/** A count and a bounded, position-only sample. These fields are never accepted as edit input. */
public record Conflicts(int total, List<Cell> points) {
    public static final int LIMIT = 128;
    public static final Conflicts NONE = new Conflicts(0, List.of());

    public Conflicts {
        points = List.copyOf(points);
        if (points.size() != Math.min(total, LIMIT) || new HashSet<>(points).size() != points.size()) {
            throw new IllegalArgumentException("冲突坐标数量无效");
        }
    }

    public boolean truncated() {
        return total > points.size();
    }

    public String label() {
        return "冲突 " + total + " 格" + (truncated() ? " · 已标出 " + points.size() + " 格" : "");
    }

    public void describe(Map<String, String> fields) {
        fields.put("conflicts", Integer.toString(total));
        if (total > 0) fields.put("markers", Base64.getEncoder().encodeToString(PathPoints.encode(points)));
    }

    public static Conflicts read(Message message) {
        String positions = message.get("markers", "");
        if (positions.length() > LIMIT * 16) throw new IllegalArgumentException("冲突坐标超出上限");
        int count = Integer.parseInt(message.get("conflicts", "0"));
        if (count == 0 && positions.isEmpty()) return NONE;
        return new Conflicts(count, PathPoints.decode(Base64.getDecoder().decode(positions)));
    }

    /** Callers visit each block at most once. Only the displayed positions need storage. */
    public static final class Counter {
        private final List<Cell> points;
        private int total;

        public Counter() {
            this(NONE);
        }

        public Counter(Conflicts base) {
            points = new ArrayList<>(base.points());
            total = base.total();
        }

        public void add(Cell point) {
            if (total++ < LIMIT) points.add(point);
        }

        public Conflicts snapshot() {
            return total == 0 ? NONE : new Conflicts(total, points);
        }
    }

    /** Incrementally scans an immutable draft. Only complete passes replace the previous count. */
    public static final class Scan<K, V> {
        private final Map<K, V> entries;
        private final Conflicts base;
        private Iterator<Map.Entry<K, V>> cursor;
        private Counter counter;

        public Scan(Map<K, V> entries, Conflicts base) {
            this.entries = entries;
            this.base = base;
        }

        public Conflicts next(BiFunction<K, V, Cell> mismatch) {
            if (cursor == null) {
                cursor = entries.entrySet().iterator();
                counter = new Counter(base);
            }
            for (int budget = 4096; budget > 0 && cursor.hasNext(); budget--) {
                var entry = cursor.next();
                var point = mismatch.apply(entry.getKey(), entry.getValue());
                if (point != null) counter.add(point);
            }
            if (cursor.hasNext()) return null;
            cursor = null;
            return counter.snapshot();
        }
    }
}
