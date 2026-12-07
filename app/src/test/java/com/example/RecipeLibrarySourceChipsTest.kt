package com.example

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.RecipeLibrarySourceChips
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.RecipeLibrarySource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class RecipeLibrarySourceChipsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectsEachSourceAndReturnsToAll() {
        val selected = mutableStateOf(RecipeLibrarySource.ALL)
        compose.setContent {
            MojaDietaAiTheme { RecipeLibrarySourceChips(selected.value) { selected.value = it } }
        }
        compose.onNodeWithTag("recipe_source_ALL").assertIsSelected()
        compose.onNodeWithTag("recipe_source_INSTAGRAM").performClick().assertIsSelected()
        compose.onNodeWithTag("recipe_source_COOKIDOO").performClick().assertIsSelected()
        compose.onNodeWithTag("recipe_source_ALL").performClick().assertIsSelected()
    }
}
