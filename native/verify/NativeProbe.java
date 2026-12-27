// SPDX-License-Identifier: GPL-3.0-or-later
import imgui.ImGui;
import top.aihmc.voxitect.client.NativeBundle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** Run directly with the packaged mod and its extracted binding on the classpath. No graphics context is needed. */
public final class NativeProbe {
    public static void main(String[] args) throws Exception {
        String target = NativeBundle.platform();
        if (!target.equals(args[0])) {
            throw new AssertionError("Expected " + args[0] + ", got " + target);
        }
        var oldPath = System.getProperty("imgui.library.path");
        var oldName = System.getProperty("imgui.library.name");
        var font = NativeBundle.prepare(Path.of(args[1]));
        if (!Objects.equals(oldPath, System.getProperty("imgui.library.path"))
                || !Objects.equals(oldName, System.getProperty("imgui.library.name"))) {
            throw new AssertionError("ImGui properties leaked");
        }
        int packed = ImGui.colorConvertFloat4ToU32(1.0f, 0.0f, 0.5f, 1.0f);
        if (packed != 0xff8000ff || !ImGui.getVersion().equals("1.92.7") || Files.size(font) == 0) {
            throw new AssertionError("Incorrect native library or missing UI font");
        }
        System.out.printf("JNI PASS %s ImGui=%s RGBA=%08x font=%d%n", target, ImGui.getVersion(), packed, Files.size(font));
    }
}
