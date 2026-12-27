// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Files are addressed below a trusted root. The visible name never selects another player's root. */
public final class BlueprintFiles {
    private static final Pattern DEVICES = Pattern.compile("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\\..*)?");
    private static final Pattern INVALID = Pattern.compile("[\\p{Cntrl}\\\\:*?\"<>|]");
    private final Path root;

    public record Entry(String path, long bytes, String revision) {}

    public BlueprintFiles(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public static String name(String raw) {
        validate(raw);
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".schematic")) throw new IllegalArgumentException("请使用 .schem 文件名");
        String path = lower.endsWith(".schem") ? raw : raw + ".schem";
        validate(path);
        return path;
    }

    public static void validate(String path) {
        String[] parts = path.split("/", -1);
        if (path.length() > 220 || parts.length > 16 || INVALID.matcher(path).find()) {
            throw new IllegalArgumentException("蓝图相对路径无效或过长");
        }
        for (var part : parts) {
            if (part.isBlank() || !part.strip().equals(part) || part.endsWith(".") || part.startsWith(".")
                    || DEVICES.matcher(part).matches()) {
                throw new IllegalArgumentException("请输入库内的有效相对路径");
            }
        }
    }

    private static Path directory(Path parent, boolean create) throws IOException {
        if (parent == null || parent.getParent() == null) return parent;
        if (!Files.exists(parent, NOFOLLOW_LINKS)) {
            if (!create) return parent;
            directory(parent.getParent(), true);
            try {
                Files.createDirectory(parent);
            } catch (java.nio.file.FileAlreadyExistsException concurrent) {
                if (!Files.isDirectory(parent, NOFOLLOW_LINKS)) throw concurrent;
            }
        }
        if (!Files.isDirectory(parent, NOFOLLOW_LINKS) || Files.isSymbolicLink(parent)
                || !parent.toRealPath().equals(parent)) throw new IOException("不允许使用链接目录");
        return parent;
    }

    private Path resolve(String path, boolean create) throws IOException {
        validate(path);
        var file = root.resolve(path).normalize();
        if (!file.startsWith(root)) throw new IOException("路径超出蓝图库");
        directory(root, create);
        directory(file.getParent(), create);
        if (Files.isSymbolicLink(file)) throw new IOException("不允许使用链接文件");
        return file;
    }

    private Entry describe(Path file) throws IOException {
        var stat = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!stat.isRegularFile() || !file.toRealPath().equals(file)) throw new IOException("仅允许库内的普通文件");
        String path = root.relativize(file).toString().replace('\\', '/');
        String key = path + '\n' + stat.fileKey() + '\n' + stat.lastModifiedTime().to(TimeUnit.NANOSECONDS)
                + '\n' + stat.creationTime() + '\n' + stat.size();
        return new Entry(path, stat.size(), Transfer.digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    public List<Entry> entries() throws IOException {
        return entries(ignored -> true);
    }

    public List<Entry> entries(Predicate<String> includeFolder) throws IOException {
        if (!Files.exists(root, NOFOLLOW_LINKS)) return List.of();
        directory(root, false);
        var entries = new ArrayList<Entry>();
        Files.walkFileTree(root, java.util.Set.of(), 16, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes stat) throws IOException {
                if (!root.equals(folder) && (!includeFolder.test(folder.getFileName().toString())
                        || !folder.toRealPath().equals(folder))) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes stat) throws IOException {
                if (!stat.isRegularFile() || stat.isSymbolicLink()) return FileVisitResult.CONTINUE;
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!name.endsWith(".schem") && !name.endsWith(".schematic")) return FileVisitResult.CONTINUE;
                try {
                    validate(root.relativize(file).toString().replace('\\', '/'));
                } catch (IllegalArgumentException invalidName) {
                    return FileVisitResult.CONTINUE;
                }
                entries.add(describe(file));
                return FileVisitResult.CONTINUE;
            }
        });
        entries.sort(Comparator.comparing(Entry::path, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(entries);
    }

    private Path checked(Entry expected) throws IOException {
        Path file = resolve(expected.path(), false);
        if (!Files.exists(file, NOFOLLOW_LINKS) || !describe(file).equals(expected)) {
            throw new IOException("蓝图已变化，请刷新后重试");
        }
        return file;
    }

    public void verify(Entry expected) throws IOException {
        checked(expected);
    }

    public byte[] read(Entry entry, Blueprint.Limits limits) throws IOException {
        Path file = checked(entry);
        limits.checkBytes(entry.bytes());
        try (InputStream input = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes((int) entry.bytes());
            if (bytes.length != entry.bytes() || input.read() != -1) throw new IOException("读取时蓝图已变化");
            checked(entry);
            return bytes;
        }
    }

    public Entry write(String name, byte[] data, Entry expected) throws IOException {
        var file = resolve(name(name), true);
        if (expected != null && !file.equals(checked(expected))) throw new IOException("请重新确认覆盖目标");
        Path temp = Files.createTempFile(file.getParent(), ".voxitect-", ".tmp");
        try {
            Files.write(temp, data);
            if (expected == null) {
                Files.move(temp, file);
            } else {
                checked(expected);
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            return describe(file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public void delete(Entry expected) throws IOException {
        Files.delete(checked(expected));
    }
}
