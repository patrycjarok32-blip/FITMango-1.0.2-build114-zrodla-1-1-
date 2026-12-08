package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.TrainingMapGroup
import com.example.ui.components.TrainingMapSupport
import com.example.ui.components.WorkoutTrainingMapHistory
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class TrainingMapTest {
    @get:Rule val compose = createComposeRule()
    private val latest = WorkoutSession("new", "2026-12-08", "Góra", 1000,
        listOf(
            WorkoutEntry("Pompki", 1, 8, 0.0, true),
            WorkoutEntry("WIOSLOWANIE HANTLAMI", 1, 10, 5.0, true),
            WorkoutEntry("WIOSLOWANIE HANTLAMI", 2, 9, 5.0, true),
            WorkoutEntry("Przysiad", 1, 12, 20.0, false),
            WorkoutEntry("Moje ćwiczenie", 1, 7, 0.0, true),
            WorkoutEntry("Uginanie na biceps", 1, 12, 4.0, true),
        ), ended = 9000)
    private val older = latest.copy(id = "old", title = "Dół", ended = 8000,
        entries = listOf(WorkoutEntry("Hip thrust", 1, 10, 40.0, true)))

    @Test fun classifiesOnlyCompletedRecordedSetsAndLeavesUnknownUnmapped() {
        val map = TrainingMapSupport.entries(latest)
        assertEquals(listOf(10, 9), map.getValue(TrainingMapGroup.BACK).map { it.reps })
        assertEquals(listOf("Moje ćwiczenie"), map.getValue(TrainingMapGroup.UNKNOWN).map { it.exercise })
        assertEquals(1, map.getValue(TrainingMapGroup.BICEPS).size)
        assertFalse(map.containsKey(TrainingMapGroup.THIGHS))
        assertTrue(TrainingMapSupport.entries(latest.copy(ended = 0)).isEmpty())
    }

    @Test fun historyHasOnlySavedSessionsWithDoneSets() {
        val pending = latest.copy(id = "pending", ended = 0)
        val empty = latest.copy(id = "empty", entries = listOf(latest.entries.first().copy(done = false)))
        assertEquals(listOf(latest, older), TrainingMapSupport.sessions(listOf(pending, older, empty, latest)))
    }

    @Test fun mapFromHistoryShowsRecordedSetsAndLetsUserSelectBackAndOlderSession() {
        compose.setContent { MojaDietaAiTheme { WorkoutTrainingMapHistory(listOf(older, latest)) } }
        compose.onNodeWithTag("saved_training_map").assertDoesNotExist()
        compose.onNodeWithTag("open_saved_training_maps").performClick()
        compose.onNodeWithTag("training_map_silhouette_front").assertExists()
        compose.onNodeWithTag("training_map_group_BACK").performClick()
        compose.onNodeWithTag("training_map_silhouette_back").assertExists()
        compose.onNodeWithTag("training_map_selected").assertTextEquals("Plecy")
        compose.onNodeWithText("WIOSLOWANIE HANTLAMI").assertExists()
        compose.onNodeWithText("1. × 10 powt. · 2. × 9 powt.").assertExists()
        compose.onNodeWithText("Przysiad").assertDoesNotExist()
        compose.onNodeWithText("Starszy").performClick()
        compose.onNodeWithText("Dół · 2026-12-08").assertExists()
        compose.onNodeWithTag("training_map_selected").assertTextEquals("Pośladki")
    }
}
