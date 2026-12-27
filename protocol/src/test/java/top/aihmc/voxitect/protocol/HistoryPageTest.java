// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.protocol.HistoryPage.Row;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HistoryPageTest {
    private final Row start = new Row(7, "本页起点", -1, true, false);

    @Test
    void windowRoundTripsIncludingBothSidesOfTheCursor() {
        var page = new HistoryPage(42, 8, 9, List.of(start, new Row(8, "表达式笔刷", 17, false, true),
                new Row(9, "引擎记录", -1, true, false)));
        var packet = Message.of(Message.Op.HISTORY, 4, 3, 2, page.fields("已定位"));
        assertEquals(page, HistoryPage.read(Message.decode(packet.encode())));
    }

    @Test
    void rowsMustBeContinuousAndCannotReverseAnUndonePosition() {
        assertThrows(IllegalArgumentException.class, () -> new HistoryPage(1, 7, 9,
                List.of(start, new Row(9, "跳过一条", 3, true, false))));
        assertThrows(IllegalArgumentException.class, () -> new HistoryPage(1, 7, 8,
                List.of(start, new Row(8, "未应用", 2, true, true))));
    }
}
