package com.example.viewmodel

/** Cosmetic progress only. Never subtract points for missed days. */
enum class MangoTreeLevel { SEED, SPROUT, YOUNG, FRUITING }

data class MangoTreeStage(
    val icon: String,
    val title: String,
    val level: MangoTreeLevel = MangoTreeLevel.SEED,
    val recordedDays: Int = 0,
    val stageGrowth: Float = 0f,
    val nextMilestone: Long = 5L,
    val nextTitle: String = "Kiełek",
    val fruitCount: Int = 0,
)

object MangoPremium6 {
    fun treeStage(recordedDays: Int): MangoTreeStage {
        val days = recordedDays.coerceAtLeast(0)
        return when {
            days >= 30 -> {
                val from = 30L + ((days - 30L) / 10L) * 10L
                MangoTreeStage("🌳🥭", "Owocujące drzewko", MangoTreeLevel.FRUITING, days,
                    (days - from) / 10f, from + 10L, "Kolejny zbiór", (3 + (days - 30) / 5).coerceAtMost(9))
            }
            days >= 14 -> MangoTreeStage("🌳", "Młode drzewko", MangoTreeLevel.YOUNG, days,
                (days - 14) / 16f, 30L, "Pierwsze mango")
            days >= 5 -> MangoTreeStage("🌱", "Rośnie", MangoTreeLevel.SPROUT, days,
                (days - 5) / 9f, 14L, "Młode drzewko")
            else -> MangoTreeStage("🌰", "Nasionko", recordedDays = days, stageGrowth = days / 5f)
        }
    }
}
