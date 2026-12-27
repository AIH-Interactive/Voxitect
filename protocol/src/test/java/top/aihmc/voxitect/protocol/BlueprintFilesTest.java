// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BlueprintFilesTest {
    @TempDir Path directory;

    @Test
    void foldersAndAllHaveIndependentPagedViewsWithinOneFrame() {
        var rows = new java.util.ArrayList<LibraryPage.Row>();
        for (int i = 0; i < 19; i++) {
            rows.add(new LibraryPage.Row("id" + i, "d".repeat(64), "道路/" + "新".repeat(180) + i + ".schem",
                    314, "author", i == 1));
        }
        var first = LibraryPage.select(rows, 0, "新", true, "");
        assertEquals(16, first.rows().size());
        var message = Message.of(Message.Op.LIST, 9, 10, 1, first.encode());
        assertEquals(first, LibraryPage.decode(Message.decode(message.encode())));
        var root = LibraryPage.select(rows, 0, "", false, "");
        assertTrue(root.rows().get(0).folder());
        assertEquals(1, root.total());
        assertEquals(3, LibraryPage.select(rows, 16, "", false, "道路").rows().size());
    }

    @Test
    void rejectsUnsafeNamesAndRechecksEveryOverwrite() throws IOException {
        var files = new BlueprintFiles(directory);
        for (String bad : new String[]{"../a", "/a", "A:/b", "a\\b", "AUX.txt", "a/b.", "../x.schem", "a//b",
                "a\nb", "c.schematic", "x/  /y", "a/./b", "a*foo"}) {
            assertThrows(IllegalArgumentException.class, () -> BlueprintFiles.name(bad), bad);
        }
        var bytes = Files.readAllBytes(Path.of("../examples/roads/concrete-road-9x3.schem"));
        var first = files.write("道路/短路.schem", bytes, null);
        assertEquals(first, files.entries().get(0));
        assertThrows(IOException.class, () -> files.write(first.path(), bytes, null));
        assertThrows(IllegalArgumentException.class, () -> files.read(first, new Blueprint.Limits(10, 100)));
        assertArrayEquals(bytes, files.read(first, Blueprint.Limits.UNLIMITED));
        var other = Files.readAllBytes(Path.of("../examples/roads/concrete-road-9x16.schem"));
        var second = files.write(first.path(), other, first);
        assertThrows(IOException.class, () -> files.write(first.path(), bytes, first));
        assertThrows(IOException.class, () -> files.read(first, Blueprint.Limits.UNLIMITED));
        assertThrows(IOException.class, () -> files.delete(first));
        files.delete(second);
        assertTrue(files.entries().isEmpty());
    }
}
