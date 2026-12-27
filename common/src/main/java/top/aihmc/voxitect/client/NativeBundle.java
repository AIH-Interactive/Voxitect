// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import top.aihmc.voxitect.EditorFont;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

/** Select by the JVM's architecture, including when it runs under emulation. */
public final class NativeBundle {
    private NativeBundle() {}

    static String target(String system, String architecture, boolean android) throws IOException {
        String os = system.toLowerCase(Locale.ROOT);
        String arch = switch (architecture.toLowerCase(Locale.ROOT)) {
            case "x64", "amd64", "x86_64" -> "x64";
            case "aarch64", "arm64", "arm64-v8a" -> "arm64";
            default -> throw new IOException("Unsupported JVM architecture " + architecture);
        };
        if (os.startsWith("windows")) {
            return "windows-" + arch;
        }
        if (os.startsWith("mac") || os.equals("darwin")) {
            return "macos-" + arch;
        }
        if (os.equals("android") || os.equals("linux") && android) {
            if (arch.equals("arm64")) {
                return "android-arm64-v8a";
            }
        } else if (os.equals("linux")) {
            return "linux-" + arch;
        }
        throw new IOException("Unsupported JVM platform " + system + " " + architecture);
    }

    public static String platform() throws IOException {
        boolean android = System.getProperty("java.runtime.name", "").toLowerCase(Locale.ROOT).contains("android")
                || System.getProperty("java.vm.name", "").equalsIgnoreCase("Dalvik")
                || System.getenv("ANDROID_ROOT") != null && System.getenv("ANDROID_DATA") != null;
        String platform = target(System.getProperty("os.name"), System.getProperty("os.arch"), android);
        if (!platform.startsWith("linux-")) return platform;

        // The launcher may use a different libc from the host distribution, e.g. inside a container.
        try (var maps = Files.newBufferedReader(Path.of("/proc/self/maps"), StandardCharsets.ISO_8859_1)) {
            return linuxTarget(platform, maps);
        } catch (IOException | SecurityException unavailable) {
            throw new IOException("Cannot identify the Linux JVM libc for " + platform
                    + " from /proc/self/maps: " + unavailable.getMessage(), unavailable);
        }
    }

    static String linuxTarget(String platform, BufferedReader maps) throws IOException {
        String machine = platform.equals("linux-x64") ? "x86_64" : "aarch64";
        String glibcLoader = platform.equals("linux-x64") ? "ld-linux-x86-64.so.2" : "ld-linux-aarch64.so.1";
        String loader = "ld-musl-" + machine + ".so.1";
        String libc = "libc.musl-" + machine + ".so.1";
        boolean musl = false;
        boolean glibc = false;
        for (String line; (line = maps.readLine()) != null;) {
            int slash = line.lastIndexOf('/');
            if (slash < 0) continue;
            String name = line.substring(slash + 1);
            if (name.endsWith(" (deleted)")) name = name.substring(0, name.length() - 10);
            musl |= name.equals(loader) || name.equals(libc);
            glibc |= name.equals("libc.so.6") || name.equals(glibcLoader);
        }
        if (glibc == musl) {
            throw new IOException(glibc ? "both glibc and musl are mapped" : "no supported libc is mapped");
        }
        return platform + (glibc ? "-glibc" : "-musl");
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-256 is required by Java", missing);
        }
    }

    // A loaded DLL cannot be replaced on Windows. Give each different binary its own directory.
    private static Path extract(Path cache, String resource) throws IOException {
        byte[] bytes;
        try (var stream = NativeBundle.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IOException("Missing " + resource + " in this Voxitect JAR. Check META-INF/voxitect/platforms.txt");
            }
            bytes = stream.readAllBytes();
        }
        var directory = Files.createDirectories(cache.resolve(digest(bytes)));
        var path = directory.resolve(resource.substring(resource.lastIndexOf('/') + 1));
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) != bytes.length
                || !Arrays.equals(bytes, Files.readAllBytes(path))) {
            var temp = Files.createTempFile(directory, "extract-", ".tmp");
            try {
                Files.write(temp, bytes);
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        return path.toAbsolutePath();
    }

    public static Path prepare(Path cache) throws IOException {
        String platform = platform();
        if (platform.startsWith("android-")) {
            // Android launchers may store the game under a non-executable shared storage mount.
            cache = Path.of(System.getProperty("java.io.tmpdir"), "voxitect");
        }
        String name = System.mapLibraryName("imgui-java64");
        Path library = extract(cache, "/META-INF/voxitect/natives/" + platform + "/" + name);
        Path font = extract(cache, EditorFont.RESOURCE);
        // imgui-java reads these process-wide properties only during static initialization.
        synchronized (ImGui.class) {
            String pathBefore = System.setProperty("imgui.library.path", library.getParent().toString());
            String nameBefore = System.setProperty("imgui.library.name", name);
            try {
                ImGui.getVersion();
            } finally {
                restore("imgui.library.name", nameBefore);
                restore("imgui.library.path", pathBefore);
            }
        }
        return font;
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
