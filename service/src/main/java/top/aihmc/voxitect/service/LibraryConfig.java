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
            var settings = new Properties();
            try (var stream = Files.newBufferedReader(file)) {
                settings.load(stream);
            }
            long bytes = Long.parseLong(settings.getProperty("max-file-bytes", "16777216").strip());
            long cells = Long.parseLong(settings.getProperty("max-cells", "262144").strip());
            String include = settings.getProperty("engine-read-only", "false").strip();
            if (!include.equalsIgnoreCase("true") && !include.equalsIgnoreCase("false")) {
                throw new IllegalArgumentException("engine-read-only must be true or false");
            }
            return new LibraryConfig(directory.resolve("blueprints"), new Blueprint.Limits(bytes, cells),
                    Boolean.parseBoolean(include));
        } catch (IOException | IllegalArgumentException invalid) {
            throw new IllegalStateException("无法读取 Voxitect 蓝图设置，请检查 blueprints.properties", invalid);
        }
    }

    Blueprint.Limits limits(boolean administrator) {
        return administrator ? Blueprint.Limits.UNLIMITED : standard;
    }
}
