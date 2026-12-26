package top.aihmc.voxitect.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.aihmc.voxitect.protocol.Blueprint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LibraryTest {
    @TempDir Path root;

    @Test
    void administratorsOnlyBypassTheTwoConfiguredLimits() throws IOException {
        var config = LibraryConfig.open(root);
        assertEquals(new Blueprint.Limits(16L << 20, 262144), config.limits(false));
        assertFalse(config.engineReadOnly());
        Files.writeString(root.resolve("blueprints.properties"),
                "max-file-bytes=512\nmax-cells=50\nengine-read-only=true\n");
        var updated = LibraryConfig.open(root);
        assertEquals(new Blueprint.Limits(512, 50), updated.limits(false));
        assertThrows(IllegalArgumentException.class, () -> updated.limits(false).volume(9, 1, 16));
        assertEquals(144, updated.limits(true).volume(9, 1, 16));
        assertTrue(updated.engineReadOnly());
        Files.writeString(root.resolve("blueprints.properties"), "max-cells=-1");
        assertThrows(IllegalStateException.class, () -> LibraryConfig.open(root));
    }

    @Test
    void privateAndPublishedCopiesBelongToTheAuthor() throws IOException {
        var config = LibraryConfig.open(root);
        var owner = UUID.randomUUID();
        var reader = UUID.randomUUID();
        var user = new LibraryStore(config, owner, null);
        var other = new LibraryStore(config, reader, null);
        var bytes = Files.readAllBytes(Path.of("../examples/roads/concrete-road-9x3.schem"));
        var personal = user.save("private", "道路/小路", bytes, null);
        assertTrue(other.entries("private").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> other.read(personal, config.limits(false)));
        var published = user.save("public", "道路/小路", bytes, null);
        assertEquals(published, other.entries("public").get(0));
        assertThrows(IllegalArgumentException.class, () -> other.save("public", "道路/小路", bytes, published));
        assertThrows(IllegalArgumentException.class, () -> other.delete(published));
        assertArrayEquals(bytes, other.read(published, config.limits(false)));
        var own = other.save("public", "道路/小路", bytes, null);
        assertNotEquals(own, published);
        assertEquals(2, user.entries("public").size());
        assertThrows(IllegalArgumentException.class, () -> user.save("engine", "小路", bytes, null));
        assertThrows(IllegalArgumentException.class, () -> user.entries("engine"));
    }

    @Test
    void engineFolderRequiresExplicitOptInAndPreservesFawePlayerDirectories() throws IOException {
        var player = UUID.randomUUID();
        var other = UUID.randomUUID();
        var original = root.resolve("original");
        Files.createDirectories(original.resolve(player.toString()));
        Files.createDirectories(original.resolve(other.toString()));
        for (String name : new String[]{"global.schem", player + "/mine.schem", other + "/private.schem"}) {
            Files.writeString(original.resolve(name), "fixture");
        }
        var config = new LibraryConfig(root, Blueprint.Limits.UNLIMITED, true);
        var reader = new LibraryStore(config, player, new LibraryStore.EngineFolder(original, true, false));
        var files = reader.entries("engine");
        assertEquals(2, files.size());
        assertFalse(files.stream().anyMatch(item -> item.entry().path().contains("private")));
        assertThrows(IllegalArgumentException.class, () -> reader.delete(files.get(0)));
        var privileged = new LibraryStore(config, player, new LibraryStore.EngineFolder(original, true, true));
        assertEquals(3, privileged.entries("engine").size());
        var off = new LibraryStore(LibraryConfig.open(root), player, privileged.engine());
        assertThrows(IllegalArgumentException.class, () -> off.entries("engine"));
    }

    @Test
    void plainUsersCanBrowseWithoutWorldEditCommandPrivileges() {
        var grants = Access.grants(ignored -> false, Access.PUBLIC::contains);
        assertEquals(Access.PUBLIC, grants);
        assertFalse(grants.contains("blueprint.download"));
        assertFalse(grants.contains("schematic.load"));
        assertFalse(grants.contains("region.set"));
        assertFalse(grants.contains("admin"));
        assertEquals(Set.of(), Access.grants(ignored -> true, ignored -> false));
    }
}
