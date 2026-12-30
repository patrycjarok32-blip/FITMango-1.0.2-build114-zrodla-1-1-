package com.example

import com.example.data.BodyMeasurementEntity
import com.example.data.BodyPhotoEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.BodyPhotoAngle
import com.example.viewmodel.BodyPhotoProgressSupport
import com.example.viewmodel.ScaleMeasurement
import org.junit.Assert.*
import org.junit.Test

class BodyPhotoProgressSupportTest {
    private fun photo(id: Long, date: String, front: String = "", side: String = "", back: String = "") =
        BodyPhotoEntity(id, date, front, side, back)

    @Test fun actualDateWinsOverInsertionOrderAndInvalidDateIsRetained() {
        val rows = listOf(photo(50, "1.12.2026"), photo(2, "2026-12-30"), photo(99, "31.02.2026"),
            photo(3, "30.12.2026"))
        assertEquals(listOf(3L, 2L, 50L, 99L), BodyPhotoProgressSupport.newestFirst(rows).map { it.id })
        assertEquals("30.12.2026", BodyPhotoProgressSupport.displayDate("2026-12-30"))
        assertNull(BodyPhotoProgressSupport.day("31.02.2026"))
    }

    @Test fun timelineNeverBorrowsOtherDatesAndKeepsOneSameDayMeasurement() {
        val rows = listOf(
            BodyMeasurementEntity(id = 9, date = "29.12.2026", weightKg = 62f, waistCm = 82f, timestamp = 90L),
            BodyMeasurementEntity(id = 2, date = "30.12.2026", weightKg = 61f, hipsCm = 92f, timestamp = 10L),
            BodyMeasurementEntity(id = 1, date = "2026-12-30", weightKg = 60.8f, waistCm = 77f, source = "HEALTH_CONNECT", timestamp = 20L)
        )
        val logs = listOf(WeightLogEntity(id = 20, date = "2026-12-30", weightKg = 61.5f))
        val result = BodyPhotoProgressSupport.sameDay("30.12.2026", rows, logs)
        assertEquals(60.8f, requireNotNull(result.weight), .001f)
        assertEquals("Health Connect", result.weightSource)
        assertFalse(result.separateWeightRecord)
        assertEquals(listOf("Talia" to 77f), result.circumferences)
        assertEquals(2, result.sameDayMeasurementCount)
        val missing = BodyPhotoProgressSupport.sameDay("31.12.2026", rows, logs)
        assertNull(missing.weight)
        assertTrue(missing.circumferences.isEmpty())
        assertNull(BodyPhotoProgressSupport.sameDay("31.02.2026", rows, logs).weight)
    }

    @Test fun separateSavedScaleWeightIsLabeledAndMissingOtherFieldsStayMissing() {
        val measured = listOf(BodyMeasurementEntity(date = "2026-12-30", weightKg = 0f, waistCm = 75f))
        val logs = listOf(WeightLogEntity(date = "30.12.2026", weightKg = 61f))
        val scales = listOf(
            ScaleMeasurement("previous", "2026-12-29", 99L, "Renpho", mapOf("weight" to 78.0)),
            ScaleMeasurement("latest", "2026-12-30", 100L, "Renpho", mapOf("weight" to 60.5, "fat" to 22.0))
        )
        val result = BodyPhotoProgressSupport.sameDay("30.12.2026", measured, logs, scales)
        assertTrue(result.separateWeightRecord)
        assertEquals(60.5f, requireNotNull(result.weight), .001f)
        assertEquals("Renpho", result.weightSource)
        assertEquals(listOf("Talia" to 75f), result.circumferences)
        assertEquals("pomiar ręczny", result.circumferenceSource)
        val diary = BodyPhotoProgressSupport.sameDay("30.12.2026", emptyList(), logs)
        assertEquals("dziennik wagi", diary.weightSource)
        assertTrue(diary.separateWeightRecord)
    }

    @Test fun defaultComparisonUsesCommonAngleBeforePartialViews() {
        val pair = listOf(photo(1, "1.12.2026", front = "a", side = "b"),
            photo(2, "30.12.2026", side = "c"))
        assertEquals(BodyPhotoAngle.SIDE, BodyPhotoProgressSupport.defaultAngle(pair))
    }
}
