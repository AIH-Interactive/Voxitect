// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.api.tool.ToolObject;
import top.aihmc.voxitect.protocol.ToolData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/** One server-thread layer object. Revisions only advance, including when undo restores a tombstone. */
final class ToolLayer {
    record State(long revision, UUID token, ToolObject value) {}
    record Delta(State before, State after) {}

    private final Path file;
    private final String dimension;
    private final String tool;
    private final String key;

    ToolLayer(Path root, String dimension, String tool, String key) {
        if (!key.matches("[a-z0-9_-]{1,48}") || !tool.matches("[a-z][a-z0-9_]{1,63}:[a-z0-9_][a-z0-9_.-]{0,63}")) {
            throw new IllegalArgumentException("对象 ID 限 1～48 个小写字母、数字、下划线或短横线");
        }
        this.dimension = dimension;
        this.tool = tool;
        this.key = key;
        String[] parts = tool.split(":");
        var world = UUID.nameUUIDFromBytes(dimension.getBytes(StandardCharsets.UTF_8));
        file = root.resolve("ns_" + parts[0]).resolve("tool_" + parts[1] + "_v1")
                .resolve(world.toString()).resolve("object_" + key + ".properties");
    }

    static void authorize(Set<String> grants, String action, boolean blocks) {
        if (!grants.contains("use") || !grants.contains("selection.pos")) {
            throw new IllegalStateException("需要 voxitect.use 和 worldedit.selection.pos");
        }
        if (blocks && !grants.contains("region.set")) throw new IllegalStateException("需要 worldedit.region.set");
        if ((action.equals("undo") || action.equals("redo")) && !grants.contains(action)) {
            throw new IllegalStateException("没有历史操作权限 " + action);
        }
    }

    State read() {
        var fields = new Properties();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            fields.load(reader);
        } catch (NoSuchFileException absent) {
            return new State(0, new UUID(0, 0), null);
        } catch (IOException failed) {
            throw new IllegalStateException("无法读取图层 " + key, failed);
        }
        if (!"1".equals(fields.getProperty("schema")) || !dimension.equals(fields.getProperty("dimension"))
                || !tool.equals(fields.getProperty("tool")) || !key.equals(fields.getProperty("key"))) {
            throw new IllegalStateException("图层版本或归属不符，已保留原件");
        }
        var values = new HashMap<String, String>();
        fields.forEach((k, v) -> values.put((String) k, (String) v));
        long revision = Long.parseLong(values.getOrDefault("revision", ""));
        if (revision <= 0) throw new IllegalStateException("无效的对象修订");
        var token = UUID.fromString(values.getOrDefault("token", ""));
        var value = switch (values.getOrDefault("present", "")) {
            case "true" -> ToolData.read(values);
            case "false" -> null;
            default -> throw new IllegalStateException("图层数据不完整");
        };
        return new State(revision, token, value);
    }

    State require(long expected) {
        var current = read();
        if (current.revision != expected) {
            throw new IllegalStateException("对象 " + key + " 修订冲突，预期 " + expected + "，实际 "
                    + current.revision + "。请重新读取");
        }
        return current;
    }

    Delta plan(long expected, ToolObject value) {
        var old = require(expected);
        if (Objects.equals(old.value, value)) throw new IllegalArgumentException("对象没有改变");
        return new Delta(old, new State(Math.incrementExact(old.revision), UUID.randomUUID(), value));
    }

    Delta inverse(Delta change) {
        var current = read();
        if (!current.token.equals(change.after.token) || !Objects.equals(current.value, change.after.value)) {
            throw new IllegalStateException("对象已由其他操作更改，不能覆盖 " + key);
        }
        return new Delta(current, new State(Math.incrementExact(current.revision), change.before.token, change.before.value));
    }

    State publish(Delta change) {
        if (!require(change.before.revision).equals(change.before)) throw new IllegalStateException("图层内容已变化");
        var next = change.after;
        var fields = new Properties();
        fields.setProperty("schema", "1");
        fields.setProperty("dimension", dimension);
        fields.setProperty("tool", tool);
        fields.setProperty("key", key);
        fields.setProperty("revision", Long.toString(next.revision));
        fields.setProperty("token", next.token.toString());
        fields.setProperty("present", Boolean.toString(next.value != null));
        if (next.value != null) {
            var data = new HashMap<String, String>();
            ToolData.write(data, next.value);
            fields.putAll(data);
        }
        try {
            Files.createDirectories(file.getParent());
            var pending = file.resolveSibling(file.getFileName() + ".pending");
            try (var writer = Files.newBufferedWriter(pending, StandardCharsets.UTF_8)) {
                fields.store(writer, "Voxitect tool layer");
            }
            Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return next;
        } catch (IOException failed) {
            throw new IllegalStateException("图层原子写入失败 " + key, failed);
        }
    }

    Path export(long revision) {
        if (require(revision).value == null) throw new IllegalStateException("没有可以导出的对象");
        try {
            var folder = Files.createDirectories(file.resolveSibling("exports"));
            var output = folder.resolve(key + "-r" + revision + "-" + UUID.randomUUID() + ".properties");
            return Files.copy(file, output);
        } catch (IOException failed) {
            throw new IllegalStateException("对象导出失败 " + key, failed);
        }
    }
}
