package com.example.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReductionPhaseTest {
    private fun date(value: String) = LocalDate.parse(value)
    private val pause = DietBreak(date("2026-12-24"), date("2027-01-02"))
    private val today = date("2027-01-08")
    private val phase = ReductionPhase(date("2027-01-03"), 60.0, 64.0, 92.0, 1900)

    @Test fun separatesEarlierReductionBreakNewPeriodAndDoesNotCountMeasurementsOutsideSelectedDates() {
        val periods = ReductionPhaseSupport.periods(listOf(phase), listOf(pause), date("2026-12-01"), today)
        assertEquals(listOf("Redukcja 1", "Diet Break", "Przed przerwą • wcześniejsze zapisy"), periods.map { it.title })
        assertEquals(pause.start.minusDays(1), periods.last().through)
        assertEquals(pause.through, periods[1].through)
        val weights = listOf(WeightLogEntity(date = "2026-12-01", weightKg = 62f),
            WeightLogEntity(date = "2026-12-27", weightKg = 61f),
            WeightLogEntity(date = "2027-01-03", weightKg = 59f),
            WeightLogEntity(date = "2027-01-08", weightKg = 59.5f),
            WeightLogEntity(date = "2027-01-09", weightKg = 55f))
        val measurements = listOf(BodyMeasurementEntity(date = "2026-12-23", weightKg = 62f, waistCm = 68f, hipsCm = 94f),
            BodyMeasurementEntity(date = "2027-01-08", weightKg = 59.5f, waistCm = 63f, hipsCm = 91f))
        val summary = ReductionPhaseSupport.summarize(periods.first(), weights, measurements)
        assertEquals(-0.5, summary.weight.change!!, 0.001)
        assertEquals(-1.0, summary.waist.change!!, 0.001)
        assertEquals(-1.0, summary.hips.change!!, 0.001)
        assertEquals(2, summary.weight.count)
        val previous = ReductionPhaseSupport.summarize(periods.last(), weights, measurements)
        assertEquals(62.0, previous.weight.first!!, 0.001)
        assertNull(ReductionPhaseSupport.summarize(periods[1], weights, measurements).weight.change)
    }

    @Test fun eachBreakAllowsOneNewPhaseAndLaterBreakEndsItWithoutErasingHistory() {
        assertNull(ReductionPhaseSupport.eligibleBreak(emptyList(), listOf(pause), pause.through))
        assertEquals(pause, ReductionPhaseSupport.eligibleBreak(emptyList(), listOf(pause), today))
        assertNull(ReductionPhaseSupport.eligibleBreak(listOf(phase), listOf(pause), today))
        val later = DietBreak(date("2027-02-01"), date("2027-02-10"))
        val second = phase.copy(start = date("2027-02-12"), weight = 59.0)
        val periods = ReductionPhaseSupport.periods(listOf(phase, second), listOf(pause, later), date("2026-12-01"), date("2027-02-15"))
        assertEquals(listOf("Redukcja 2", "Po przerwie • bez nowego etapu", "Diet Break", "Redukcja 1", "Diet Break", "Przed przerwą • wcześniejsze zapisy"), periods.map { it.title })
        assertEquals(later.start.minusDays(1), periods[3].through)
        assertEquals(listOf(phase, second), ReductionPhaseSupport.decode(ReductionPhaseSupport.encode(listOf(phase, second))))
    }

    @Test fun persistsPhaseAndIncludesItInUsabilityBackupWithoutChangingBreakHistory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
        val old = UsabilityPreferences.export(context)
        try {
            prefs.edit().clear().commit()
            val breaks = DietBreakStore(context)
            breaks.set(pause.start, pause.start, pause.through)
            val store = ReductionPhaseStore(context)
            assertTrue(runCatching { store.start(pause.through, phase) }.isFailure)
            assertTrue(runCatching { store.start(today, phase.copy(start = pause.through)) }.isFailure)
            store.start(today, phase)
            assertEquals(listOf(phase), ReductionPhaseStore(context).read())
            assertTrue(runCatching { store.start(today, phase.copy(start = today)) }.isFailure)
            val backup = UsabilityPreferences.export(context)
            UsabilityPreferences.validate(backup)
            prefs.edit().clear().commit()
            UsabilityPreferences.restore(context, backup)
            assertEquals(listOf(phase), store.read())
            assertEquals(listOf(pause), breaks.read())
        } finally { UsabilityPreferences.restore(context, old) }
    }
}
