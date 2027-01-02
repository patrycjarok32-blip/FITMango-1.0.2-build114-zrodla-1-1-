package com.example

import androidx.compose.ui.test.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.RecipeEntity
import com.example.ui.components.RecipeDuplicateReviewDialog
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.RecipeMergeResult
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class RecipeDuplicateReviewUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun reviewShowsNutritionAndRequiresChosenKeeperWithoutMergingDifferentDish() {
        val dish = RecipeEntity(id = 1, title = "Enchimento de fajitas", description = "Porcje: 1",
            ingredients = "Kurczak — 80 g", instructions = "Usmaż", calories = 131,
            protein = 13, carbs = 10, fat = 4, category = "Przekąska")
        var merged: Pair<Long, List<Long>>? = null
        compose.setContent { MojaDietaAiTheme {
            RecipeDuplicateReviewDialog(listOf(dish, dish.copy(id = 2, imageUrl = "other"),
                dish.copy(id = 3, ingredients = "Tofu — 80 g", calories = 100)), emptyList(), {}, { keeper, ids, result ->
                    merged = keeper to ids
                    result(RecipeMergeResult(1, 0), null)
                })
        } }
        assertNull(merged)
        compose.onAllNodesWithText("131 kcal", substring = true).assertCountEquals(2)
        compose.onNodeWithTag("recipe_duplicate_keeper_2").performScrollTo().performClick()
        compose.onNodeWithText("Różne dane lub brak pewności — pozostaje osobno.").assertExists()
        compose.onNodeWithTag("recipe_duplicate_merge").performClick()
        compose.runOnIdle { assertEquals(2L to listOf(1L), merged) }
        compose.onNodeWithTag("recipe_duplicate_result").assertExists()
    }
    @Test fun bulkReviewNeedsExplicitConfirmationAcrossGroups() {
        fun dish(id: Long, title: String) = RecipeEntity(id = id, title = title, description = "",
            ingredients = "Ryż — 80 g", instructions = "", calories = 130,
            protein = 2, carbs = 25, fat = 1, category = "Obiad")
        var merged: Map<Long, List<Long>>? = null
        compose.setContent { MojaDietaAiTheme {
            RecipeDuplicateReviewDialog(listOf(dish(1, "A"), dish(2, "A"), dish(3, "B"),
                dish(4, "B"), dish(5, "B").copy(calories = 250)), emptyList(), {}, { _, _, _ -> },
                onBulkMerge = { groups, result -> merged = groups; result(RecipeMergeResult(2, 0), null) })
        } }
        compose.onNodeWithTag("recipe_duplicate_bulk").performScrollTo().performClick()
        assertNull(merged)
        compose.onNodeWithTag("recipe_duplicate_bulk_confirm").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(mapOf(1L to listOf(2L), 3L to listOf(4L)), merged) }
    }

    @Test fun preflightDoesNotOfferBlockedCopiesForConfirmation() {
        val dish = RecipeEntity(id = 1, title = "Ryż basmati", description = "",
            ingredients = "Ryż — 80 g", instructions = "", calories = 130,
            protein = 2, carbs = 25, fat = 1, category = "Obiad")
        compose.setContent { MojaDietaAiTheme {
            RecipeDuplicateReviewDialog(listOf(dish, dish.copy(id = 2)), emptyList(), {}, { _, _, _ -> error("blocked") },
                onBulkMerge = { _, _ -> error("blocked") }, preview = { emptyMap() })
        } }
        compose.waitForIdle()
        compose.onNodeWithTag("recipe_duplicate_bulk").assertDoesNotExist()
        compose.onNodeWithTag("recipe_duplicate_merge").assertIsNotEnabled()
        compose.onNodeWithText("Gotowe do scalenia: 0.", substring = true).assertExists()
    }

    @Test fun sameNameVariantsOpenOneCardAndKeepExactPortionChoice() {
        val dish = RecipeEntity(id = 1, title = "Ryż basmati", description = "",
            ingredients = "Ryż — 100 g", instructions = "", calories = 346,
            protein = 8, carbs = 75, fat = 1, category = "Przekąska")
        val entries = listOf(dish, dish.copy(id = 2, calories = 242, protein = 6, carbs = 53, ingredients = "Ryż — 70 g"))
        var chosen: Long? = null
        compose.setContent { MojaDietaAiTheme {
            var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            com.example.ui.components.RecipeVariantGroupCard(entries) { open = true }
            if (open) com.example.ui.components.RecipeVariantChooser(entries, emptyList(), { open = false }, {},
                { chosen = it.id; open = false })
        } }
        compose.onNodeWithTag("recipe_variant_open_Ryż basmati").performClick()
        compose.onNodeWithTag("recipe_variant_list").performScrollToIndex(2)
        compose.onNodeWithTag("recipe_variant_add_2").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2L, chosen) }
    }

    @Test fun blockedMergeStillAllowsPermanentKeeperChoice() {
        val row = RecipeEntity(id = 1, title = "Anabolic Whey Matrix", description = "Porcje: 1",
            ingredients = "Odżywka — 100 g", instructions = "", calories = 380,
            protein = 79, carbs = 16, fat = 1, category = "Przekąska")
        var retained = listOf(row, row.copy(id = 2, ingredients = "Odżywka — 25 g", calories = 95))
        var chosen: Long? = null
        compose.setContent { MojaDietaAiTheme {
            var entries by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(retained) }
            RecipeDuplicateReviewDialog(entries, emptyList(), {}, { _, _, _ -> error("unsafe merge") },
                preview = { emptyMap() }, onKeepVersion = { keeper, ids, result ->
                    chosen = keeper
                    assertEquals(setOf(1L, 2L), ids.toSet())
                    retained = entries.map { it.copy(variantHidden = it.id != keeper) }
                    entries = retained
                    result(1, null)
                })
        } }
        compose.onNodeWithTag("recipe_duplicate_keeper_2").performScrollTo().performClick()
        compose.onNodeWithTag("recipe_duplicate_merge").assertIsNotEnabled()
        compose.onNodeWithTag("recipe_duplicate_keep_version").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(2L, chosen)
            assertTrue(retained.single { it.id == 1L }.variantHidden)
        }
        compose.onNodeWithText("Brak powtarzających się nazw.").assertExists()
        compose.onNodeWithText("Zapisano wybór.", substring = true).assertExists()
    }

    @Test fun hiddenVersionsCanBeRestoredWithoutMerging() {
        val row = RecipeEntity(id = 1, title = "Ryż basmati", description = "", ingredients = "Ryż — 100 g",
            instructions = "", calories = 346, protein = 8, carbs = 75, fat = 1, category = "Obiad", variantHidden = true)
        var chosen: Long? = null
        compose.setContent { MojaDietaAiTheme {
            var hidden by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(listOf(row)) }
            com.example.ui.components.HiddenRecipeVariantsDialog(hidden, emptyList(), {},
                onRestore = { id, result -> chosen = id; hidden = emptyList(); result(null) })
        } }
        compose.onNodeWithTag("recipe_hidden_restore_1").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1L, chosen) }
        compose.onNodeWithText("Brak ukrytych wersji.").assertExists()
    }
}
