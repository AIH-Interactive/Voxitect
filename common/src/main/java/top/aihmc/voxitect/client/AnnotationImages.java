// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

final class AnnotationImages {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private final Path directory;

    AnnotationImages(Path directory) {
        this.directory = directory;
    }

    List<String> list() throws IOException {
        Files.createDirectories(directory);
        try (var stream = Files.list(directory)) {
            return stream.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .map(p -> p.getFileName().toString())
                    .filter(s -> s.toLowerCase(Locale.ROOT).endsWith(".png"))
                    .sorted().toList();
        }
    }

    byte[] read(String name) throws IOException {
        if (!name.toLowerCase(Locale.ROOT).endsWith(".png") || name.contains("/") || name.contains("\\")
                || name.contains(":") || name.indexOf(0) >= 0) {
            throw new IOException("请选择 config/voxitect/images 目录中的 PNG");
        }
        Path file = directory.resolve(name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES) {
            throw new IOException("未找到图片或图片超过 4 MiB");
        }
        byte[] data;
        try (var stream = Files.newInputStream(file)) {
            data = stream.readNBytes(MAX_BYTES + 1);
        }
        var header = ByteBuffer.wrap(data);
        if (data.length > MAX_BYTES || data.length < 33 || header.getLong() != 0x89504e470d0a1a0aL
                || header.getInt() != 13 || header.getInt() != 0x49484452) {
            throw new IOException("图片格式错误，请提供 PNG");
        }
        int width = header.getInt();
        int height = header.getInt();
        if (width <= 0 || height <= 0 || width > 1024 || height > 1024) {
            throw new IOException("标注图片宽高不得超过 1024 像素");
        }
        return data;
    }
}
