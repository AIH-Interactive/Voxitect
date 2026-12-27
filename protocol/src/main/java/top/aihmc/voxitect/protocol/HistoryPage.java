// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Positions count applied engine entries. Position zero precedes the first edit. */
public record HistoryPage(long version, int cursor, int total, List<Row> rows) {
    public static final int LIMIT = 32;
    public record Row(int position, String label, int changes, boolean seek, boolean reverse) {}

    public HistoryPage {
        rows = List.copyOf(rows);
        if (version <= 0 || cursor < 0 || cursor > total || rows.isEmpty() || rows.size() > LIMIT + 1) {
            throw new IllegalArgumentException("无效的历史位置");
        }
        int first = rows.get(0).position();
        if (first < 0 || first > cursor || cursor >= first + rows.size()) throw new IllegalArgumentException("历史范围无效");
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.position() != first + i || row.position() > total || row.label().length() > 80
                    || row.label().contains("|") || row.changes() < -1
                    || row.reverse() && (i == 0 || row.position() > cursor)) {
                throw new IllegalArgumentException("无效的历史记录");
            }
        }
    }

    public Map<String, String> fields(String status) {
        var fields = new HashMap<String, String>();
        fields.put("version", Long.toString(version));
        fields.put("cursor", Integer.toString(cursor));
        fields.put("total", Integer.toString(total));
        fields.put("rows", Integer.toString(rows.size()));
        fields.put("status", status);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            fields.put("row" + i, row.position() + "|" + row.label() + "|" + row.changes()
                    + "|" + row.seek() + "|" + row.reverse());
        }
        return fields;
    }

    public static HistoryPage read(Message message) {
        int count = Integer.parseInt(message.require("rows"));
        if (count < 1 || count > LIMIT + 1) throw new IllegalArgumentException("无效的历史列表长度");
        var rows = new ArrayList<Row>();
        for (int i = 0; i < count; i++) {
            var values = message.require("row" + i).split("[|]", -1);
            if (values.length != 5) throw new IllegalArgumentException("无效的历史记录格式");
            rows.add(new Row(Integer.parseInt(values[0]), values[1], Integer.parseInt(values[2]),
                    Boolean.parseBoolean(values[3]), Boolean.parseBoolean(values[4])));
        }
        return new HistoryPage(Long.parseLong(message.require("version")), Integer.parseInt(message.require("cursor")),
                Integer.parseInt(message.require("total")), rows);
    }
}
