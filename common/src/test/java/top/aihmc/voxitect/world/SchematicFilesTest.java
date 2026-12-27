// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchematicFilesTest {
    @TempDir Path dir;

    @Test
    void recursiveAndFolderViewsKeepSameNamesDistinct() throws Exception {
        Files.createDirectories(dir.resolve("roads/west"));
        Files.createDirectories(dir.resolve("unused"));
        Files.writeString(dir.resolve("tile.schem"), "a");
        Files.writeString(dir.resolve("roads/tile.schem"), "b");
        Files.writeString(dir.resolve("roads/west/old.SCHEMATIC"), "c");
        Files.writeString(dir.resolve("notes.txt"), "x");
        var library = SchematicFiles.scan(dir);
        assertEquals(3, library.view(true, "", "").size());
        assertEquals(2, library.view(true, "roads", "TILE").size());
        assertEquals(1, library.view(false, "roads", "").size());
        assertEquals("roads/tile.schem", library.view(false, "roads", "tile").getFirst().path());
        assertEquals(List.of("roads", "unused"), library.children(""));
        assertEquals(List.of("roads/west"), library.children("roads"));
    }

    @Test
    void confinesWritesAndChecksOverwriteRevision() throws Exception {
        var root = dir.toRealPath();
        assertThrows(IllegalArgumentException.class, () -> SchematicFiles.output(root, "../out"));
        assertThrows(IllegalArgumentException.class, () -> SchematicFiles.output(root, "old.schematic"));
        assertThrows(IllegalArgumentException.class, () -> SchematicFiles.output(root, "C:/outside"));
        assertEquals(root.resolve("new.schem"), SchematicFiles.output(root, "new"));
        var file = Files.writeString(root.resolve("house.schem"), "abc");
        var entry = SchematicFiles.scan(root).files().getFirst();
        assertEquals(file, SchematicFiles.resolve(root, entry));
        Files.writeString(file, "changed");
        assertThrows(IOException.class, () -> SchematicFiles.resolve(root, entry));
    }
}
