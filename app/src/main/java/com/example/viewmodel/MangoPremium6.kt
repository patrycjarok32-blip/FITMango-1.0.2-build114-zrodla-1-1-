package com.example.viewmodel

/** Cosmetic progress only. Never subtract points for missed days. */
enum class MangoTreeLevel { SEED, SPROUT, YOUNG, FRUITING }

data class MangoTreeStage(val icon: String, val title: String, val level: MangoTreeLevel = MangoTreeLevel.SEED)
object MangoPremium6 {
    fun treeStage(recordedDays: Int): MangoTreeStage = when {
        recordedDays >= 30 -> MangoTreeStage("🌳🥭", "Owocujące drzewko", MangoTreeLevel.FRUITING)
        recordedDays >= 14 -> MangoTreeStage("🌳", "Młode drzewko", MangoTreeLevel.YOUNG)
        recordedDays >= 5 -> MangoTreeStage("🌱", "Rośnie", MangoTreeLevel.SPROUT)
        else -> MangoTreeStage("🌰", "Nasionko")
    }
}
