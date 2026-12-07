package com.example

import com.example.data.BodyMeasurementEntity
import com.example.viewmodel.MeasurementHistorySupport
import org.junit.Assert.assertEquals
import org.junit.Test

class MeasurementHistorySupportTest {
    private fun row(id: Long, date: String, timestamp: Long = 0L, source: String = "MANUAL") =
        BodyMeasurementEntity(id = id, date = date, weightKg = 61f, source = source, timestamp = timestamp)

    @Test fun historySortsAcrossBothFormatsAndIgnoresInsertionOrderAndImportTime() {
        val novemberLater = row(8, "2026-11-26", 100L, "HEALTH_CONNECT")
        val december = row(7, "06.12.2026")
        val novemberEarlier = row(2, "2026-11-21", 200L, "HEALTH_CONNECT")
        val october = row(12, "7.10.2026")
        val rows = MeasurementHistorySupport.chronological(listOf(novemberLater, december, novemberEarlier, october))

        assertEquals(listOf(october, novemberEarlier, novemberLater, december), rows.map { it.measurement })
        assertEquals(listOf("07.10.2026", "21.11.2026", "26.11.2026", "06.12.2026"), rows.map { it.displayDate })
    }

    @Test fun sameDayEntriesRemainSeparateAndInvalidDateIsNotInvented() {
        val later = row(2, "06.12.2026", 200L)
        val earlier = row(4, "2026-12-06", 100L, "HEALTH_CONNECT")
        val timeUnknown = row(1, "06.12.2026")
        val badDate = row(3, "31.11.2026")
        val rows = MeasurementHistorySupport.chronological(listOf(later, badDate, timeUnknown, earlier))

        assertEquals(listOf(earlier, later, timeUnknown, badDate), rows.map { it.measurement })
        assertEquals(listOf("06.12.2026", "06.12.2026", "06.12.2026", "31.11.2026"), rows.map { it.displayDate })
    }
}
