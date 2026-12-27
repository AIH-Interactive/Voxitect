// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import top.aihmc.voxitect.world.AdvancedCheck;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.ShapeOps;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;

public final class AdvancedProbe {
    private static int cursor;
    private static PathDraft.Saved path;
    private static Edits.Preview first;

    private AdvancedProbe() {}

    private static void check(boolean condition, Object message) {
        if (!condition) {
            throw new AssertionError("F12 " + message);
        }
    }

    public static boolean notes() {
        return "OpenGL".equals(System.getProperty("voxitect.test.backend"));
    }

    public static void start(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.tool == EditorState.Tool.EXPRESSION, editor.tool);
        editor.overhead();
        if (notes()) {
            editor.select(EditorState.Tool.RULER);
        } else {
            editor.advanced.formula = "dy == 0 ? (x + z) % 2 == 0 ? 1 : -1 : 0";
        }
    }

    private static BlockVector3 offset(int x, int z) {
        return AdvancedCheck.center.add(x, 0, z);
    }

    public static GizmoProbe.Gesture aim(Minecraft client, int x, int z) {
        var camera = client.gameRenderer.getMainCamera();
        var p = Gizmo.projectPoint(camera.getViewRotationProjectionMatrix(new Matrix4f()), camera.position(),
                1280, 720, offset(x, z));
        check(p != null && p.x() > 80 && p.x() < 990 && p.y() > 75 && p.y() < 650, p);
        return new GizmoProbe.Gesture("point", p.x(), p.y(), p.x(), p.y());
    }

    public static void lasso(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.tool == EditorState.Tool.SHAPE, editor.tool);
        editor.shape.mode(ShapeOps.Mode.LASSO);
        editor.overhead();
    }

    public static void outline(Minecraft client, boolean committed) {
        var editor = EditorProbe.state(client);
        int y = AdvancedCheck.center.y();
        if (committed) {
            check(editor.selection.info().selectedVolume() == 63 && !editor.hasDraft(), editor.status);
        } else {
            check(editor.canConfirm() && editor.shape.view != null, editor.error == null ? editor.status : editor.error);
            var selected = editor.shape.pending.cells().members();
            check(selected.size() == 63 && selected.stream().allMatch(p -> p.y() == y), editor.shape.points + " " + selected);
        }
        System.out.println("COMPARE_TRACE PASS committed=" + committed + " " + editor.status);
    }

    public static void save(Minecraft client) {
        var editor = EditorProbe.state(client);
        first = EditorProbe.pen(client);
        if (notes()) {
            path = editor.path.snapshot();
        }
        editor.select(EditorState.Tool.DRAFTS);
        check(editor.preview == null && editor.tool == EditorState.Tool.DRAFTS, editor.status);
        editor.shelf.load();
        var source = notes() ? EditorState.Tool.PATH : EditorState.Tool.EXPRESSION;
        check(editor.shelf.entries.getFirst().tool() == source, editor.shelf.message);
    }

    public static void restore(Minecraft client) {
        var editor = EditorProbe.state(client);
        editor.shelf.restore(editor.shelf.entries.getFirst());
    }

    public static Edits.Preview restored(Minecraft client) {
        var editor = EditorProbe.state(client);
        var current = EditorProbe.pen(client);
        check(current.id() != first.id() && first.samples().equals(current.samples()) && editor.canConfirm(),
                "restored preview mismatch");
        if (notes()) {
            check(path.equals(editor.path.snapshot()) && editor.gizmo.layout != null, "path re-edit");
        }
        System.out.println("ADV_DRAFT PASS " + editor.tool + " restored=" + current.changes()
                + " old=" + first.id() + " new=" + current.id());
        return current;
    }

    public static void committed(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.shelf.entries.isEmpty() && editor.preview == null && !editor.recent.getFirst().partial(),
                editor.status + editor.shelf.entries);
    }

    public static void mark(Minecraft client) {
        var editor = EditorProbe.state(client);
        var state = editor.history;
        check(editor.tool == EditorState.Tool.HISTORY && state.selected().name().equals("表达式笔刷"), state.timeline);
        cursor = state.timeline.cursor();
        state.mark("棋盘完成");
    }

    public static void seek(Minecraft client, boolean redo) {
        var editor = EditorProbe.state(client);
        var state = editor.history;
        check(state.timeline.rows().get(cursor - 1).marker().equals("棋盘完成"), "missing milestone");
        check(state.timeline.cursor() == (redo ? cursor - 1 : cursor), "wrong cursor");
        state.stage(redo ? cursor : cursor - 1);
        check(editor.canConfirm(), editor.status);
        System.out.println("ADV_SEEK PASS " + editor.draftLabel());
    }

    public static void inverse(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.history.timeline.cursor() == cursor, editor.history.timeline);
        editor.history.reverse();
    }

    public static void fluid(Minecraft client) {
        var editor = EditorProbe.state(client);
        var result = editor.recent.getFirst();
        check(result.name().contains("独立恢复") && result.changes() == first.changes() && !result.partial(), result);
        check(editor.status.contains("冲突跳过 0 格"), editor.status);
        editor.select(EditorState.Tool.FLUID);
        editor.advanced.steps = 4;
        editor.advanced.reach = 6;
        System.out.println("ADV_REVERSE PASS " + result.message());
    }

    public static void water(Minecraft client, boolean cancelled) {
        var editor = EditorProbe.state(client);
        if (cancelled) {
            check(editor.preview == null && editor.advanced.points.isEmpty(), "water cancellation");
        } else {
            check(editor.preview != null && editor.preview.changes() == 41 && editor.preview.note().contains("越界"),
                    editor.status);
        }
        System.out.println("ADV_WATER PASS cancelled=" + cancelled + " " + editor.status);
    }

    public static void ruler(Minecraft client) {
        var editor = EditorProbe.state(client);
        var length = Measurement.of(editor.scene.points);
        check(editor.scene.points.size() == 3 && length.length() == 24 && length.manhattan() == 24
                && Math.abs(length.direct() - Math.sqrt(296)) < 1e-8 && editor.canConfirm(), length);
        check(editor.guides.labels.size() == 3, "ruler labels");
        System.out.println("ADV_RULER PASS " + length);
    }

    public static void box(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.scene.notes.size() == 1 && !editor.hasDraft(), editor.status);
        editor.scene.useBounds();
        check(editor.frameDraft != null && editor.frameDraft.size().equals(BlockVector3.at(15, 1, 11)), editor.frameDraft);
    }

    public static void image(Minecraft client) {
        var editor = EditorProbe.state(client);
        editor.select(EditorState.Tool.NOTE);
        var scene = editor.scene;
        try {
            var directory = client.gameDirectory.toPath().resolve("config/voxitect/images");
            Files.createDirectories(directory);
            var target = directory.resolve("probe-note.png");
            var icon = Identifier.fromNamespaceAndPath("voxitect", "textures/gui/icons/measure_48.png");
            try (var stream = client.getResourceManager().open(icon)) {
                if (Files.notExists(target)) {
                    Files.copy(stream, target);
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        scene.mode(SceneNotes.Kind.IMAGE);
        check(scene.images.contains("probe-note.png"), scene.images);
        scene.image = "probe-note.png";
        scene.text = "门廊图";
        scene.tag = "布局";
    }

    public static void pin(Minecraft client) {
        var editor = EditorProbe.state(client);
        var scene = editor.scene;
        check(scene.notes.size() == 2 && editor.guides.labels.stream().anyMatch(l -> !l.image().isBlank()), "image");
        scene.mode(SceneNotes.Kind.PIN);
        scene.text = "待修复";
        scene.tag = "屋顶";
    }

    public static void moveNote(Minecraft client) {
        var scene = EditorProbe.state(client).scene;
        check(scene.notes.size() == 3 && scene.selected().kind() == SceneNotes.Kind.PIN, scene.notes);
        scene.text = "屋顶缺口";
        scene.rename();
        scene.filter = "屋顶";
        check(scene.notes.stream().filter(scene::matches).count() == 1, "tag filter");
        scene.filter = "";
        scene.mode(SceneNotes.Kind.MOVE);
    }

    public static void shapes(Minecraft client) {
        var editor = EditorProbe.state(client);
        var scene = editor.scene;
        check(scene.selected().points().getFirst().equals(offset(8, -4)), scene.selected());
        scene.mode(SceneNotes.Kind.DRAW);
        scene.text = "步道";
        scene.tag = "布局";
        scene.point(offset(-6, 0), true);
        scene.point(offset(1, 1), false);
        scene.point(offset(4, 0), false);
        editor.confirm();
        scene.mode(SceneNotes.Kind.OUTLINE);
        scene.text = "外沿";
        scene.point(offset(-1, -8), true);
        scene.point(offset(5, -8), true);
        scene.point(offset(5, -5), true);
        editor.confirm();
        var notes = scene.notes;
        scene.load();
        check(notes.equals(scene.notes) && notes.size() == 5, notes);
        System.out.println("ADV_NOTES PASS ruler=1 image=1 pin=1 draw=1 outline=1 filter=1 rename=1 move=1");
    }

    public static void erase(Minecraft client) {
        var editor = EditorProbe.state(client);
        editor.scene.erase();
        check(editor.canConfirm(), "erase pending");
    }

    public static void path(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.scene.notes.size() == 4 && editor.recent.isEmpty(), "local marks in WorldEdit");
        editor.select(EditorState.Tool.PATH);
        editor.path.local = true;
        for (var p : List.of(offset(-5, -8), offset(-5, 2), offset(5, 2), offset(5, 9))) {
            editor.path.point(p, true);
        }
        editor.path.preview();
        System.out.println("ADV_ERASE PASS worldHistory=0");
    }
}
