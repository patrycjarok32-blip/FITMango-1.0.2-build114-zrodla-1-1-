package com.example

import com.example.viewmodel.ChatRecipeSupport
import org.junit.Assert.*
import org.junit.Test

class ChatRecipeSuggestionsTest {
    @Test fun threeRecipesInOneReplyKeepTheirOwnTitleCategoryAndIngredients() {
        val reply = """
            Oto propozycje:
            ### 1. **Śniadanie: Owsianka z jabłkiem**
            Porcje: 2
            **Składniki:**
            - Płatki — 50 g
            - Jabłko — 100 g
            **Przygotowanie:**
            1. Ugotuj płatki i dodaj jabłko.

            2. **II śniadanie** – Jogurt z malinami
            Porcje: 1
            Składniki:
            - Jogurt — 120 g
            - Maliny — 35 g
            Przygotowanie:
            1. Wymieszaj jogurt z malinami.

            ### Kolacja
            **Nazwa: Tost z pomidorem**
            Składniki:
            - Chleb — 60 g
            - Pomidor — 80 g
            Przygotowanie:
            1. Podpiecz chleb i dodaj pomidor.
        """.trimIndent()

        val suggestions = ChatRecipeSupport.suggestions(reply)
        assertEquals(listOf("Śniadanie", "II śniadanie", "Kolacja"), suggestions.map { it.mealSlot })
        assertEquals(listOf("Owsianka z jabłkiem", "Jogurt z malinami", "Tost z pomidorem"), suggestions.map { it.recipe.title })
        assertEquals("2", suggestions[0].recipe.servings)
        assertTrue(suggestions[0].recipe.ingredients.contains("50"))
        assertFalse(suggestions[0].recipe.ingredients.contains("Jogurt"))
        assertTrue(suggestions[1].recipe.ingredients.contains("Maliny"))
        assertFalse(suggestions[1].recipe.instructions.contains("Podpiecz"))
        assertTrue(suggestions[2].recipe.instructions.contains("Podpiecz"))
        assertNull(ChatRecipeSupport.draft(reply))
    }

    @Test fun incompleteSectionDoesNotGetMixedWithNextMeal() {
        val reply = """
            Obiad: Niedokończony przepis
            Składniki:
            - Ryż — 100 g
            Dinner: Sałatka
            Ingredients:
            - Pomidor — 80 g
            Instructions:
            Pokrój pomidor.
        """.trimIndent()
        val suggestion = ChatRecipeSupport.suggestions(reply).single()
        assertEquals("Kolacja", suggestion.mealSlot)
        assertFalse(suggestion.recipe.ingredients.contains("Ryż"))
    }

    @Test fun singleUncategorizedRecipeDoesNotDefaultToLunch() {
        val reply = "# Owsianka\nSkładniki:\n- Płatki — 50 g\nPrzygotowanie:\n1. Ugotuj płatki."
        val suggestion = ChatRecipeSupport.suggestions(reply).single()
        assertEquals("Owsianka", suggestion.recipe.title)
        assertNull(suggestion.mealSlot)
        assertTrue(ChatRecipeSupport.suggestions(reply + "\n" + reply).isEmpty())
        assertTrue(ChatRecipeSupport.suggestions("Śniadanie: Owsianka\nKolacja: Tost").isEmpty())
    }
}
