package com.pihrt.ospy.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class CommunicationLogTest {
    @Test public void newestEventEvictsOnlyOldestAtCapacity() {
        assertEquals("new\nfirst\nsecond",
                CommunicationLog.bounded("new", "first\nsecond\nthird", 3));
    }

    @Test public void preservesHistoryBelowCapacity() {
        assertEquals("new\nfirst", CommunicationLog.bounded("new", "first", 3));
        assertEquals("new", CommunicationLog.bounded("new", "", 3));
    }
}
