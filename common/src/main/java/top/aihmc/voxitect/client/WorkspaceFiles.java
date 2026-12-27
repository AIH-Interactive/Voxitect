// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonParseException;
import com.sk89q.worldedit.math.BlockVector3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Local editor data, never part of the WorldEdit clipboard, history or game save. */
final class WorkspaceFiles {
    // The multiplayer client can open its preferences without WorldEdit installed.
    static final class WorldJson {
        // WE 7.2 uses an immutable class without a Gson constructor. Keep the same x/y/z JSON.
        private record Coordinates(Integer x, Integer y, Integer z) {}

        private static final JsonDeserializer<BlockVector3> VECTOR = (element, type, context) -> {
            Coordinates point = context.deserialize(element, Coordinates.class);
            if (point.x == null || point.y == null || point.z == null) {
                throw new JsonParseException("方块坐标缺少分量");
            }
            return BlockVector3.at(point.x, point.y, point.z);
        };
        static final Gson JSON = new GsonBuilder().disableJdkUnsafe()
                .registerTypeAdapter(BlockVector3.class, VECTOR).create();
    }

    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private final Path directory;
    private final Gson json;

    static WorkspaceFiles preferences(Path directory) {
        return new WorkspaceFiles(directory, new GsonBuilder().disableJdkUnsafe().create());
    }

    WorkspaceFiles(Path directory) {
        this(directory, WorldJson.JSON);
    }

    private WorkspaceFiles(Path directory, Gson json) {
        this.json = json;
        this.directory = directory;
    }

    AnnotationImages images() {
        return new AnnotationImages(directory.getParent().getParent().resolve("images"));
    }

    <T> T read(String name, Class<T> type, T initial) throws IOException {
        Path file = directory.resolve(name);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return initial;
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES) {
            throw new IOException("文件不是普通文件或超过 8 MiB");
        }
        try {
            T result = json.fromJson(Files.readString(file), type);
            if (result == null) {
                throw new IOException("工作区数据为空");
            }
            return result;
        } catch (JsonParseException invalid) {
            throw new IOException("工作区数据格式错误", invalid);
        }
    }

    void write(String name, Object content) throws IOException {
        byte[] bytes = json.toJson(content).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) {
            throw new IOException("工作区数据超过 8 MiB，请减少内容");
        }
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, name, ".tmp");
        try {
            Files.write(temporary, bytes);
            Files.move(temporary, directory.resolve(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
