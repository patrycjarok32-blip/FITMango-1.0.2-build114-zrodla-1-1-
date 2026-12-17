package com.example.viewmodel

import com.example.data.RecipeIngredientEntity

internal data class MealRepairRow(
    val ingredient: ResolvedMealIngredientItem,
    val amount: Float?,
    val unit: String,
    val existing: SubstituteCandidate,
    val suggestion: SubstituteCandidate?,
    val missingNutrition: Boolean,
    val suggestionIsReference: Boolean = false
) {
    fun proposedManual(selection: MealRepairSelection): MealRepairPick? {
        val (candidate, quantity, rawUnit) = selection
        val savedUnit = rawUnit.trim().lowercase()
        if (savedUnit !in setOf("g", "ml") || !quantity.isFinite() || quantity <= 0f || quantity > 100000f ||
            !UniversalNutritionRepair.known(candidate.caloriesPer100g)
        ) return null
        return MealRepairPick(copy(unit = savedUnit), quantity, candidate.copy(defaultUnit = savedUnit))
    }

    fun proposed(amountInput: String, applySuggestion: Boolean): MealRepairPick? {
        val resolvedAmount = amount ?: amountInput.trim().replace(',', '.').toFloatOrNull()
        if (resolvedAmount == null || !resolvedAmount.isFinite() || resolvedAmount <= 0f || resolvedAmount > 100000f) return null
        val selected = suggestion.takeIf { applySuggestion }
        if (amount != null && selected == null) return null
        return MealRepairPick(this, resolvedAmount, selected ?: existing)
    }
}

internal data class MealRepairSelection(val candidate: SubstituteCandidate, val quantity: Float, val unit: String)

internal data class MealRepairPick(val row: MealRepairRow, val quantity: Float, val candidate: SubstituteCandidate)

internal object MealRepairSupport {
    internal data class Catalog(
        val saved: Map<String, List<SubstituteCandidate>>,
        val defaults: Map<String, List<SubstituteCandidate>>,
    )

    fun index(rows: List<RecipeIngredientEntity>): Catalog {
        val validUnits = setOf("g", "kg", "dag", "mg", "ml", "l", "litr", "litry")
        val matchingRows = rows.filter { it.recipeId >= 0L && it.unit.trim().lowercase() in validUnits }
        return Catalog(
            UniversalNutritionRepair.localCandidates(matchingRows).groupBy { UniversalNutritionRepair.identity(it.name) },
            IngredientSubstitutionSupport.defaultLocalCatalog.groupBy { UniversalNutritionRepair.identity(it.name) }
        )
    }

    fun build(detail: MealDetailPresentation, catalog: List<RecipeIngredientEntity>): List<MealRepairRow> =
        build(detail, index(catalog))

    fun build(detail: MealDetailPresentation, catalog: Catalog): List<MealRepairRow> {
        fun key(item: ResolvedMealIngredientItem) =
            IngredientSubstitutionSupport.normalizeIngredientKey(item.substitution?.originalIngredientName ?: item.originalIngredientName)
        val counts = detail.ingredients.groupingBy(::key).eachCount()
        return detail.missing.filter { key(it).isNotBlank() && counts[key(it)] == 1 }.map { item ->
            val unit = UniversalNutritionRepair.basis(item.unit)
            val sub = item.substitution
            val profile = if (sub == null) IngredientSubstitutionSupport.lookupKnownIngredientNutrition(item.ingredientName, detail.recipeRows) else null
            val existing = SubstituteCandidate(name = item.ingredientName, brand = sub?.brand.orEmpty(),
                barcode = sub?.barcode.orEmpty(), imageUrl = sub?.imageUrl.orEmpty(),
                caloriesPer100g = sub?.caloriesPer100g ?: profile?.caloriesPer100g,
                proteinPer100g = sub?.proteinPer100g ?: profile?.proteinPer100g,
                carbsPer100g = sub?.carbsPer100g ?: profile?.carbsPer100g,
                fatPer100g = sub?.fatPer100g ?: profile?.fatPer100g, defaultUnit = unit)
            val target = NutritionRepairTarget(item.ingredientName, existing.barcode, unit)
            val missingNutrition = item in detail.missingMacros
            val identity = UniversalNutritionRepair.identity(item.ingredientName)
            val savedMatches = catalog.saved[identity].orEmpty().filter {
                UniversalNutritionRepair.matches(target, it) && UniversalNutritionRepair.values(it).any(UniversalNutritionRepair::known)
            }
            val defaultMatches = catalog.defaults[identity].orEmpty().filter { UniversalNutritionRepair.matches(target, it) }
            val reference = if (missingNutrition && savedMatches.isEmpty() && defaultMatches.isEmpty() &&
                existing.brand.isBlank() && UniversalNutritionRepair.values(existing).none { UniversalNutritionRepair.known(it) }) {
                MealRepairReferenceFoods.candidate(target)
            } else null
            val selected = if (!missingNutrition) null else if (savedMatches.isNotEmpty()) {
                UniversalNutritionRepair.select(target, savedMatches).candidate
            } else UniversalNutritionRepair.select(target, defaultMatches).candidate ?: reference
            val suggestion = selected?.let { candidate ->
                val before = UniversalNutritionRepair.values(existing)
                val proposed = UniversalNutritionRepair.values(candidate)
                val compatible = before.zip(proposed).all { (old, new) ->
                    !UniversalNutritionRepair.known(old) || !UniversalNutritionRepair.known(new) || old == new
                }
                if (compatible) UniversalNutritionRepair.merge(existing, candidate).takeIf {
                    UniversalNutritionRepair.values(it) != before
                } else null
            }
            MealRepairRow(item, detail.quantityInBaseUnit[item]?.takeIf { it.isFinite() && it > 0f },
                unit, existing, suggestion, missingNutrition, suggestion != null && selected === reference)
        }
    }
}
