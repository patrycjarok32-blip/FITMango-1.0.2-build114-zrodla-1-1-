package com.example.viewmodel

object RecipeCategories {
    private val marks = Regex("\\p{M}+")
    private val whitespace = Regex("\\s+")
    private val separators = Regex("[/,;|]")
    val options = listOf("Śniadanie", "Obiad", "Kolacja", "Przekąska", "Ciasta", "Inne")
    fun normalized(value: String): String = java.text.Normalizer.normalize(
        value.lowercase(java.util.Locale.ROOT).replace('ł', 'l'), java.text.Normalizer.Form.NFD)
        .replace(marks, "").replace(whitespace, " ").trim()
    private fun single(value: String): String = when (normalized(value).trim('"', '[', ']')) {
        "breakfast", "breakfasts", "sniadanie", "sniadania", "ii sniadanie", "drugie sniadanie", "brunch" -> "Śniadanie"
        "lunch", "lunches", "obiad", "obiady", "main course", "main dish" -> "Obiad"
        "dinner", "dinners", "supper", "kolacja", "kolacje" -> "Kolacja"
        "snack", "snacks", "dessert", "desserts", "przekaska", "przekaski", "deser", "desery" -> "Przekąska"
        "ciasto", "ciasta", "cake", "cakes", "cheesecake", "cheesecakes", "sernik", "serniki", "tort", "torty" -> "Ciasta"
        else -> "Inne"
    }
    fun categories(value: String): Set<String> = value.split(separators).map(::single).toSet()
    fun canonical(value: String): String = categories(value).firstOrNull { it != "Inne" } ?: "Inne"
    fun matches(value: String, selection: String): Boolean = selection == "Wszystkie" || canonical(selection) in categories(value)
    fun label(category: String) = when (category) {
        "Śniadanie" -> "Śniadania"
        "Obiad" -> "Obiady"
        "Kolacja" -> "Kolacje"
        "Przekąska" -> "Przekąski"
        else -> category
    }
}
