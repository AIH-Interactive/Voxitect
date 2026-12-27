// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FaweLimitTest {
    static final class Legacy {
        public long MAX_CHANGES = 42;
    }

    static final class Current {
        public AtomicLong MAX_CHANGES = new AtomicLong(17);
    }

    @Test
    void readsBothPublishedRepresentationsAndNeverMutatesTheQuota() throws ReflectiveOperationException {
        assertEquals(42, Draft.maxChanges(new Legacy()));
        var current = new Current();
        assertEquals(17, Draft.maxChanges(current));
        assertEquals(17, current.MAX_CHANGES.get());
        current.MAX_CHANGES.set(0);
        assertEquals(0, Draft.maxChanges(current));
        assertThrows(NoSuchFieldException.class, () -> Draft.maxChanges(new Object()));
    }
}
