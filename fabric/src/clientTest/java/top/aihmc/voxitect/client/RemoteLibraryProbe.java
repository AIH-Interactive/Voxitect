// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.LibraryPage;
import top.aihmc.voxitect.protocol.Tool;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class RemoteLibraryProbe extends RemoteProbe {
    private static final String SHORT = "道路/混凝土短路.schem";
    private Cell center;
    private Path root;
    private String unique;

    private static LibraryPage.Row item(RemoteLibrary library, String path) {
        return library.page.rows().stream().filter(r -> r.path().equals(path)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + path + ": " + library.status));
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        var library = editor.library;
        var tools = editor.tools;
        System.out.println("LIBRARY_STEP " + step + " " + library.status + " " + library.localResult + " " + library.serverResult);
        switch (step) {
            case 0 -> {
                var p = client.player.blockPosition();
                center = new Cell(p.getX(), p.getY() - 1, p.getZ());
                editor.camera.overhead(client.player.position(), 36);
                root = client.gameDirectory.toPath().resolve("config/voxitect/blueprints");
                unique = "下载/" + Long.toUnsignedString(editor.session, 36);
                require(library.canBrowse("private") && library.canBrowse("public"), "Missing server categories");
                require(!library.canBrowse("engine") && library.maxBytes == 16777216 && library.maxCells == 262144,
                        "Incorrect dedicated server defaults");
                library.open("local");
                next(5);
            }
            case 1 -> {
                library.select(item(library, SHORT));
                next(7);
            }
            case 2 -> {
                require(library.model(library.selected).cells().size() == 27, "Local Sponge model");
                capture(client, "local");
                next(2);
            }
            case 3 -> {
                library.save("server", "private", "道路/临时短路", true, false);
                next(4);
            }
            case 4 -> {
                require(library.serverResult.contains("已保存"), library.serverResult);
                library.open("private");
                next(4);
            }
            case 5 -> {
                require(library.page.total() == 1, library.status);
                library.navigate("");
                next(3);
            }
            case 6 -> {
                var dir = item(library, "道路");
                require(dir.folder(), "Not a directory");
                library.select(dir);
                next(4);
            }
            case 7 -> {
                library.select(item(library, "道路/临时短路.schem"));
                next(8);
            }
            case 8 -> {
                require(library.model(library.selected).cells().size() == 27, library.status);
                require(!Files.exists(root.resolve("道路/临时短路.schem")), "Implicit download");
                capture(client, "private");
                next(3);
            }
            case 9 -> {
                library.save("server", "public", "市政/双向公路", true, false);
                next(4);
            }
            case 10 -> {
                require(library.serverResult.contains("已保存"), library.serverResult);
                library.all = true;
                library.open("public");
                next(4);
            }
            case 11 -> {
                library.select(item(library, "市政/双向公路.schem"));
                next(6);
            }
            case 12 -> {
                require(library.canDelete() && library.model(library.selected).cells().size() == 27, library.status);
                capture(client, "public");
                next(3);
            }
            case 13 -> {
                library.save("both", "private", SHORT, true, false);
                next(6);
            }
            case 14 -> {
                require(library.canRetryLocal() && !library.canRetryServer()
                        && library.serverResult.contains("已保存"), "Expected local-only failure");
                capture(client, "partial");
                next(2);
            }
            case 15 -> {
                library.retry(true, unique + "-本地");
                next(4);
            }
            case 16 -> {
                require(!library.canRetryLocal() && Files.isRegularFile(root.resolve(unique + "-本地.schem")),
                        library.localResult);
                library.save("server", "private", unique, true, false);
                next(3);
            }
            case 17 -> {
                require(library.serverResult.contains("已保存"), library.serverResult);
                library.save("both", "private", unique, true, false);
                next(4);
            }
            case 18 -> {
                require(!library.canRetryLocal() && library.canRetryServer() && Files.isRegularFile(root.resolve(unique + ".schem")),
                        "Expected server-only failure");
                library.retry(false, "道路/服务器重试");
                next(4);
            }
            case 19 -> {
                require(!library.canRetryServer() && library.serverResult.contains("已保存"), library.serverResult);
                library.load(Tool.SWEEP);
                next(4);
            }
            case 20 -> {
                require(!library.visible && tools.tool == Tool.SWEEP, library.status);
                tools.bezier = true;
                tools.points.addAll(List.of(center.offset(-10, 0, -10), center.offset(-10, 0, 10), center.offset(11, 0, 10)));
                tools.submit();
                next(6);
            }
            case 21 -> {
                require(editor.changes > 220 && editor.hasDraft(), editor.status);
                editor.confirm();
                next(8);
            }
            case 22 -> {
                require(block(client, center.offset(11, 0, 10)).equals("minecraft:white_concrete"), editor.status);
                capture(client, "sweep");
                next(2);
            }
            case 23 -> {
                editor.history(false);
                next(8);
            }
            case 24 -> {
                require(block(client, center.offset(11, 0, 10)).equals("minecraft:stone"), "Server library undo");
                library.open("local");
                next(3);
            }
            case 25 -> {
                library.select(item(library, "道路/标准段.schem"));
                next(4);
            }
            case 26 -> {
                library.load(Tool.PASTE);
                next(4);
            }
            case 27 -> {
                require(tools.tool == Tool.PASTE && !library.visible, library.status);
                tools.points.add(center.offset(0, 0, -8));
                tools.submit();
                next(5);
            }
            case 28 -> {
                require(editor.changes == 144, editor.status);
                editor.confirm();
                next(10);
            }
            case 29 -> {
                for (int z = -8; z < 8; z++) {
                    for (int x = -4; x <= 4; x++) {
                        var expected = x == 0 ? "minecraft:white_concrete" : "minecraft:gray_concrete";
                        require(block(client, center.offset(x, 0, z)).equals(expected), "Local road mismatch");
                    }
                }
                editor.select(center.offset(-4, 0, -8), center.offset(4, 0, 7), "box");
                next(4);
            }
            case 30 -> {
                editor.copy();
                next(4);
            }
            case 31 -> {
                library.save("both", "private", unique + "-剪贴板", false, false);
                next(5);
            }
            case 32 -> {
                require(library.localResult.contains("已保存") && library.serverResult.contains("已保存"),
                        library.localResult + library.serverResult);
                require(Files.isRegularFile(root.resolve(unique + "-剪贴板.schem")), "Missing clipboard export");
                editor.history(false);
                next(8);
            }
            case 33 -> {
                require(block(client, center).equals("minecraft:stone"), "Local road undo");
                System.out.println("REMOTE_LIBRARY PASS folders, three-way save, independent retries, upload, paste, sweep and undo");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
