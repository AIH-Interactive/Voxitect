// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Blueprint;
import top.aihmc.voxitect.protocol.BlueprintFiles;
import top.aihmc.voxitect.protocol.BlueprintFiles.Entry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** All file operations run on the platform's I/O executor. Only server-resolved entries can be used. */
record LibraryStore(LibraryConfig config, UUID player, EngineFolder engine) {
    record EngineFolder(Path root, boolean personal, boolean otherPlayers) {}
    record Stored(String scope, UUID author, Entry entry) {}

    private static UUID owner(String name) {
        if (name.length() != 36) return null;
        try {
            UUID uuid = UUID.fromString(name);
            return uuid.toString().equalsIgnoreCase(name) ? uuid : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private BlueprintFiles files(String scope, UUID author) {
        return switch (scope) {
            case "private", "public" -> {
                if (author == null || scope.equals("private") && !player.equals(author)) {
                    throw new IllegalArgumentException("无权访问其他玩家的个人库");
                }
                yield new BlueprintFiles(config.root().resolve(scope).resolve(author.toString()));
            }
            case "engine" -> {
                if (!config.engineReadOnly() || engine == null) throw new IllegalArgumentException("原目录未授权");
                yield new BlueprintFiles(engine.root());
            }
            default -> throw new IllegalArgumentException("蓝图库无效");
        };
    }

    List<Stored> entries(String scope) throws IOException {
        var result = new ArrayList<Stored>();
        switch (scope) {
            case "public" -> {
                var shared = config.root().resolve("public").toAbsolutePath().normalize();
                if (!Files.isDirectory(shared, NOFOLLOW_LINKS)) return List.of();
                if (!shared.toRealPath().equals(shared)) throw new IOException("公共蓝图库路径无效");
                try (var children = Files.newDirectoryStream(shared)) {
                    for (var dir : children) {
                        UUID author = owner(dir.getFileName().toString());
                        if (author == null || !Files.isDirectory(dir, NOFOLLOW_LINKS)) continue;
                        for (var file : files(scope, author).entries()) result.add(new Stored(scope, author, file));
                    }
                }
            }
            case "engine" -> {
                var original = files(scope, null);
                for (var entry : original.entries(name -> {
                    var author = owner(name);
                    return !engine.personal() || author == null || player.equals(author) || engine.otherPlayers();
                })) result.add(new Stored(scope, null, entry));
            }
            default -> {
                for (var file : files(scope, player).entries()) result.add(new Stored(scope, player, file));
            }
        }
        result.sort(Comparator.comparing((Stored f) -> f.entry().path(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(f -> String.valueOf(f.author())));
        return List.copyOf(result);
    }

    void verify(Stored file) throws IOException {
        files(file.scope(), file.author()).verify(file.entry());
    }

    byte[] read(Stored file, Blueprint.Limits limits) throws IOException {
        return files(file.scope(), file.author()).read(file.entry(), limits);
    }

    private void requireOwned(String scope, Stored expected) {
        if (scope.equals("engine") || expected != null &&
                (!player.equals(expected.author()) || !scope.equals(expected.scope()))) {
            throw new IllegalArgumentException("只能修改自己的作品，原引擎目录为只读");
        }
    }

    Stored save(String scope, String path, byte[] bytes, Stored expected) throws IOException {
        requireOwned(scope, expected);
        Entry result = files(scope, player).write(path, bytes, expected == null ? null : expected.entry());
        return new Stored(scope, player, result);
    }

    void delete(Stored expected) throws IOException {
        requireOwned(expected.scope(), expected);
        files(expected.scope(), player).delete(expected.entry());
    }
}
