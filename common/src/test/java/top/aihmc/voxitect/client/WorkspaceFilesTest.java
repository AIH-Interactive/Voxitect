// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.PathCurve;
import top.aihmc.voxitect.world.PathOps;
import top.aihmc.voxitect.world.ShapeOps;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceFilesTest {
    private final BlockVector3 a = BlockVector3.at(-42, 64, -18);
    private final BlockVector3 b = BlockVector3.at(-24, 77, -4);

    @Test
    void rejectsMissingCoordinateRatherThanRestoringAtOrigin(@TempDir Path folder) throws IOException {
        var files = new WorkspaceFiles(folder);
        Files.writeString(folder.resolve("point.json"), "{\"x\":12,\"z\":-7}");
        assertThrows(IOException.class, () -> files.read("point.json", BlockVector3.class, a));
    }

    @Test
    void rulerDistinguishesEndToEndPolylineAndInclusiveBounds() {
        var ruler = Measurement.of(List.of(a, a.add(18, 0, 0), b));
        assertEquals(BlockVector3.at(18, 13, 14), ruler.delta());
        assertEquals(Math.sqrt(689), ruler.direct(), 1e-8);
        assertEquals(18 + Math.sqrt(365), ruler.length(), 1e-8);
        assertEquals(45, ruler.manhattan());
        assertEquals(BlockVector3.at(19, 14, 15), ruler.bounds().size());
        assertEquals(2, ruler.segments().size());
    }

    @Test
    void localFileStoresTheControlPointsAndOptionsWithoutAWriteToken(@TempDir Path folder) throws IOException {
        var options = new PathOps.Options(PathCurve.Kind.BEZIER, false, false, 5, 3, 360, 3, 20, 0, false);
        var text = new PathOps.Lettering("路", "SansSerif", 12, 0, true);
        var request = new PathOps.Request(PathOps.Mode.ROAD, List.of(new PathCurve.Node(a, 4, 12, "brick"),
                new PathCurve.Node(b, 3, 0, "")), options, "stone", "white_concrete", "stone", null,
                text, ShapeOps.Filter.ANY);
        var draft = new PathDraft.Saved(request, 1, false, true, false, true, false, 3, 0);
        var entry = new ToolShelf.Entry(EditorState.Tool.PATH, 100, new Box(a, b), WorkspaceFiles.WorldJson.JSON.toJsonTree(draft));
        var files = new WorkspaceFiles(folder);
        files.write("drafts.json", new ToolShelf.Page(1, List.of(entry)));
        var page = files.read("drafts.json", ToolShelf.Page.class, null);
        assertEquals(draft, page.entries().get(0).read(PathDraft.Saved.class));
        assertFalse(Files.readString(folder.resolve("drafts.json")).contains("preview"));
    }

    @Test
    void notesAreSeparateAndMalformedFilesArePreserved(@TempDir Path folder) throws IOException {
        var note = new SceneNotes.Note(5, SceneNotes.Kind.OUTLINE, List.of(a, b, a.add(2, 3, 0)), "缺口",
                "待修复", 0xff0099ff, "");
        var moved = note.moved(BlockVector3.ZERO);
        assertEquals(b.subtract(a), moved.points().get(1));
        var files = new WorkspaceFiles(folder);
        var page = new SceneNotes.Page(List.of(moved));
        files.write("annotations.json", page);
        assertEquals(page, files.read("annotations.json", SceneNotes.Page.class, null));
        var bad = folder.resolve("drafts.json");
        Files.writeString(bad, "{");
        assertThrows(IOException.class, () -> files.read("drafts.json", ToolShelf.Page.class, null));
        assertEquals("{", Files.readString(bad));
        var images = new AnnotationImages(folder);
        Files.writeString(folder.resolve("bad.png"), "no");
        assertThrows(IOException.class, () -> images.read("../bad.png"));
        assertThrows(IOException.class, () -> images.read("bad.png"));
    }
}
