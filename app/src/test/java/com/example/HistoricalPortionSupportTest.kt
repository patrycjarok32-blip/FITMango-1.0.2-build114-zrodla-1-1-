package com.example

import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test

class HistoricalPortionSupportTest {
    private val portion = HistoricMealPortion(11L, "Obiad", 1f, 1f, 411, 21, 47, 11, false)
    private val other = HistoricMealPortion(22L, "Kolacja", 1f, 1f, 200, 12, 24, 4, false)
    private val day = HabitDay("2026-12-06", 611, 33, 71, 15, 600, 1700, 400, 2500,
        listOf(portion.label, other.label), listOf(
            ProduceEntry("11:carrot:carrot", "Marchew", 200f, "vegetable", true),
            ProduceEntry("22:apple:apple", "Jabłko", 75f, "fruit", true),
            ProduceEntry("manual", "Gruszka", 100f, "fruit", false)
        ), historicPortions = listOf(portion, other))

    @Test fun scalesOnlySelectedMealAndUsesFrozenBasisOnRepeatedEdits() {
        val changed = requireNotNull(HistoricalPortionSupport.adjust(day, day.historicPortions, 11L, 0.5f))
        assertEquals(406, changed.calories)
        assertEquals(23, changed.protein)
        assertEquals(other, changed.historicPortions.last())
        assertEquals(100, changed.vegetableGrams)
        assertEquals(175, changed.fruitGrams)
        assertEquals(day.drinksMl, changed.drinksMl)
        val restored = HistoricalPortionSupport.adjust(changed, changed.historicPortions, 11L, 1f)
        assertEquals(day, restored)
        assertNull(HistoricalPortionSupport.adjust(day, day.historicPortions, 11L, 1f))
    }

    @Test fun legacyDayRequiresUnambiguousRowsMatchingArchivedLabelsAndTotals() {
        val archived = day.copy(historicPortions = emptyList())
        assertEquals(listOf(portion, other), HistoricalPortionSupport.reliableLegacy(archived, listOf(other, portion)))
        assertTrue(HistoricalPortionSupport.reliableLegacy(archived, listOf(portion.copy(kcal = 420), other)).isEmpty())
        assertTrue(HistoricalPortionSupport.reliableLegacy(archived, listOf(portion.copy(protein = 22), other)).isEmpty())
        assertTrue(HistoricalPortionSupport.reliableLegacy(archived, listOf(portion, portion.copy(id = 12))).isEmpty())
        assertEquals(0.125f, HistoricalPortionSupport.parseServings("0,125")!!, 0f)
        assertNull(HistoricalPortionSupport.parseServings("0"))
        assertNull(HistoricalPortionSupport.parseServings("100,1"))
    }
}
