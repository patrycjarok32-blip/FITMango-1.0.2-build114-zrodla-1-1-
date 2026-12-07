package com.example

import com.example.data.RecipeEntity
import com.example.viewmodel.RecipeFilterSupport
import com.example.viewmodel.RecipeLibrarySource
import com.example.viewmodel.RecipeLibrarySource.*
import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeLibrarySourceTest {
    @Test fun classifiesSavedLabelsAndRealImportHostsWithoutGuessing() {
        for (source in listOf(" Instagram ", "https://www.instagram.com/reel/123/",
            "https://instagr.am/p/123/", "www.instagram.com/p/123/")) {
            assertEquals(source, INSTAGRAM, RecipeLibrarySource.classify(source))
        }
        for (source in listOf(" COOKIDOO ", "Cookido", "https://cookidoo.pl/recipes/recipe/pl/r135515",
            "https://www.cookidoo.co.uk/recipes/123", "https://cookidoo.international/recipes/123")) {
            assertEquals(source, COOKIDOO, RecipeLibrarySource.classify(source))
        }
        for (source in listOf("", "PDF", "Instagram_zbiór.pdf", "https://blog.example/instagram.com/reel/",
            "https://instagram.com.example.test/p/123", "https://cookidoo.pl.example.test/recipes",
            "https://cookidoo.pl@other.example/recipes", "https://notcookidoo.pl/recipes")) {
            assertEquals(source, OTHER, RecipeLibrarySource.classify(source))
        }
    }

    @Test fun sourceCombinesWithExistingMealCategoryQueryTimeAndFavorites() {
        val instagramLunch = recipe(1, "Lunch", "https://instagram.com/reel/123", true)
        val cookidooLunch = recipe(2, "Lunch", "Cookidoo", true)
        val cookidooDinner = recipe(3, "Dinner", "https://cookidoo.pl/r/456", true)
        val cookidooNotFavorite = recipe(4, "Lunch", "Cookidoo", false)
        val pdf = recipe(5, "Lunch", "PDF", true)
        val index = listOf(instagramLunch, cookidooLunch, cookidooDinner, cookidooNotFavorite, pdf)
            .map { RecipeFilterSupport.index(it, 14, noCook = false, work = false) }

        assertEquals(listOf(instagramLunch), RecipeFilterSupport.filter(
            index, "soczewica", "Obiad", "Do 15 minut", true, INSTAGRAM))
        assertEquals(listOf(cookidooLunch), RecipeFilterSupport.filter(
            index, "soczewica", "Obiad", "Do 15 minut", true, COOKIDOO))
        assertEquals(listOf(instagramLunch, cookidooLunch, pdf), RecipeFilterSupport.filter(
            index, "soczewica", "Obiad", "Do 15 minut", true))
        assertEquals(emptyList<RecipeEntity>(), RecipeFilterSupport.filter(
            index, "jabłko", "Obiad", "Do 15 minut", true, COOKIDOO))
    }

    private fun recipe(id: Long, category: String, source: String, favorite: Boolean) =
        RecipeEntity(id = id, title = "Zupa", description = "", ingredients = "Soczewica",
            instructions = "Ugotuj", calories = 300, protein = 12, carbs = 45, fat = 7,
            category = category, isFavorite = favorite, source = source)
}
