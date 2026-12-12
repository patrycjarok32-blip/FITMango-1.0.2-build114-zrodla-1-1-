package com.example.viewmodel

import org.junit.Assert.*
import org.junit.Test

class PlannerRecipePhotoMatchTest {
    @Test fun nameIsSearchedBeforeAnyIngredientAndWithoutPortions() {
        assertEquals("stew chicken bean",
            RecipePhotoMatching.pickerQuery("Gulasz z kurczakiem i fasolą (6 porcji)", "odrobina soli"))
        assertEquals("soup", RecipePhotoMatching.pickerQuery("Zupa krem", "450 g dyni\n80 g marchwi"))
        assertEquals(listOf("soup", "soup pumpkin"), RecipePhotoMatching.titleFirstQueries("Zupa krem", "450 g dyni\n80 g marchwi"))
        assertEquals("shakshuka", RecipePhotoMatching.pickerQuery("Warzywna szakszuka", "pomidory"))
        assertEquals("omelette spinach",
            RecipePhotoMatching.pickerQuery("Omlet ze szpinakiem", "jajka; truskawki"))
    }

    @Test fun genericPhotosNeverLeadAndNonFoodMetadataIsExcluded() {
        val exact = candidate("signature chicken bean stew on plate", "100")
        val generic = candidate("beef stew meal", "200")
        val partial = candidate("chicken stew", "300")
        val raw = candidate("raw chicken bean stew preparation", "400")
        val sign = candidate("chicken-bean-stew restaurant signboard", "500")
        val matches = RecipePhotoMatching.pickerMatches("Gulasz z kurczakiem i fasolą", "fasola, kurczak",
            "stew chicken bean", listOf(generic, raw, partial, exact, exact, sign))
        assertEquals(listOf(exact), matches.close)
        assertEquals(listOf(partial, generic), matches.other)
    }

    @Test fun simplifiedSearchStillDoesNotMistakeDifferentIngredientsForTheOriginal() {
        val zucchini = candidate("zucchini soup", "100")
        val pumpkin = candidate("pumpkin soup", "200")
        val matches = RecipePhotoMatching.pickerMatches("Zupa z dynią", "dynia",
            "soup", listOf(zucchini, pumpkin))
        assertEquals(listOf(pumpkin), matches.close)
        assertEquals(listOf(zucchini), matches.other)
    }

    private fun candidate(title: String, id: String) = RecipePhotoCandidate(title, "https://cdn.pixabay.com/$id.jpg",
        "https://pixabay.com/photos/$id/", "Autor", "Pixabay Content License", "https://pixabay.com/service/license-summary/")
}
