package com.example.ui.components

import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportTodaySupport
import com.example.viewmodel.TodaySessionKind

/** Read-only suggestions for the next planned session, not a separate recorded workout. */
internal object WarmupGuideSupport {
    enum class Focus(val label: String) {
        LOWER("Nogi i pośladki"), UPPER("Górna część ciała"),
        GENERAL("Całe ciało"), CARDIO("Przygotowanie do cardio"),
        MOBILITY("Spokojne przygotowanie do mobilności")
    }

    data class Step(val label: String, val minutes: Int, val cue: String)
    data class Guide(val focus: Focus, val steps: List<Step>) {
        val minutes get() = steps.sumOf { it.minutes }
    }

    fun guide(plan: SportPlan): Guide? {
        if (plan.rest) return null
        val focus = when (SportTodaySupport.kind(plan)) {
            TodaySessionKind.STRENGTH -> strengthFocus(plan)
            TodaySessionKind.RUN, TodaySessionKind.TREADMILL, TodaySessionKind.CARDIO,
            TodaySessionKind.BIKE, TodaySessionKind.WALK -> Focus.CARDIO
            TodaySessionKind.MOBILITY -> Focus.MOBILITY
            TodaySessionKind.OTHER -> Focus.GENERAL
        }
        val easeIn = Step("Spokojny ruch", 1, "Maszeruj w miejscu w wygodnym tempie, bez pośpiechu.")
        val steps = when (focus) {
            Focus.LOWER -> listOf(easeIn,
                Step("Biodra i kostki", 2, "Poruszaj biodrami i kostkami w małym, komfortowym zakresie. Podeprzyj się w razie potrzeby."),
                Step("Próba ruchu bez obciążenia", 2, "Przećwicz ruch pierwszego ćwiczenia bez ciężaru lub bardzo lekko, w zakresie, który dobrze tolerujesz."))
            Focus.UPPER -> listOf(easeIn,
                Step("Barki i łopatki", 2, "Wykonaj spokojne ruchy barków i łopatek w wygodnym zakresie."),
                Step("Próba ruchu bez obciążenia", 2, "Przećwicz ruch pierwszego ćwiczenia bez ciężaru lub bardzo lekko, bez wymuszania zakresu."))
            Focus.GENERAL -> listOf(easeIn,
                Step("Łagodna mobilność", 2, "Poruszaj spokojnie barkami, biodrami i kostkami w dostępnym zakresie."),
                Step("Próba ruchu", 2, "Powoli przećwicz znane ruchy z planu bez ciężaru lub bardzo lekko."))
            Focus.CARDIO -> listOf(
                Step("Wolny start", 1, "Zacznij marszem lub bardzo spokojnym ruchem odpowiednim dla tej aktywności."),
                Step("Łagodna mobilność", 2, "Wykonaj wygodne ruchy bioder i kostek, z podparciem w razie potrzeby."),
                Step("Stopniowe wejście w rytm", 2, "Wróć do spokojnego ruchu. Zwiększaj tempo tylko, jeśli czujesz się komfortowo."))
            Focus.MOBILITY -> listOf(easeIn,
                Step("Swobodny zakres", 2, "Zacznij od spokojnych ruchów stawów w dostępnym zakresie."),
                Step("Wejście w plan", 2, "Przećwicz pierwsze ruchy zaplanowanej sesji powoli, bez pogłębiania na siłę."))
        }
        return Guide(focus, steps)
    }

    private fun strengthFocus(plan: SportPlan): Focus {
        val groups = plan.exercises.map { TrainingMapSupport.groupFor(it.name) }.toSet()
        if (groups.isEmpty() || TrainingMapGroup.WHOLE_BODY in groups || TrainingMapGroup.UNKNOWN in groups)
            return Focus.GENERAL
        val lower = groups.any { it in setOf(TrainingMapGroup.THIGHS, TrainingMapGroup.GLUTES, TrainingMapGroup.CALVES) }
        val upper = groups.any { it in setOf(TrainingMapGroup.CHEST, TrainingMapGroup.BACK,
            TrainingMapGroup.SHOULDERS, TrainingMapGroup.BICEPS, TrainingMapGroup.TRICEPS, TrainingMapGroup.ARMS) }
        return when {
            lower && !upper -> Focus.LOWER
            upper && !lower -> Focus.UPPER
            else -> Focus.GENERAL
        }
    }
}
