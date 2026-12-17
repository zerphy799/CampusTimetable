package com.njit.timetable.data.local

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CacheMaintenanceTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun onlyOwnOldSharesAndAbandonedCopiesAreRemoved() {
        files.newFolder("distribution")
        val old = files.newFile("distribution/CampusTimetable-2.13.0.apk")
        val abandoned = files.newFile("share123456.tmp")
        val keep = listOf("distribution/CampusTimetable-2.14.2.apk", "distribution/other.apk",
            "distribution/CampusTimetable-2.13.0.apk.bak", "share999.tmp", "shares.tmp",
            "schedule.xlsx", "CampusTimetable-2.13.0.apk").map { files.newFile(it) }
        val now = System.currentTimeMillis()
        assertTrue(abandoned.setLastModified(now - 86_400_000L))
        repeat(2) { CacheMaintenance.pruneShares(files.root, "2.14.2", now) }
        assertFalse(old.exists())
        assertFalse(abandoned.exists())
        assertTrue(keep.all { it.exists() })
    }
}
