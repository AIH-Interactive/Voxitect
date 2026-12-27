// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Tool;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The two running clients share only readiness markers. All observations come from their own game connection. */
public final class PairProbe extends RemoteProbe {
    private static final Cell A = new Cell(-6, -61, -2);
    private static final Cell B = new Cell(5, -61, 2);
    private static final Cell STRIP = new Cell(0, -61, -2);
    private static final Vec3 TARGET = new Vec3(0, -60, 0);
    private final boolean owner;
    private final Path sync = Path.of(System.getenv("VOXITECT_PAIR_SYNC"));
    private RemoteEditor previous;
    private int reviewFrames;
    private final boolean review = "1".equals(System.getenv("VOXITECT_REVIEW_PAIR"));

    private static void markers(RemoteEditor editor, Cell origin, int width) {
        require(editor.conflicts.total() == width * 5, editor.conflicts.toString());
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < 5; z++) {
                require(editor.conflicts.points().contains(origin.offset(x, 0, z)), "Missing conflict coordinate");
            }
        }
        System.out.println("PAIR_CONFLICT origin=" + origin + " width=" + width + " length=5 count="
                + editor.conflicts.total() + " draft=" + editor.hasDraft() + " revision=" + editor.revision);
    }

    PairProbe(boolean owner) {
        this.owner = owner;
    }

    private void signal(String name) {
        try {
            Files.createFile(sync.resolve(name));
            System.out.println("PAIR_MARK " + name);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private boolean seen(String name) {
        return Files.isRegularFile(sync.resolve(name));
    }

    public boolean reopen() {
        return !owner && step == 5 && previous != null && !previous.active();
    }

    public boolean changedWorld(Minecraft client) {
        if (owner || step != 40 || previous == null || previous.active()
                || !client.level.dimension().location().toString().equals("minecraft:the_nether")) return false;
        signal("new-world");
        System.out.println("PAIR_GUEST PASS private=0 public=1 denied=3 limit=60 admin=72"
                + " stale=1 wrote=10+12 undo=12 redo=12 dimension=reset");
        return true;
    }

    private boolean both(Minecraft client) {
        var network = client.player.connection;
        var first = network.getPlayerInfo("VoxitectCheck");
        var second = network.getPlayerInfo("VoxitectGuest");
        if (first == null || second == null) return false;
        require(network.getOnlinePlayers().size() == 2 && !first.getProfile().getId().equals(second.getProfile().getId()),
                "Expected two distinct players only");
        return client.level.players().size() == 2;
    }

    private static void checkArea(Minecraft client, Cell origin, int width, int length, String expected) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < length; z++) {
                var p = origin.offset(x, 0, z);
                var actual = block(client, p);
                require(actual.equals("minecraft:" + expected), p + " expected " + expected + " but saw " + actual);
            }
        }
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        if (step == 0) {
            if (!both(client)) return false;
            String name = client.player.getGameProfile().getName();
            require(name.equals(owner ? "VoxitectCheck" : "VoxitectGuest"), name);
            System.out.println("PAIR_JOIN " + name + " id=" + client.player.getUUID() + " peers=2");
        }
        if (review && step == 18) return true;
        if (step >= 30) return disjoint(client, editor);
        if (owner) first(client, editor);
        else second(client, editor);
        return false;
    }

    private void first(Minecraft client, RemoteEditor editor) {
        var library = editor.library;
        switch (step) {
            case 0 -> {
                require(editor.allowed("region.set") && editor.allowed("history.reverse"), "Operator privileges");
                client.player.connection.sendCommand("tp @s -4.5 -60 0.5");
                client.player.connection.sendCommand("tp VoxitectGuest 4.5 -60 0.5");
                next(12);
            }
            case 1 -> {
                editor.camera.overhead(TARGET, 21);
                editor.select(A, B, "box");
                next(5);
            }
            case 2 -> {
                require(editor.volume == 60, editor.status);
                if (review) {
                    step = 6;
                    return;
                }
                editor.copy();
                next(3);
            }
            case 3 -> {
                require(editor.status.contains("复制"), editor.status);
                library.save("server", "private", "双人/私人草稿", false, false);
                next(5);
            }
            case 4 -> {
                require(library.serverResult.contains("已保存"), library.serverResult);
                library.save("server", "public", "双人/公开平台", false, false);
                next(5);
            }
            case 5 -> {
                require(library.serverResult.contains("已保存"), library.serverResult);
                signal("published");
                next(3);
            }
            case 6 -> {
                if (!seen("guest")) return;
                client.player.connection.sendCommand("op VoxitectGuest");
                editor.block = "minecraft:blue_concrete";
                editor.fill(false);
                next(5);
            }
            case 7 -> {
                if (!seen("second-preview")) return;
                require(editor.changes == 60 && both(client), editor.status);
                checkArea(client, A, 12, 5, "stone");
                require(editor.conflicts.total() == 0, "Markers before external change");
                capture(client, review ? "together" : "overlap");
                editor.confirm();
                next(8);
            }
            case 8 -> {
                checkArea(client, A, 12, 5, "blue_concrete");
                signal("first-confirmed");
                next(3);
            }
            case 9 -> {
                if (!seen("strip-written")) return;
                editor.timeline.refresh();
                next(3);
            }
            case 10 -> {
                var page = editor.timeline.page;
                require(page != null && page.cursor() == 1 && page.total() == 1, editor.status);
                editor.timeline.reverse(page.rows().get(page.rows().size() - 1));
                next(4);
            }
            case 11 -> {
                require(editor.changes == 50 && editor.status.contains("冲突跳过 10 格"), editor.status);
                markers(editor, STRIP, 2);
                require(editor.samples.size() == 50 && editor.samples.keySet().stream()
                        .noneMatch(editor.conflicts.points()::contains), "Conflict entered the write set");
                capture(client, "inverse-preview");
                if (review) client.player.connection.sendCommand("setblock 5 -61 2 minecraft:obsidian");
                next(4);
            }
            case 12 -> {
                if (review) {
                    if (editor.conflicts.total() < 11 || reviewFrames++ < 3) return;
                    require(editor.conflicts.total() == 11 && editor.conflicts.points().contains(B), editor.status);
                    require(editor.estimatedChanges() == 49 && editor.highlighted() == 49, "Stale recovery counts");
                    capture(client, "reverse-late");
                }
                checkArea(client, STRIP, 2, 5, "yellow_concrete");
                editor.confirm();
                next(10);
            }
            case 13 -> {
                require(editor.conflicts.total() == 0, "Markers survived the inverse");
                if (review) {
                    require(editor.status.contains("49 / 49") && editor.status.contains("冲突跳过 11 格"), editor.status);
                    checkArea(client, A, 6, 5, "stone");
                    checkArea(client, STRIP, 2, 5, "yellow_concrete");
                    checkArea(client, STRIP.offset(2, 0, 0), 3, 5, "stone");
                    checkArea(client, B.offset(0, 0, -4), 1, 4, "stone");
                    checkArea(client, B, 1, 1, "obsidian");
                    capture(client, "conflicts");
                    System.out.println("PAIR_LATE PASS restored=49 conflicts=11");
                    signal("restored");
                    step = 18;
                    return;
                }
                require(editor.status.contains("50 / 50") && editor.status.contains("冲突跳过 10 格"), editor.status);
                checkArea(client, A, 6, 5, "stone");
                checkArea(client, STRIP, 2, 5, "yellow_concrete");
                checkArea(client, STRIP.offset(2, 0, 0), 4, 5, "stone");
                capture(client, "conflicts");
                signal("restored");
                step = 30;
            }
            default -> throw new AssertionError(step);
        }
    }

    private void second(Minecraft client, RemoteEditor editor) {
        var library = editor.library;
        switch (step) {
            case 0 -> {
                require(library.maxBytes == 4096 && library.maxCells == 60 && !editor.allowed("admin"),
                        "Guest did not receive the configured library limits");
                require(!editor.allowed("region.set") && !editor.allowed("history.reverse")
                        && !editor.tools.allowed(Tool.EXPRESSION) && !editor.tools.allowed(Tool.FLUID), "Guest grants");
                require(library.canBrowse("private") && library.canBrowse("public") && !library.canPublish(),
                        "Guest library access");
                previous = editor;
                if (review) {
                    editor.camera.overhead(TARGET, 21);
                    capture(client, "guest");
                    signal("guest");
                    step = 5;
                    return;
                }
                next(5);
            }
            case 1 -> {
                if (!seen("published")) return;
                editor.camera.overhead(TARGET, 21);
                capture(client, "guest");
                library.open("private");
                next(4);
            }
            case 2 -> {
                require(library.page.total() == 0 && library.status.equals("共 0 项"), library.status);
                library.open("public");
                next(4);
            }
            case 3 -> {
                require(library.page.total() == 1, library.status);
                var row = library.page.rows().get(0);
                require(!row.mine() && row.path().equals("双人/公开平台.schem"), row.toString());
                library.select(row);
                next(7);
            }
            case 4 -> {
                require(!library.canDelete() && !library.canSave("local", true) && !library.canLoad(), library.status);
                require(library.model(library.selected).cells().size() == 60, "Wrong published preview");
                capture(client, "shared");
                signal("guest");
                next(6);
            }
            case 5 -> {
                if (editor == previous) return;
                require(!previous.active() && editor.session != previous.session && editor.allowed("region.set"),
                        "Old guest session survived promotion");
                editor.camera.overhead(TARGET, 21);
                require(editor.allowed("admin"), "Promotion did not grant the size exemption");
                if (review) {
                    editor.select(A, B, "box");
                    step = 9;
                    return;
                }
                editor.select(A, B.offset(0, 0, 1), "box");
                next(3);
            }
            case 6 -> {
                require(editor.volume == 72 && editor.volume > library.maxCells, editor.status);
                editor.copy();
                next(3);
            }
            case 7 -> {
                require(editor.status.contains("复制"), editor.status);
                library.save("server", "private", "双人/超额草稿", false, false);
                next(5);
            }
            case 8 -> {
                require(library.serverResult.contains("已保存"), library.serverResult);
                editor.select(A, B, "box");
                next(3);
            }
            case 9 -> {
                editor.block = "minecraft:yellow_concrete";
                editor.fill(false);
                next(5);
            }
            case 10 -> {
                require(editor.changes == 60 && both(client), editor.status);
                checkArea(client, A, 12, 5, "stone");
                require(editor.conflicts.total() == 0, "Markers before external change");
                capture(client, review ? "together" : "overlap");
                signal("second-preview");
                next(4);
            }
            case 11 -> {
                if (!seen("first-confirmed") || editor.conflicts.total() == 0 || reviewFrames++ < 3) return;
                require(editor.hasDraft() && editor.changes == 60, "Review discarded the draft");
                markers(editor, A, 12);
                capture(client, "conflict-preview");
                checkArea(client, A, 12, 5, "blue_concrete");
                editor.confirm();
                next(5);
            }
            case 12 -> {
                require(!editor.hasDraft() && editor.status.contains("方块已变化"), editor.status);
                checkArea(client, A, 12, 5, "blue_concrete");
                markers(editor, A, 12);
                capture(client, "rejected");
                signal("rejected");
                next(3);
            }
            case 13 -> {
                editor.select(STRIP, STRIP.offset(1, 0, 4), "box");
                next(4);
            }
            case 14 -> {
                editor.fill(false);
                next(2);
            }
            case 15 -> {
                require(editor.changes == 10 && editor.conflicts.total() == 0, editor.status);
                var old = java.util.Map.of("conflicts", "1", "markers", "AAAAAAAAAAAAAAAA");
                editor.update(Message.of(Message.Op.STATUS, 0, editor.session, editor.revision - 1, old));
                editor.update(Message.of(Message.Op.STATUS, 0, previous.session, editor.revision, old));
                require(editor.conflicts.total() == 0, "Accepted an outdated conflict notification");
                editor.confirm();
                next(7);
            }
            case 16 -> {
                checkArea(client, STRIP, 2, 5, "yellow_concrete");
                signal("strip-written");
                next(6);
            }
            case 17 -> {
                if (!seen("restored")) return;
                checkArea(client, STRIP, 2, 5, "yellow_concrete");
                checkArea(client, A, 6, 5, "stone");
                step = review ? 18 : 30;
            }
            default -> throw new AssertionError(step);
        }
    }

    private boolean disjoint(Minecraft client, RemoteEditor editor) {
        var left = A.offset(0, 0, -3);
        var right = left.offset(6, 0, 0);
        var start = owner ? left : right;
        switch (step) {
            case 30 -> {
                editor.select(start, start.offset(5, 0, 1), "box");
                next(4);
            }
            case 31 -> {
                editor.block = owner ? "minecraft:lime_concrete" : "minecraft:orange_concrete";
                editor.fill(false);
                next(4);
            }
            case 32 -> {
                require(editor.changes == 12, editor.status);
                signal(owner ? "left-ready" : "right-ready");
                next(4);
            }
            case 33 -> {
                if (!seen(owner ? "right-ready" : "left-ready")) return false;
                editor.confirm();
                next(7);
            }
            case 34 -> {
                require(editor.status.contains("12 / 12"), editor.status);
                signal(owner ? "left-visible" : "right-visible");
                next(5);
            }
            case 35 -> {
                if (!seen(owner ? "right-visible" : "left-visible")) return false;
                checkArea(client, left, 6, 2, "lime_concrete");
                checkArea(client, right, 6, 2, "orange_concrete");
                checkArea(client, STRIP, 2, 5, "yellow_concrete");
                require(both(client), "Both players must be visible together");
                capture(client, "together");
                if (owner) signal("first-shot");
                editor.timeline.refresh();
                next(5);
            }
            case 36 -> {
                if (!owner && !seen("first-shot")) return false;
                var page = editor.timeline.page;
                require(page != null && page.cursor() == (owner ? 3 : 2) && page.total() == page.cursor(),
                        "History leaked across players: " + page);
                capture(client, "personal-history");
                editor.timeline.page = null;
                if (!owner) editor.history(false);
                next(7);
            }
            case 37 -> {
                if (owner) {
                    if (!seen("new-world")) return false;
                    checkArea(client, right, 6, 2, "orange_concrete");
                    System.out.println("PAIR_OWNER PASS private=1 published=1 wrote=60 restored=50 conflicts=10 separate=12");
                    return true;
                }
                checkArea(client, right, 6, 2, "stone");
                checkArea(client, left, 6, 2, "lime_concrete");
                editor.history(true);
                next(7);
            }
            case 38 -> {
                checkArea(client, right, 6, 2, "orange_concrete");
                editor.block = "minecraft:red_concrete";
                editor.fill(false);
                next(4);
            }
            case 39 -> {
                require(editor.hasDraft() && editor.changes == 12, editor.status);
                previous = editor;
                client.player.connection.sendCommand("execute in minecraft:the_nether run tp @s 0.5 128 0.5");
                next(4);
            }
            case 40 -> { /* Await the real dimension transition and editor invalidation. */ }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
