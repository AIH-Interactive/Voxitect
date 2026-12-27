// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class SchematicFiles {
    public record Entry(String path, long size, long modified) {
        public String name() {
            return path.substring(path.lastIndexOf('/') + 1);
        }

        public String folder() {
            return parent(path);
        }
    }

    public record Index(List<Entry> files, List<String> folders) {
        public List<Entry> view(boolean all, String folder, String query) {
            String term = query.strip().toLowerCase(Locale.ROOT);
            return files.stream().filter(file -> all || file.folder().equals(folder))
                    .filter(file -> file.path().toLowerCase(Locale.ROOT).contains(term)).toList();
        }

        public List<String> children(String folder) {
            return folders.stream().filter(path -> parent(path).equals(folder)).toList();
        }
    }

    private SchematicFiles() {}

    public static String parent(String path) {
        int split = path.lastIndexOf('/');
        return split < 0 ? "" : path.substring(0, split);
    }

    private static String key(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    static Entry describe(Path root, Path file) throws IOException {
        var attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isRegularFile() || !file.toRealPath().startsWith(root)) {
            throw new IOException("仅支持蓝图目录中的普通文件");
        }
        return new Entry(key(root, file), attrs.size(), attrs.lastModifiedTime().to(TimeUnit.NANOSECONDS));
    }

    static Index scan(Path directory) throws IOException {
        Path root = directory.toRealPath();
        var files = new ArrayList<Entry>();
        var folders = new ArrayList<String>();
        try (var walk = Files.walk(root)) {
            var iterator = walk.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (path.equals(root) || Files.isSymbolicLink(path)) {
                    continue;
                }
                if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                    folders.add(key(root, path));
                    continue;
                }
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                if ((name.endsWith(".schem") || name.endsWith(".schematic"))
                        && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    files.add(describe(root, path));
                }
            }
        }
        files.sort(Comparator.comparing(Entry::path, String.CASE_INSENSITIVE_ORDER));
        folders.sort(String.CASE_INSENSITIVE_ORDER);
        return new Index(List.copyOf(files), List.copyOf(folders));
    }

    private static Path checked(Path root, String name) throws IOException {
        Path file = root;
        for (String part : name.replace('\\', '/').split("/", -1)) {
            if (part.isBlank() || part.endsWith(".") || !part.equals(part.strip()) || part.contains(":")) {
                throw new IllegalArgumentException("请输入蓝图目录内的有效相对路径");
            }
            file = file.resolve(part);
            if (Files.isSymbolicLink(file)) {
                throw new IOException("不支持链接路径");
            }
        }
        if (!file.normalize().startsWith(root) || !file.getParent().toRealPath().startsWith(root)) {
            throw new IllegalArgumentException("路径超出蓝图目录");
        }
        return file;
    }

    static Path resolve(Path root, Entry expected) throws IOException {
        Path actual = checked(root, expected.path());
        if (!describe(root, actual).equals(expected)) {
            throw new IOException("文件已更改，请刷新蓝图库");
        }
        return actual;
    }

    static Path output(Path root, String input) throws IOException {
        String name = input.strip();
        String lower = name.toLowerCase(Locale.ROOT);
        if (name.isBlank() || name.endsWith("/") || name.endsWith("\\") || lower.endsWith(".schematic")) {
            throw new IllegalArgumentException("请输入新的 .schem 文件名");
        }
        return checked(root, lower.endsWith(".schem") ? name : name + ".schem");
    }
}
