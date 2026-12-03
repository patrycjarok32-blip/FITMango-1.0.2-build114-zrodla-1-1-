package com.example.viewmodel

internal data class ChatRecipeSuggestion(val recipe: ImportedRecipe, val mealSlot: String?)

object ChatRecipeSupport {
    private val markdownPrefix = Regex("""^(?:#{1,6}\s*|>\s*|[-•*]\s+|\d+[.)]\s+)+""")
    private val mealHeading = Regex(
        """^(ii\s+[sś]niadanie|drugie\s+[sś]niadanie|second breakfast|[sś]niadanie|breakfast|obiad|lunch|kolacja|dinner|supper|przek[aą]ska|podwieczorek|snack)(?:\s*[:.\-–—]\s*(.*))?$""",
        RegexOption.IGNORE_CASE
    )
    private val ingredientsHeader = Regex(
        """^(?:składniki|skladniki|ingredients|lista składników|potrzebujesz|co potrzebujesz)(?:\s*[:\-–—].*|\s*)$""",
        RegexOption.IGNORE_CASE
    )
    private val instructionsHeader = Regex(
        """^(?:przygotowanie|spos[oó]b przygotowania|wykonanie|instrukcj[ae]|kroki|przepis|instructions|preparation)(?:\s*[:\-–—].*|\s*)$""",
        RegexOption.IGNORE_CASE
    )
    private val namePrefix = Regex("""^(?:nazwa|danie)\s*:\s*""", RegexOption.IGNORE_CASE)
    private val metadata = Regex("""^(?:porcj[ei]|liczba porcji|servings|yield|kalorie|makro|wartości odżywcze)\b.*|^\d+\s*kcal\b.*""", RegexOption.IGNORE_CASE)

    fun draft(text: String): ImportedRecipe? = suggestions(text).singleOrNull()?.recipe

    internal fun suggestions(text: String): List<ChatRecipeSuggestion> {
        if (text.length > 100_000 || text.trimStart().startsWith("Błąd:")) return emptyList()
        val lines = text.lines().map { it.replace("**", "").replace("__", "").trim() }
        val headings = lines.mapIndexedNotNull { index, line -> mealHeading.matchEntire(stripPrefix(line))?.let { index to it } }
        if (headings.isEmpty()) return listOfNotNull(parseBlock(lines, null, null))
        // A complete recipe before the first category makes the response ambiguous.
        if (lines.take(headings.first().first).any { ingredientsHeader.matches(stripPrefix(it)) }) return emptyList()
        return headings.mapIndexedNotNull { index, (start, heading) ->
            val end = headings.getOrNull(index + 1)?.first ?: lines.size
            val slot = MealPlannerSupport.normalizeMealType(heading.groupValues[1].replace(Regex("""\s+"""), " "))
            parseBlock(lines.subList(start + 1, end), slot, heading.groupValues[2].trim().ifBlank { null })
        }
    }

    private fun stripPrefix(line: String): String = line.replace(markdownPrefix, "").trim()

    private fun parseBlock(lines: List<String>, slot: String?, headingTitle: String?): ChatRecipeSuggestion? {
        val headings = lines.map(::stripPrefix)
        val ingredients = headings.indices.filter { ingredientsHeader.matches(headings[it]) }
        val instructions = headings.indices.filter { instructionsHeader.matches(headings[it]) }
        val start = ingredients.singleOrNull() ?: return null
        val steps = instructions.singleOrNull()?.takeIf { it > start } ?: return null
        val prefix = headings.take(start).filter(String::isNotBlank)
        val title = (headingTitle ?: prefix.lastOrNull { !metadata.matches(it) })
            ?.replace(namePrefix, "")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 200 } ?: return null
        val body = lines.drop(start).mapIndexed { index, line ->
            if (index == 0 || index == steps - start || metadata.matches(headings[index + start])) headings[index + start]
            else line
        }
        // A Markdown divider ends this recipe; commentary after it is not a cooking step.
        val end = body.indexOfFirst { it.matches(Regex("""^[-*_]{3,}$""")) }
        if (end in 0..(steps - start)) return null
        val recipeText = (listOf(title) + prefix.filter(metadata::matches) +
            (if (end < 0) body else body.take(end))).joinToString("\n")
        val recipe = parseStructuredRecipeText(recipeText, "AI Dietetyk") ?: return null
        return ChatRecipeSuggestion(recipe.copy(title = title, nutritionIsEstimated = true), slot)
    }
}
