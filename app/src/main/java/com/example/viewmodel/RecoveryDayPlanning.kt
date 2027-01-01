package com.example.viewmodel

import java.time.LocalDate
import java.util.UUID

/** A calendar intention, not an exercise, health reading or evidence of inactivity. */
internal object RecoveryDayPlanning {
    fun isMarked(data: SportsData, day: LocalDate): Boolean =
        data.plans.any { it.date == day.toString() && it.rest }

    fun set(data: SportsData, day: LocalDate, marked: Boolean): SportsData {
        val date = day.toString()
        if (marked) {
            if (isMarked(data, day)) return data
            // A separate stable plan entry also allows existing sessions on the same day.
            // Neither the user's strength plan nor the imported watch history is removed.
            return data.copy(plans = data.plans + SportPlan(
                date, "Odpoczynek", true, category = "Regeneracja",
                sessionId = UUID.randomUUID().toString()
            ))
        }
        return data.copy(plans = data.plans.filterNot { it.date == date && it.rest })
    }
}
