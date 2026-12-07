package com.example

import com.example.viewmodel.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class SportWatchSyncSupportTest {
    private val now = Instant.parse("2026-12-07T15:00:00Z")
    private fun row(id: String, hour: String, source: String) = SportSession(
        id, "Bieg", "2026-12-07T${hour}:00:00Z", "2026-12-07T${hour}:30:00Z", source,
    )

    @Test fun nonWorkoutReadsDoNotBecomeLastSuccessfulWorkoutRead() {
        val result = SportWatchSyncSupport.build(SportsData(healthUpdated = now.toEpochMilli()), emptyList(), now)
        assertNull(result.lastRead)
        assertNull(result.latest)
        assertFalse(result.canLink)
    }

    @Test fun statusUsesMostRecentCompletedImportRatherThanManualOrFutureRecords() {
        val newest = row("watch|b", "13", "Health Connect")
        val rows = listOf(row("watch|a", "10", "Health Connect"), newest,
            row("manual|c", "14", "Wpis ręczny"), row("watch|future", "16", "Health Connect"))
        val read = now.minusSeconds(30)
        val result = SportWatchSyncSupport.build(
            SportsData(history = rows, updated = read.toEpochMilli(), healthUpdated = now.toEpochMilli()),
            emptyList(), now,
        )
        assertEquals(read, result.lastRead)
        assertEquals(newest, result.latest)
        assertFalse(result.canLink)
    }
}
