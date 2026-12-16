package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.time.LocalDate
import java.util.TreeSet
import kotlin.math.abs
import kotlin.math.roundToInt

/** Generates only references to recipes already present in the user's local database. */
object LocalFourMealPlanner {
    val SLOTS = listOf("Śniadanie", "II śniadanie", "Obiad", "Kolacja")
    private val shares = listOf(0.25, 0.15, 0.35, 0.25)
    private const val ROTATION_DAYS = 7L
    internal const val DEFAULT_ALLOW_REPEATS = true
    private val categorySeparator = Regex("[/,;|&]|\\s+(?:lub|and|or)\\s+", RegexOption.IGNORE_CASE)
    private val secondBreakfast = Regex("\\b(?:ii\\.? sniadani\\w*|drugie sniadani\\w*|2\\.? sniadani\\w*|sniadani\\w* (?:ii|2)|second breakfast|breakfast (?:ii|2))\\b")
    private val preparation = Regex("\\b(?:ugotuj|gotuj|upiecz|piecz|usmaz|smaz|udus|dus|upraz|praz|zagotuj|zblenduj|zmiksuj|ubij|boil|cook|bake|roast|fry|steam|simmer|blend|whisk)\\b")
    private val mainMealTags = Regex("\\b(?:dani[ae] glowne|danie obiadowe|main (?:courses?|dish(?:es)?|meals?)|entrees?|soups?|zup[ay])\\b")

    private val portionSizes = listOf(1f, 0.75f, 1.25f, 1.5f, 0.5f, 1.75f, 2f)
    private const val MAX_DAY_OPTIONS = 96
    private const val MAX_CALORIE_BUCKETS = 72
    internal const val REDO_HISTORY_SIZE = 5

    internal inline fun caloriesForCandidate(recipe: RecipeEntity, compute: () -> Int?): Int =
        recipe.calories.takeIf { it > 0 } ?: (compute()?.coerceAtLeast(0) ?: 0)

    // Photo downloads and favorite toggles don't change eligibility or nutrition.
    internal fun sameRecipeForSave(expected: RecipeEntity, current: RecipeEntity?): Boolean {
        if (current == null) return false
        return expected.copy(
            description = expected.description.substringBefore("\n\nZdjęcie: "),
            isFavorite = current.isFavorite,
            imageUrl = current.imageUrl
        ) == current.copy(description = current.description.substringBefore("\n\nZdjęcie: "))
    }

    // A short imported summary can hide the actual list in the structured table.
    internal fun needsStructuredIngredients(recipe: RecipeEntity): Boolean =
        recipe.source != QuickUseSupport.PRODUCT_SOURCE &&
            (recipe.calories <= 0 || recipe.ingredients.none { it == '\n' || it == ';' || it == ',' })

    /** Use the same occupancy rules for the dialog and the transactional generator. */
    fun missingSlots(date: LocalDate, existing: List<MealPlanEntity>): List<String> =
        missingSlots(existing.filter { LegacyPlanDates.knownDate(it) == date })

    private fun missingSlots(scheduled: List<MealPlanEntity>): List<String> {
        val occupied = scheduled.mapTo(mutableSetOf()) { MealPlannerSupport.normalizeMealType(it.mealType) }
        return SLOTS.filterNot { it in occupied }
    }

    private data class Candidate(val recipe: RecipeEntity, val key: String, val categories: Set<String>, val portions: List<Pair<Float, Int>>)

    private data class Choice(val candidate: Candidate, val servings: Float, val calories: Int,
        val repeated: Boolean, val rotationCost: Int) {
        val key get() = candidate.key
    }

    private data class DayOption(
        val selections: List<Pair<String, Choice>> = emptyList(),
        val used: Set<String>,
        val calories: Long,
        val duplicateCount: Int = 0,
        val repeatCount: Int = 0,
        val rotationCost: Int = 0,
        val portionCost: Float = 0f,
        val mealBalanceCost: Double = 0.0,
    )

    fun generate(start: LocalDate, days: Int, recipes: List<RecipeEntity>,
        existing: List<MealPlanEntity>, targetCalories: Int, pausedDates: Set<LocalDate> = emptySet(),
        lastGenerated: Map<String, String> = emptyMap()): List<MealPlanEntity> =
        generateDetailed(start, days, recipes, existing, targetCalories, pausedDates,
            lastGenerated.mapValues { listOf(it.value) }).meals

    internal data class GenerationResult(
        val meals: List<MealPlanEntity>,
        val constrainedRepeatSlots: Set<String>,
        val skippedRepeatsBySlot: Map<String, Int> = emptyMap(),
        val noRecipeBySlot: Map<String, Int> = emptyMap(),
        val farFromTargetByDay: Map<LocalDate, Long> = emptyMap(),
        val missingCaloriesBySlot: Map<String, Int> = emptyMap(),
        val deferredCaloriesBySlot: Set<String> = emptySet(),
    )

    /** Bounded single-pass picker using saved recipe calories only. No nutrition I/O or
     * combinations of recipes. Each empty slot gets the best matching valid portion. */
    internal fun generateQuick(
        start: LocalDate, days: Int, recipes: List<RecipeEntity>, existing: List<MealPlanEntity>,
        targetCalories: Int, pausedDates: Set<LocalDate> = emptySet(),
        history: Map<String, List<String>> = emptyMap(), allowRepeats: Boolean = DEFAULT_ALLOW_REPEATS,
        ingredientsByRecipe: Map<Long, List<RecipeIngredientEntity>> = emptyMap(),
        checkActive: () -> Unit = {},
    ): GenerationResult {
        require(days in setOf(1, 3, 7))
        val first = start.minusDays(ROTATION_DAYS)
        val last = start.plusDays(days - 1L + ROTATION_DAYS)
        val byDate = existing.mapNotNull { meal ->
            LegacyPlanDates.knownDate(meal)?.takeIf { it in first..last }?.let { it to meal }
        }.groupBy({ it.first }, { it.second })
        val gapsByDate = (0 until days).map { start.plusDays(it.toLong()) }.filterNot { it in pausedDates }
            .associateWith { missingSlots(byDate[it].orEmpty()) }
        val wanted = gapsByDate.values.flatten().toSet()
        if (wanted.isEmpty()) return GenerationResult(emptyList(), emptySet())
        require(recipes.isNotEmpty()) { "Baza przepisów jest pusta. Dodaj przepisy przed generowaniem jadłospisu." }

        val memo = mutableMapOf<String, Set<String>>()
        val available = wanted.associateWith { mutableListOf<Candidate>() }
        val withoutCalories = mutableMapOf<String, Int>()
        val canonicalTitles = mutableMapOf<Long, String>()
        for (recipe in recipes) {
            checkActive()
            if (recipe.id <= 0 || recipe.title.isBlank()) continue
            val categories = memo.getOrPut(recipe.category) { recipeSlots(recipe.category) }
            val matches = categories.filter { it in wanted }
            if (matches.isEmpty() || !isDish(recipe, ingredientsByRecipe[recipe.id].orEmpty())) continue
            if (recipe.calories <= 0) {
                matches.forEach { withoutCalories[it] = withoutCalories.getOrDefault(it, 0) + 1 }
                continue
            }
            val key = RecipeCategories.normalized(recipe.title)
            canonicalTitles[recipe.id] = key
            val candidate = Candidate(recipe, key, categories,
                portionSizes.mapNotNull { size ->
                    (recipe.calories * size).roundToInt().takeIf { it > 0 }?.let { size to it }
                })
            matches.forEach { available.getValue(it).add(candidate) }
        }
        val seen = mutableMapOf<String, MutableSet<Long>>()
        byDate.forEach { (date, meals) ->
            meals.forEach { meal ->
                val key = canonicalTitles[meal.recipeId] ?: RecipeCategories.normalized(meal.recipeTitle)
                seen.getOrPut(key) { mutableSetOf() }.add(date.toEpochDay())
            }
        }
        history.forEach { (key, titles) ->
            val date = MealPlannerSupport.parsePlanDate(key.substringBefore('|'))
            if (date != null && date in first..last)
                titles.forEach { seen.getOrPut(it) { mutableSetOf() }.add(date.toEpochDay()) }
        }
        val added = mutableListOf<MealPlanEntity>()
        val forcedRepeats = linkedSetOf<String>()
        val skipped = mutableMapOf<String, Int>()
        val noDish = mutableMapOf<String, Int>()
        val missingCalories = mutableMapOf<String, Int>()
        val far = linkedMapOf<LocalDate, Long>()
        val target = targetCalories.coerceAtLeast(1).toLong()
        data class Pick(val candidate: Candidate, val size: Float, val calories: Int, val repeated: Boolean,
            val tier: Int, val score: Double)
        for ((date, gaps) in gapsByDate) {
            checkActive()
            if (gaps.isEmpty()) continue
            val day = date.toEpochDay()
            val scheduled = byDate[date].orEmpty()
            val used = scheduled.mapTo(mutableSetOf()) {
                canonicalTitles[it.recipeId] ?: RecipeCategories.normalized(it.recipeTitle)
            }
            var total = scheduled.sumOf { it.calories.coerceAtLeast(0).toLong() }
            // Don't reserve calories for a slot with no usable dishes.
            var weight = gaps.filter { available[it].orEmpty().isNotEmpty() }.sumOf { shares[SLOTS.indexOf(it)] }
            for (slot in gaps) {
                val candidates = available[slot].orEmpty()
                if (candidates.isEmpty()) {
                    val counts = if (slot in withoutCalories) missingCalories else noDish
                    counts[slot] = counts.getOrDefault(slot, 0) + 1
                    continue
                }
                val share = shares[SLOTS.indexOf(slot)]
                val ideal = maxOf((target - total) * share / weight.coerceAtLeast(share), target * share * .35)
                weight -= share
                var best: Pick? = null
                for (candidate in candidates) {
                    checkActive()
                    val duplicate = candidate.key in used
                    val nearest = seen[candidate.key]?.minOfOrNull { abs(day - it) }
                    val repeat = duplicate || (nearest != null && nearest <= ROTATION_DAYS)
                    if (repeat && !allowRepeats) continue
                    for ((size, calories) in candidate.portions) {
                        val tier = when {
                            duplicate -> 3
                            !repeat && calories >= ideal * .65 -> 0
                            repeat && calories >= ideal * .65 -> 1
                            !repeat -> 1
                            else -> 2
                        }
                        val score = abs(calories - ideal) + abs(size - 1f) * 2.0 +
                            (if (repeat) 45.0 + (ROTATION_DAYS + 1L - (nearest ?: ROTATION_DAYS)) else 0.0)
                        val previous = best
                        if (previous == null || tier < previous.tier || (tier == previous.tier &&
                                (score < previous.score || (score == previous.score && candidate.recipe.id < previous.candidate.recipe.id)))) {
                            best = Pick(candidate, size, calories, repeat, tier, score)
                        }
                    }
                }
                val pick = best
                if (pick == null) {
                    skipped[slot] = skipped.getOrDefault(slot, 0) + 1
                    continue
                }
                if (pick.repeated) forcedRepeats += slot
                val recipe = pick.candidate.recipe
                added += MealPlanEntity(dayOfWeek = date.toString(), mealType = slot, recipeId = recipe.id,
                    recipeTitle = recipe.title, servings = pick.size, calories = pick.calories)
                total += pick.calories
                used += pick.candidate.key
                seen.getOrPut(pick.candidate.key) { mutableSetOf() }.add(day)
            }
            if (abs(total - target) > 25) far[date] = total
        }
        return GenerationResult(added, forcedRepeats, skipped, noDish, far, missingCalories)
    }

    internal fun generateDetailed(start: LocalDate, days: Int, recipes: List<RecipeEntity>,
        existing: List<MealPlanEntity>, targetCalories: Int, pausedDates: Set<LocalDate> = emptySet(),
        generatedHistory: Map<String, List<String>> = emptyMap(), allowRepeats: Boolean = DEFAULT_ALLOW_REPEATS,
        ingredientsByRecipe: Map<Long, List<RecipeIngredientEntity>> = emptyMap(),
        existingCalories: (MealPlanEntity) -> Int = { it.calories },
        portionCalories: (RecipeEntity, Float) -> Int = { recipe, servings ->
            (recipe.calories * servings).roundToInt()
        },
        checkActive: () -> Unit = {},
        canInferCalories: (hasReadyDishForAllItsSlots: Boolean) -> Boolean = { true },
    ): GenerationResult {
        require(days in setOf(1, 3, 7))
        // A complete plan is a no-op even when its original recipes are no longer in the library.
        val lastPlannedDay = start.plusDays(days - 1L)
        val firstDay = start.minusDays(ROTATION_DAYS)
        val lastDay = lastPlannedDay.plusDays(ROTATION_DAYS)
        val mealsByDate = existing.mapNotNull { meal ->
            // Only dates recoverable from the entry itself are allowed to occupy slots.
            LegacyPlanDates.knownDate(meal)?.takeIf { it in firstDay..lastDay }?.let { it to meal }
        }.groupBy({ it.first }, { it.second })
        val gapsByDate = (0 until days).map { start.plusDays(it.toLong()) }.filterNot { it in pausedDates }
            .associateWith { date -> missingSlots(mealsByDate[date].orEmpty()) }
        if (gapsByDate.values.all { it.isEmpty() }) return GenerationResult(emptyList(), emptySet())
        require(recipes.isNotEmpty()) { "Baza przepisów jest pusta. Dodaj przepisy przed generowaniem jadłospisu." }

        val needed = gapsByDate.values.flatten().toSet()
        val assignedDishes = mutableMapOf<String, Int>()
        val categoryCache = mutableMapOf<String, Set<String>>()
        val readySlots = mutableSetOf<String>()
        val deferredSlots = linkedSetOf<String>()
        // Establish candidates with actual saved calories first. Optional estimates for
        // an unpriced library must not consume the time needed to pick a valid plan.
        val available = (recipes.asSequence().filter { it.calories > 0 } +
            recipes.asSequence().filter { it.calories <= 0 })
            .filter { it.id > 0L && it.title.isNotBlank() }
            .mapNotNull { recipe ->
                checkActive()
                val categories = categoryCache.getOrPut(recipe.category) { recipeSlots(recipe.category) }
                val matchingSlots = categories.filter { it in needed }
                if (matchingSlots.isEmpty() || !isDish(recipe, ingredientsByRecipe[recipe.id].orEmpty())) return@mapNotNull null
                if (recipe.calories <= 0 && !canInferCalories(matchingSlots.all { it in readySlots })) {
                    deferredSlots.addAll(matchingSlots)
                    return@mapNotNull null
                }
                matchingSlots.forEach { slot -> assignedDishes[slot] = assignedDishes.getOrDefault(slot, 0) + 1 }
                val portions = portionSizes.mapNotNull { size ->
                    portionCalories(recipe, size).takeIf { it > 0 }?.let { size to it }
                }
                portions.takeIf { it.isNotEmpty() }?.let {
                    readySlots.addAll(matchingSlots)
                    Candidate(recipe, RecipeCategories.normalized(recipe.title), categories, it)
                }
            }.toList()
        val scheduledIds = mealsByDate.values.flatten().mapTo(mutableSetOf()) { it.recipeId }
        val keyById = recipes.asSequence().filter { it.id in scheduledIds }
            .associate { it.id to RecipeCategories.normalized(it.title) }
        val usesByKey = mutableMapOf<String, MutableSet<Long>>()
        fun keyOf(meal: MealPlanEntity) = keyById[meal.recipeId] ?: RecipeCategories.normalized(meal.recipeTitle)
        mealsByDate.forEach { (date, meals) ->
            meals.forEach { usesByKey.getOrPut(keyOf(it)) { mutableSetOf() }.add(date.toEpochDay()) }
        }

        // Keep recently suggested dishes out of a new plan even when their original rows were deleted.
        generatedHistory.forEach { (slotKey, titles) ->
            val date = MealPlannerSupport.parsePlanDate(slotKey.substringBefore('|')) ?: return@forEach
            if (date in firstDay..lastDay) {
                titles.forEach { title -> usesByKey.getOrPut(title) { mutableSetOf() }.add(date.toEpochDay()) }
            }
        }
        val added = mutableListOf<MealPlanEntity>()
        val constrainedRepeatSlots = linkedSetOf<String>()
        val skippedRepeatsBySlot = linkedMapOf<String, Int>()
        val noRecipeBySlot = linkedMapOf<String, Int>()
        val missingCaloriesBySlot = linkedMapOf<String, Int>()
        val farFromTargetByDay = linkedMapOf<LocalDate, Long>()
        val target = targetCalories.coerceAtLeast(1).toLong()
        for ((date, gaps) in gapsByDate) {
            checkActive()
            if (gaps.isEmpty()) continue
            val day = date.toEpochDay()
            val scheduled = mealsByDate[date].orEmpty()
            val usedToday = scheduled.mapTo(mutableSetOf(), ::keyOf)
            val savedCalories = scheduled.sumOf { existingCalories(it).coerceAtLeast(0).toLong() }
            val totalShare = gaps.sumOf { shares[SLOTS.indexOf(it)] }
            val ideals = gaps.map { slot ->
                val share = shares[SLOTS.indexOf(slot)]
                maxOf((target - savedCalories) * share / totalShare, target * share * 0.5)
            }
            val choicesBySlot = gaps.mapIndexed { index, slot ->
                val ideal = ideals[index]
                val redo = generatedHistory[historyKey(date, slot)].orEmpty()
                val allChoices = available.filter { slot in it.categories }.flatMap { candidate ->
                    val recent = usesByKey[candidate.key].orEmpty().map { abs(day - it) }
                        .filter { it <= ROTATION_DAYS }
                    val rank = redo.indexOf(candidate.key)
                    val repeat = rank >= 0 || recent.isNotEmpty()
                    val cost = (if (rank >= 0) (REDO_HISTORY_SIZE - rank) * 32 else 0) +
                        (recent.minOrNull()?.let { (ROTATION_DAYS + 1 - it).toInt() } ?: 0)
                    candidate.portions.map { (size, calories) -> Choice(candidate, size, calories, repeat, cost) }
                }
                if (allChoices.isEmpty() && slot !in deferredSlots) {
                    val reason = if (assignedDishes.containsKey(slot)) missingCaloriesBySlot else noRecipeBySlot
                    reason[slot] = reason.getOrDefault(slot, 0) + 1
                }
                // Filter explicit strict mode before applying the calorie preference. A recent
                // large portion must not hide an otherwise valid smaller, unused dish.
                val allowed = if (allowRepeats) allChoices else allChoices.filterNot { it.repeated }
                val meaningful = allowed.filter { it.calories >= ideal * 0.65 }
                meaningful.ifEmpty { allowed }
                    .groupBy { it.calories / 5 }.entries
                    .let { buckets ->
                        if (buckets.size <= MAX_CALORIE_BUCKETS) buckets.toList()
                        else buckets.sortedBy { abs(it.key * 5.0 - ideal) }.take(MAX_CALORIE_BUCKETS)
                    }.flatMap { (_, group) ->
                        group.sortedWith(compareBy<Choice> { it.key in usedToday }.thenBy { it.repeated }
                            .thenBy { it.rotationCost }.thenBy { abs(it.servings - 1f) }
                            .thenBy { abs(it.calories - ideal) }.thenBy { it.candidate.recipe.id })
                            .distinctBy { it.key }.take(SLOTS.size)
                    }
            }
            var options = listOf(DayOption(used = usedToday, calories = savedCalories))
            for ((index, slot) in gaps.withIndex()) {
                val choices = choicesBySlot[index]
                val later = choicesBySlot.drop(index + 1).filter { it.isNotEmpty() }
                val low = later.sumOf { choicesForSlot -> choicesForSlot.minOf { it.calories }.toLong() }
                val high = later.sumOf { choicesForSlot -> choicesForSlot.maxOf { it.calories }.toLong() }
                val ideal = ideals[index]
                val expectedLater = (index + 1 until gaps.size).sumOf { next ->
                    choicesBySlot[next].minByOrNull { abs(it.calories - ideals[next]) }?.calories?.toLong() ?: 0L
                }
                val order = OptionOrder(low, high, expectedLater, target)
                // Retain only the best frontier while scanning. Do not allocate/sort a list
                // of every partial combination for large recipe libraries.
                val frontier = BoundedFrontier(order)
                for (option in options) {
                    checkActive()
                    frontier.offer(option)
                    for (choice in choices) {
                        val duplicate = choice.key in option.used
                        if (duplicate && !allowRepeats) continue
                        val calories = option.calories + choice.calories
                        val duplicates = option.duplicateCount + if (duplicate) 1 else 0
                        val repeats = option.repeatCount + if (choice.repeated || duplicate) 1 else 0
                        val rotation = option.rotationCost + choice.rotationCost
                        val portionCost = option.portionCost + abs(choice.servings - 1f)
                        val balance = option.mealBalanceCost + abs(choice.calories - ideal)
                        // Most expansions lose. Compare before copying the selection list and recipe set.
                        if (frontier.rejects(option.selections.size + 1, calories, duplicates,
                                repeats, rotation, portionCost, balance)) continue
                        frontier.offer(DayOption(option.selections + (slot to choice), option.used + choice.key,
                            calories, duplicates, repeats, rotation, portionCost, balance))
                    }
                }
                options = frontier.options()

            }
            val selected = options.first()
            val selectedBySlot = selected.selections.toMap()
            val usedAfter = usedToday.toMutableSet()
            for (slot in gaps) {
                val choice = selectedBySlot[slot]
                if (choice == null) {
                    if (available.any { slot in it.categories }) {
                        skippedRepeatsBySlot[slot] = skippedRepeatsBySlot.getOrDefault(slot, 0) + 1
                    }
                    continue
                }
                if (choice.repeated || choice.key in usedAfter) constrainedRepeatSlots += slot
                val recipe = choice.candidate.recipe
                added += MealPlanEntity(dayOfWeek = date.toString(), mealType = slot, recipeId = recipe.id,
                    recipeTitle = recipe.title, servings = choice.servings, calories = choice.calories)
                usedAfter += choice.key
                usesByKey.getOrPut(choice.key) { mutableSetOf() }.add(day)
            }
            if (abs(selected.calories - target) > 25) farFromTargetByDay[date] = selected.calories
        }
        return GenerationResult(added, constrainedRepeatSlots, skippedRepeatsBySlot, noRecipeBySlot, farFromTargetByDay, missingCaloriesBySlot, deferredSlots)
    }

    private class OptionOrder(
        private val low: Long, private val high: Long, private val expectedLater: Long, private val target: Long
    ) : Comparator<DayOption> {
        private fun distance(calories: Long) = maxOf(0L, calories + low - target, target - calories - high)

        override fun compare(a: DayOption, b: DayOption): Int = compare(
            a.selections.size, a.calories, a.duplicateCount, a.repeatCount, a.rotationCost,
            a.portionCost, a.mealBalanceCost, b
        )

        fun compare(filled: Int, calories: Long, duplicates: Int, repeats: Int, rotation: Int,
            portion: Float, balance: Double, b: DayOption): Int {
            var cmp = b.selections.size.compareTo(filled)
            if (cmp != 0) return cmp
            cmp = duplicates.compareTo(b.duplicateCount)
            if (cmp != 0) return cmp
            cmp = repeats.compareTo(b.repeatCount)
            if (cmp != 0) return cmp
            cmp = distance(calories).compareTo(distance(b.calories))
            if (cmp != 0) return cmp
            cmp = abs(calories + expectedLater - target).compareTo(abs(b.calories + expectedLater - target))
            if (cmp != 0) return cmp
            cmp = rotation.compareTo(b.rotationCost)
            if (cmp != 0) return cmp
            cmp = portion.compareTo(b.portionCost)
            return if (cmp != 0) cmp else balance.compareTo(b.mealBalanceCost)
        }
    }

    private class BoundedFrontier(private val order: OptionOrder) {
        private data class Key(val filled: Int, val calories: Long, val recipes: Set<String>)
        private data class Entry(val orderAdded: Int, val option: DayOption, val key: Key)
        private var serial = 0
        private val entries = TreeSet<Entry> { a, b ->
            val rank = order.compare(a.option, b.option)
            if (rank != 0) rank else a.orderAdded.compareTo(b.orderAdded)
        }
        private val byKey = HashMap<Key, Entry>()

        fun rejects(filled: Int, calories: Long, duplicates: Int, repeats: Int, rotation: Int,
            portion: Float, balance: Double): Boolean =
            entries.size >= MAX_DAY_OPTIONS &&
                order.compare(filled, calories, duplicates, repeats, rotation, portion, balance, entries.last().option) >= 0

        fun offer(option: DayOption) {
            if (entries.size >= MAX_DAY_OPTIONS && order.compare(option, entries.last().option) >= 0) return
            val key = Key(option.selections.size, option.calories / 3, option.used)
            val previous = byKey[key]
            if (previous != null) {
                if (order.compare(option, previous.option) >= 0) return
                entries.remove(previous)
            }
            val entry = Entry(serial++, option, key)
            entries.add(entry)
            byKey[key] = entry
            if (entries.size > MAX_DAY_OPTIONS) entries.pollLast()?.let { byKey.remove(it.key) }
        }

        fun options(): List<DayOption> = entries.map { it.option }
    }

    private fun isDish(recipe: RecipeEntity, structured: List<RecipeIngredientEntity>): Boolean {
        val source = RecipeCategories.normalized(recipe.source)
        val instructions = RecipeCategories.normalized(recipe.instructions)
        val description = RecipeCategories.normalized(recipe.description)
        if (recipe.source == QuickUseSupport.PRODUCT_SOURCE || "openfoodfacts" in source ||
            source == "etykieta produktu" || "produkt gotowy do spozycia" in instructions ||
            "wlasny produkt na 100" in instructions || "produkt z etykiety" in description ||
            "produkt z open food facts" in description || "wlasny produkt." in description) return false
        fun countNames(names: List<String>) = names.asSequence()
            .filterNot(IngredientSubstitutionSupport::isIgnoredSeasoning)
            .map(RecipeCategories::normalized).filter { it.isNotBlank() }.distinct().take(2).count()
        val textCount = countNames(MealPlannerSupport.parseRecipeIngredients(recipe.ingredients).map { it.name })
        val structuredCount = countNames(structured.map { it.foodName })
        // Check the two representations separately: a text alias and a structured name
        // for the same food must not turn a single product into a dish.
        val count = maxOf(textCount, structuredCount)
        return count >= 2 || (count == 1 && preparation.containsMatchIn(instructions))
    }

    internal fun historyKey(date: LocalDate, slot: String) = "$date|$slot"

    internal fun readRotationHistory(stored: String): List<String> =
        stored.lineSequence().map(RecipeCategories::normalized).filter { it.isNotBlank() }
            .distinct().take(REDO_HISTORY_SIZE).toList()

    internal fun rememberRotationTitle(previous: List<String>, title: String): List<String> =
        (listOf(RecipeCategories.normalized(title)) + previous).filter { it.isNotBlank() }
            .distinct().take(REDO_HISTORY_SIZE)

    private fun recipeSlots(category: String): Set<String> = category.split(categorySeparator).mapNotNull { part ->
        val tag = RecipeCategories.normalized(part).trim('"', '[', ']').trim()
        when {
            secondBreakfast.containsMatchIn(tag) -> "II śniadanie"
            tag.contains("sniadan") || tag.contains("breakfast") ||
                RecipeCategories.canonical(tag) == "Śniadanie" -> "Śniadanie"
            tag.contains("obiad") || tag.contains("lunch") || mainMealTags.containsMatchIn(tag) ||
                RecipeCategories.canonical(tag) == "Obiad" -> "Obiad"
            tag.contains("kolac") || tag.contains("dinner") || tag.contains("supper") ||
                RecipeCategories.canonical(tag) == "Kolacja" -> "Kolacja"
            tag.contains("przekask") || tag.contains("snack") ||
                RecipeCategories.canonical(tag) == "Przekąska" -> "II śniadanie"
            else -> null
        }
    }.toSet()
}
