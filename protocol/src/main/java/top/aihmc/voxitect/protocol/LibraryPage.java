// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Each row is one bounded message field. IDs are opaque and valid only within the issuing session. */
public record LibraryPage(int start, int total, List<Row> rows) {
    public static final int SIZE = 16;
    public static final LibraryPage EMPTY = new LibraryPage(0, 0, List.of());

    public record Row(String id, String version, String path, long bytes, String owner, boolean mine) {
        public Row {
            BlueprintFiles.validate(path);
            if (bytes < 0 || id.length() > 64 || version.length() > 64 || owner.length() > 36) {
                throw new IllegalArgumentException("蓝图条目无效");
            }
        }

        public boolean folder() { return id.isEmpty(); }

        public String name() {
            return path.substring(path.lastIndexOf('/') + 1);
        }

        public Map<String, String> reference() {
            return Map.of("id", id, "version", version);
        }
    }

    public static LibraryPage select(List<Row> items, int start, String query, boolean all, String folder) {
        if (query.length() > 128) throw new IllegalArgumentException("搜索词过长");
        if (!folder.isEmpty()) BlueprintFiles.validate(folder);
        String prefix = folder.isEmpty() ? "" : folder + "/";
        String term = query.strip().toLowerCase(Locale.ROOT);
        var files = new ArrayList<Row>();
        var directories = new ArrayList<Row>();
        var seen = new HashSet<String>();
        for (Row file : items) {
            String name = file.path();
            if (!name.toLowerCase(Locale.ROOT).contains(term)) continue;
            if (!all) {
                if (!name.startsWith(prefix)) continue;
                int end = name.indexOf('/', prefix.length());
                if (end >= 0) {
                    var nested = name.substring(0, end);
                    if (seen.add(nested)) directories.add(new Row("", "", nested, 0, "", false));
                    continue;
                }
            }
            files.add(file);
        }
        directories.addAll(files);
        if (start < 0 || start > directories.size()) throw new IllegalArgumentException("请刷新蓝图库");
        int end = Math.min(directories.size(), start + SIZE);
        return new LibraryPage(start, directories.size(), List.copyOf(directories.subList(start, end)));
    }

    public Map<String, String> encode() {
        var fields = new HashMap<String, String>();
        fields.put("start", Integer.toString(start));
        fields.put("total", Integer.toString(total));
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            fields.put("row" + i, String.join("\t", row.id(), row.version(), row.path(),
                    Long.toString(row.bytes()), row.owner(), Boolean.toString(row.mine())));
        }
        return fields;
    }

    public static LibraryPage decode(Message message) {
        int start = Integer.parseInt(message.require("start"));
        int total = Integer.parseInt(message.require("total"));
        if (start < 0 || total < start) throw new IllegalArgumentException("蓝图页码无效");
        var rows = new ArrayList<Row>();
        for (int i = 0; i < Math.min(SIZE, total - start); i++) {
            var parts = message.require("row" + i).split("\t", -1);
            if (parts.length != 6) throw new IllegalArgumentException("不完整的蓝图条目");
            rows.add(new Row(parts[0], parts[1], parts[2], Long.parseLong(parts[3]), parts[4],
                    Boolean.parseBoolean(parts[5])));
        }
        return new LibraryPage(start, total, List.copyOf(rows));
    }
}
