// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Blueprint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

record LibraryConfig(Path root, Blueprint.Limits standard, boolean engineReadOnly) {
    private static final String DEFAULTS = """
            # Per-file limits. voxitect.admin bypasses only these two values.
            max-file-bytes=16777216
            max-cells=262144
            # List authorized files from the existing WE/FAWE directory. Never write to it.
            engine-read-only=false
            """;

    static LibraryConfig open(Path directory) {
        try {
            Files.createDirectories(directory);
            var file = directory.resolve("blueprints.properties");
            if (Files.notExists(file)) Files.writeString(file, DEFAULTS, StandardOpenOption.CREATE_NEW);
        } catch (IOException failure) {
            throw new IllegalStateException("无法创建 Voxitect 蓝图设置，请检查 blueprints.properties", failure);
        }
        return read(directory);
    }

    static LibraryConfig read(Path directory) {
        var file = directory.resolve("blueprints.properties");
        try {
            var settings = new Properties();
            try (var stream = Files.newBufferedReader(file)) {
                settings.load(stream);
            }
            long bytes = positive(settings, "max-file-bytes");
            long cells = positive(settings, "max-cells");
            String include = settings.getProperty("engine-read-only", "").strip();
            if (!include.equalsIgnoreCase("true") && !include.equalsIgnoreCase("false")) {
                throw new IllegalArgumentException("engine-read-only 必须为 true 或 false");
            }
            return new LibraryConfig(directory.resolve("blueprints"), new Blueprint.Limits(bytes, cells),
                    Boolean.parseBoolean(include));
        } catch (IOException failure) {
            throw new IllegalStateException("无法读取 blueprints.properties，请检查文件和读权限", failure);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("blueprints.properties 配置错误 · " + invalid.getMessage(), invalid);
        }
    }

    private static long positive(Properties settings, String key) {
        try {
            long value = Long.parseLong(settings.getProperty(key, "").strip());
            if (value > 0) return value;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(key + " 必须为正整数", invalid);
        }
        throw new IllegalArgumentException(key + " 必须为正整数");
    }

    String summary() {
        return "max-file-bytes=" + standard.bytes() + " max-cells=" + standard.cells()
                + " engine-read-only=" + engineReadOnly;
    }

    Blueprint.Limits limits(boolean administrator) {
        return administrator ? Blueprint.Limits.UNLIMITED : standard;
    }
}
