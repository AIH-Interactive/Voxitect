// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import top.aihmc.voxitect.protocol.Cell;

import java.util.List;

/** Uses the packaged client on native Minecraft connections, including protocol translation. */
final class BridgeMatrixProbe extends RemoteProbe {
    private Cell start;
    private String original;
    private String missing;
    private int remaining = 120;

    private boolean visible(Minecraft client, String expected) {
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 4; z++) {
                if (!expected.equals(block(client, start.offset(x, 0, z)))) {
                    require(--remaining >= 0, "Waiting for visible blocks of " + expected);
                    return false;
                }
            }
        }
        remaining = 120;
        return true;
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        switch (step) {
            case 0 -> {
                require(editor.materialsReady && editor.materials.contains("minecraft:blue_concrete"), editor.status);
                require(List.of("Paper", "Spigot").contains(editor.server), editor.server);
                require(editor.allowed("region.set") && editor.allowed("undo"), "Missing engine permissions");
                var position = client.player.blockPosition();
                start = new Cell(position.getX() - 3, position.getY() - 1, position.getZ() - 2);
                original = block(client, start);
                require(original.equals("minecraft:stone"), original);
                editor.camera.overhead(client.player.position(), 13);
                editor.select(start, start.offset(5, 0, 3), "box");
                next(3);
            }
            case 1 -> {
                require(editor.volume == 24, editor.status);
                editor.sample(start, false);
                next(2);
            }
            case 2 -> {
                require(editor.block.equals(original), editor.block);
                missing = BuiltInRegistries.BLOCK.keySet().stream().map(Object::toString)
                        .filter(id -> id.startsWith("minecraft:") && !editor.materials.contains(id))
                        .sorted().findFirst().orElse(null);
                if (missing != null) {
                    editor.block = missing;
                    editor.fill(false);
                }
                next(2);
            }
            case 3 -> {
                if (missing != null) {
                    require(!editor.hasDraft() && editor.status.contains("不支持"), missing + " / " + editor.status);
                }
                editor.block = "minecraft:blue_concrete";
                editor.fill(false);
                next(5);
            }
            case 4 -> {
                require(editor.samples.size() == 24 && editor.changes == 24, editor.status);
                require(visible(client, original), "Premature world edit");
                capture(client, "preview");
                editor.confirm();
                next(6);
            }
            case 5 -> {
                require(editor.status.contains("24 / 24"), editor.status);
                if (!visible(client, editor.block)) return false;
                capture(client, "written");
                editor.timeline.refresh();
                next(3);
            }
            case 6 -> {
                var page = editor.timeline.page;
                require(page != null && page.cursor() == 1 && page.total() == 1 && page.rows().get(page.rows().size() - 1).changes() == 24,
                        editor.status + " · " + page);
                require(page.rows().get(page.rows().size() - 1).reverse(), "Missing inverse record");
                editor.timeline.page = null;
                editor.history(false);
                next(6);
            }
            case 7 -> {
                require(editor.status.contains("已撤销"), editor.status);
                if (!visible(client, original)) return false;
                capture(client, "undone");
                editor.history(true);
                next(6);
            }
            case 8 -> {
                require(editor.status.contains("已重做"), editor.status);
                if (!visible(client, "minecraft:blue_concrete")) return false;
                capture(client, "redone");
                editor.library.open("private");
                next(4);
            }
            case 9 -> {
                require(editor.library.status.equals("共 0 项"), editor.library.status);
                System.out.println("BRIDGE_CLIENT PASS " + editor.server + " " + editor.engine
                        + " selected=24 preview=24 visible=24 history=1 undo=24 redo=24 private=0 missing=" + missing);
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
