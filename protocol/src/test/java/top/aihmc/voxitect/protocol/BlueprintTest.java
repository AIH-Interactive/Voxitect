// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class BlueprintTest {
    private static final Blueprint.Limits LIMITED = new Blueprint.Limits(16L << 20, 262144);

    @Test
    void readsRealWorldEditRoadsInXzyOrder() throws IOException {
        for (int length : List.of(3, 16)) {
            var bytes = Files.readAllBytes(Path.of("../examples/roads/concrete-road-9x" + length + ".schem"));
            var data = Sponge.read(bytes, LIMITED);
            assertEquals(9, data.width());
            assertEquals(length, data.length());
            assertEquals(length * 9, data.volume());
            for (int i = 0; i < data.volume(); i++) {
                assertEquals(i % 9 == 4 ? "minecraft:white_concrete" : "minecraft:gray_concrete", data.state(i));
            }
            assertEquals(9 * length, data.model().size());
        }
    }

    @Test
    void sharesOnlyBlocksAndPreservesStateAndAnchorAcrossSpongeVersions() throws IOException {
        var states = List.of("minecraft:air", "minecraft:oak_log[axis=z]", "example:test[a=blue]");
        var source = new Blueprint(3, 3580, 3, 1, 1, new Cell(-2, 0, 1), states, new int[]{2, 0, 1});
        for (int version : List.of(2, 3)) {
            byte[] bytes = Sponge.write(source, version, LIMITED);
            var data = Sponge.read(bytes, LIMITED);
            assertEquals(version, data.format());
            assertEquals(source.offset(), data.offset());
            assertEquals(source.dataVersion(), data.dataVersion());
            assertEquals(source.state(2), data.state(2));
            assertEquals(source.state(0), data.state(0));
            assertEquals(2, data.model().size());
            assertThrows(IllegalArgumentException.class, () -> Sponge.read(bytes, new Blueprint.Limits(1, 10)));
            assertThrows(IllegalArgumentException.class, () -> Sponge.read(bytes, new Blueprint.Limits(10000, 2)));
            assertThrows(IOException.class, () -> Sponge.read(java.util.Arrays.copyOf(bytes, bytes.length - 4), LIMITED));
        }
    }

    @Test
    void rejectsIncompleteAndUnsupportedDataInsteadOfChangingTheResult() throws IOException {
        var source = new Blueprint(3, 3580, 1, 1, 1, new Cell(0, 0, 0), List.of("minecraft:stone"), new int[]{0});
        byte[] bytes = Sponge.write(source, 3, LIMITED);
        var raw = new GZIPInputStream(new ByteArrayInputStream(bytes)).readAllBytes();
        byte[] bad = raw.clone();
        int index = new String(bad, java.nio.charset.StandardCharsets.ISO_8859_1).lastIndexOf("Data");
        bad[index + 8] = 5;
        assertThrows(IOException.class, () -> Sponge.read(compress(bad), LIMITED));
        var extended = new ByteArrayOutputStream();
        extended.write(raw, 0, raw.length - 2);
        var out = new java.io.DataOutputStream(extended);
        out.writeByte(9);
        out.writeUTF("Entities");
        out.writeByte(10);
        out.writeInt(1);
        out.write(new byte[3]);
        assertThrows(IOException.class, () -> Sponge.read(compress(extended.toByteArray()), LIMITED));
    }

    private static byte[] compress(byte[] data) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(buffer)) {
            gzip.write(data);
        }
        return buffer.toByteArray();
    }

    @Test
    void checksChunksBeforeAcceptingTheFile() {
        var data = new byte[Transfer.CHUNK + 3];
        new java.util.Random(24).nextBytes(data);
        var sender = Transfer.sending(data);
        var receiver = Transfer.receiving(data.length, sender.hash(), LIMITED);
        assertThrows(IllegalArgumentException.class, () -> receiver.append(1, sender.slice(0)));
        receiver.append(0, sender.slice(0));
        assertThrows(IllegalArgumentException.class, () -> receiver.append(0, sender.slice(0)));
        assertThrows(IllegalArgumentException.class, receiver::finish);
        receiver.append(1, sender.slice(1));
        assertArrayEquals(data, receiver.finish());
        var corrupted = Transfer.receiving(data.length, "0".repeat(64), LIMITED);
        corrupted.append(0, sender.slice(0));
        corrupted.append(1, sender.slice(1));
        assertThrows(IllegalArgumentException.class, corrupted::finish);
        assertThrows(IllegalArgumentException.class, () -> Transfer.receiving(Integer.MAX_VALUE, sender.hash(), LIMITED));
    }
}
