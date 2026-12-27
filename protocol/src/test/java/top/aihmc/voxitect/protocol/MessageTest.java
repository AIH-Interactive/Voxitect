// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MessageTest {
    @Test
    void playerDataIsImmutableAndRoundTrips() {
        byte[] body = {1, 2, 3};
        var frame = new Message(Message.Op.OPEN, 1, 2, 3, Map.of("world", "山城"), body);
        body[0] = 4;
        frame.data()[1] = 5;
        var received = Message.decode(frame.encode());
        assertEquals(1, received.request());
        assertEquals(2, received.session());
        assertEquals(3, received.revision());
        assertEquals(Message.Op.OPEN, received.op());
        assertEquals("山城", received.require("world"));
        assertArrayEquals(new byte[]{1, 2, 3}, received.data());
    }

    @Test
    void invalidHeadersLengthsAndTrailingDataAreRejected() {
        var packet = Message.of(Message.Op.HELLO, 1, 0, 0, Map.of()).encode();
        assertThrows(IllegalArgumentException.class, () -> Message.decode(Arrays.copyOf(packet, 12)));
        assertThrows(IllegalArgumentException.class, () -> Message.decode(Arrays.copyOf(packet, packet.length + 1)));
        assertThrows(IllegalArgumentException.class, () -> Message.decode(new byte[Message.LIMIT + 1]));
        packet[4] = 99;
        assertThrows(IllegalArgumentException.class, () -> Message.decode(packet));
        assertThrows(IllegalArgumentException.class, () -> Message.of(Message.Op.OPEN, 1, 1, 1,
                Map.of("world", "x".repeat(Message.LIMIT))).encode());
    }
}
