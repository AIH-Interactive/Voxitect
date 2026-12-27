// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConflictsTest {
    private static final Cell CORNER = new Cell(-29_999_999, -64, -9);

    @Test
    void legacyAndEmptyResponsesHaveNoMarkers() {
        var legacy = Message.of(Message.Op.STATE, 12, 17, 42, Map.of("snapshot", "true"));
        assertEquals(Conflicts.NONE, Conflicts.read(legacy));
        var fields = new HashMap<String, String>();
        Conflicts.NONE.describe(fields);
        assertEquals(Conflicts.NONE, Conflicts.read(Message.of(Message.Op.STATUS, 0, 17, 42, fields)));
    }

    @Test
    void displayBudgetIsIndependentOfEditSampling() {
        var count = new Conflicts.Counter();
        for (int i = 0; i < 10000; i++) count.add(CORNER.offset(i, 0, 0));
        var conflicts = count.snapshot();
        assertTrue(conflicts.truncated());
        assertEquals(10000, conflicts.total());
        assertEquals(Conflicts.LIMIT, conflicts.points().size());
        assertTrue(conflicts.label().contains("128"));
        var fields = new HashMap<String, String>();
        fields.put("status", "x".repeat(1536));
        conflicts.describe(fields);
        var response = new Message(Message.Op.STATE, 3, 7, 15, fields, new byte[19 * 1024]);
        assertEquals(conflicts, Conflicts.read(Message.decode(response.encode())));
    }

    @Test
    void malformedAndDuplicateCoordinatesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Conflicts(2, List.of(CORNER, CORNER)));
        for (String points : List.of("???", "AAAA", "A".repeat(Conflicts.LIMIT * 16 + 4), "")) {
            var invalid = Message.of(Message.Op.STATUS, 0, 7, 15, Map.of("conflicts", "1", "markers", points));
            assertThrows(IllegalArgumentException.class, () -> Conflicts.read(invalid));
        }
    }

    @Test
    void incrementalPassesKeepSkippedCellsSeparateAndNeverAccumulateOldFindings() {
        var values = new LinkedHashMap<Integer, Integer>();
        for (int i = 1; i <= 5000; i++) values.put(i, i);
        var base = new Conflicts(1, List.of(CORNER));
        var review = new Conflicts.Scan<>(values, base);
        assertNull(review.next((i, value) -> i == 1 ? CORNER.offset(1, 0, 0) : null));
        var found = review.next((i, value) -> i == 5000 ? CORNER.offset(2, 0, 0) : null);
        assertEquals(3, found.total());
        assertNull(review.next((i, value) -> null));
        assertEquals(base, review.next((i, value) -> null));
    }
}
