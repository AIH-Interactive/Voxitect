// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.HistoryPage;
import top.aihmc.voxitect.protocol.Tool;

final class RemoteAdvancedProbe extends RemoteProbe {
    private Cell center;
    private int reviewFrames;

    private Cell at(int x, int z) {
        return center.offset(x, 0, z);
    }

    private static void change(Minecraft client, Cell p, String block) {
        client.player.connection.sendCommand("setblock " + p.x() + " " + p.y() + " " + p.z() + " " + block);
    }

    private static HistoryPage.Row row(RemoteHistory history, int index) {
        require(history.page != null, history.error);
        return history.page.rows().stream().filter(item -> item.position() == index).findFirst().orElseThrow();
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        var tools = editor.tools;
        var history = editor.timeline;
        switch (step) {
            case 0 -> {
                var p = client.player.blockPosition();
                center = new Cell(p.getX(), p.getY() - 1, p.getZ());
                editor.camera.overhead(client.player.position(), 25);
                editor.select(at(-8, -8), at(8, 8), "box");
                next(5);
            }
            case 1 -> {
                require(editor.volume == 289, editor.status);
                tools.choose(Tool.EXPRESSION);
                editor.block = "minecraft:yellow_concrete";
                editor.from = "minecraft:blue_concrete";
                tools.formula = "d > 7 ? 0 : (dx + dz) % 2 == 0 ? 1 : -1";
                tools.submit();
                next(6);
            }
            case 2 -> {
                require(editor.changes == 149 && editor.steps == 1, editor.status);
                require(block(client, center).equals("minecraft:stone"), "Preview wrote to world");
                capture(client, "expression");
                tools.formula = "d == 0 ? 1 : 0";
                tools.press(at(1, 0), null);
                tools.release();
                next(4);
            }
            case 3 -> {
                require(editor.steps == 2 && editor.samples.get(at(1, 0)).endsWith("yellow_concrete"), editor.status);
                editor.history(false);
                next(3);
            }
            case 4 -> {
                require(editor.cursor == 1 && editor.samples.get(at(1, 0)).endsWith("blue_concrete"), editor.status);
                editor.confirm();
                next(8);
            }
            case 5 -> {
                require(block(client, at(1, 0)).endsWith("blue_concrete") && block(client, center).endsWith("yellow_concrete"),
                        editor.status);
                change(client, at(-4, 0), "glass");
                history.refresh();
                next(6);
            }
            case 6 -> {
                require(block(client, at(-4, 0)).equals("minecraft:glass"), "First external edit");
                var first = row(history, 1);
                require(first.reverse() && first.changes() == 149, first.toString());
                history.reverse(first);
                next(6);
            }
            case 7 -> {
                require(editor.changes == 148 && editor.status.contains("冲突跳过 1 格"), editor.status);
                require(editor.conflicts.points().equals(java.util.List.of(at(-4, 0))), editor.conflicts.toString());
                capture(client, "reverse");
                change(client, at(4, 0), "obsidian");
                next(5);
            }
            case 8 -> {
                if (editor.conflicts.total() < 2 || reviewFrames++ < 3) return false;
                require(editor.conflicts.points().containsAll(java.util.List.of(at(-4, 0), at(4, 0))),
                        editor.conflicts.toString());
                require(block(client, at(4, 0)).equals("minecraft:obsidian"), "Second external edit");
                require(editor.estimatedChanges() == 147 && editor.highlighted() == 147, "Stale recovery counts");
                System.out.println("REVERSE_REVIEW " + editor.conflicts);
                capture(client, "reverse-late");
                editor.confirm();
                next(8);
            }
            case 9 -> {
                require(editor.conflicts.total() == 0, "Conflict markers survived confirm");
                require(editor.status.contains("冲突跳过 2 格") && editor.status.contains("147 / 147"), editor.status);
                require(block(client, center).equals("minecraft:stone") && block(client, at(-4, 0)).endsWith("glass")
                        && block(client, at(4, 0)).endsWith("obsidian"), "Conflicting cells overwritten");
                history.refresh();
                next(5);
            }
            case 10 -> {
                require(row(history, 2).changes() == 147, editor.status);
                history.seek(row(history, 1));
                next(7);
            }
            case 11 -> {
                require(history.page.cursor() == 1 && block(client, center).endsWith("yellow_concrete"), editor.status);
                capture(client, "history");
                history.seek(row(history, 2));
                next(7);
            }
            case 12 -> {
                require(history.page.cursor() == 2 && block(client, center).endsWith("stone"), editor.status);
                history.page = null;
                tools.choose(Tool.FLUID);
                editor.select(at(-7, -7).offset(0, 1, 0), at(-1, -1).offset(0, 1, 0), "box");
                next(4);
            }
            case 13 -> {
                tools.fluidSteps = 3;
                tools.press(at(-4, -4), new Cell(0, 1, 0));
                tools.release();
                tools.submit();
                next(5);
            }
            case 14 -> {
                require(editor.changes == 25 && editor.status.contains("自然流动"), editor.status);
                require(block(client, at(-4, -4).offset(0, 1, 0)).endsWith("air"), "Premature propagation");
                capture(client, "fluid");
                editor.confirm();
                next(5);
            }
            case 15 -> {
                require(block(client, at(-4, -4).offset(0, 1, 0)).endsWith("water"), editor.status);
                editor.history(false);
                next(5);
            }
            case 16 -> {
                require(block(client, at(-4, -4).offset(0, 1, 0)).endsWith("air"), editor.status);
                System.out.println("REMOTE_ADVANCED PASS brush=149 reverse=147 conflicts=2 water=25");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
