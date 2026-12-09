package com.example.viewmodel

/** Explicit generic foods, never inferred from a brand or a similar substring.
 * USDA Standard Reference / SR Legacy, per 100 g edible portion.
 * Fruit: https://www.ars.usda.gov/ARSUserFiles/80400535/Data/SR/SR28/reports/sr28fg09.pdf
 * Vegetables: https://www.ars.usda.gov/ARSUserFiles/80400535/Data/SR/SR28/reports/sr28fg11.pdf
 * Nuts: https://www.ars.usda.gov/ARSUserFiles/80400535/Data/SR/SR28/reports/sr28fg12.pdf
 * Honey: https://www.ars.usda.gov/ARSUserFiles/80400535/Data/SR/SR28/reports/sr28fg19.pdf
 */
internal object MealRepairReferenceFoods {
    private data class Food(val kcal: Float, val protein: Float, val carbs: Float, val fat: Float, val gramsPerMl: Float? = null)
    private val foods = buildMap {
        fun add(food: Food, vararg names: String) { names.forEach { put(it, food) } }
        add(Food(47f, .94f, 11.75f, .12f), // NDB 09200; whole fresh fruit, edible portion.
            "pomarancza", "pomarancze", "pomaranczy", "pomarancze swieze", "orange", "oranges")
        add(Food(14f, .90f, 2.97f, .14f), // NDB 11252.
            "salata lodowa", "salaty lodowej", "salate lodowa", "iceberg lettuce")
        add(Food(654f, 15.23f, 13.71f, 65.21f), // NDB 12155; shelled, plain walnut kernels.
            "orzechy wloskie", "orzechow wloskich", "orzech wloski", "walnuts", "english walnuts")
        add(Food(304f, .30f, 82.40f, 0f, gramsPerMl = 21f / 14.7868f), // NDB 19296; USDA 1 US tbsp = 21 g.
            "miod", "miodu", "miod pszczeli", "miodu pszczelego", "honey")
        add(Food(22f, .35f, 6.90f, .24f, gramsPerMl = 244f / 236.588f), // NDB 09152; USDA 1 US cup = 244 g.
            "sok z cytryny", "soku z cytryny", "swiezy sok z cytryny", "swiezego soku z cytryny", "lemon juice", "fresh lemon juice")
    }

    fun candidate(target: NutritionRepairTarget): SubstituteCandidate? {
        if (target.barcode.isNotBlank()) return null
        val food = foods[UniversalNutritionRepair.identity(target.name)] ?: return null
        val ratio = when (target.basis) {
            "g" -> 1f
            "ml" -> food.gramsPerMl ?: return null
            else -> return null
        }
        return SubstituteCandidate(target.name, caloriesPer100g = food.kcal * ratio,
            proteinPer100g = food.protein * ratio, carbsPer100g = food.carbs * ratio,
            fatPer100g = food.fat * ratio, defaultUnit = target.basis, source = SubstituteOptionMode.LOCAL_DATABASE)
    }
}
