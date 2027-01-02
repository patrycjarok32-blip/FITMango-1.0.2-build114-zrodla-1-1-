package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.ImportedTreadmillTimer
import com.example.ui.screens.SportsScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class InstagramTreadmillUiTest {
    @get:Rule val compose = createComposeRule()
    private val text = "30-MINUTOWY TRENING\nMinuty 1–5 | Nachylenie: 0–3% | Prędkość: 3,5–4 km/h\n" +
        "Minuty 6–25 | Nachylenie: 8–10% | Prędkość: 4–4,5 km/h\n" +
        "Minuty 26–30 | Nachylenie: 0–3% | Prędkość: 3–3,5 km/h"

    private fun awaitState(test: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (!test() && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(test())
    }

    @Test fun realPlanScreenImportsCaptionOnlyAfterPreviewAndSavesAlongsideExistingPlan() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        val store = ViewModelStore()
        val provider = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))
        val diet = provider[DietaViewModel::class.java]
        val today = LocalDate.parse(diet.currentDate.value)
        val original = SportPlan(today.toString(), "PULL", false,
            listOf(PlannedExercise("Wiosłowanie", 3, 10)), sessionId = "pull")
        SportsSupport.write(app, SportsData(plans = listOf(original)))
        val sports = provider[SportsViewModel::class.java]
        try {
            compose.setContent { MojaDietaAiTheme { SportsScreen(diet, {}, sports) } }
            awaitState { sports.data.value.plans.contains(original) }
            compose.onNodeWithTag("sport_training_tab").performClick()
            compose.onNodeWithTag("sport_sections_list").performScrollToKey("instagram_treadmill_import")
            compose.onNodeWithTag("instagram_treadmill_expand").performClick()
            compose.onNodeWithTag("instagram_treadmill_text").performScrollTo().performTextInput(text)
            compose.onNodeWithTag("instagram_treadmill_save").assertDoesNotExist()
            compose.onNodeWithTag("instagram_treadmill_preview").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_treadmill_stage_26").assertExists()
            compose.onNodeWithTag("instagram_treadmill_save").assertIsNotEnabled()
            compose.onNodeWithTag("instagram_workout_one_source").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_treadmill_save").performScrollTo().assertIsEnabled().performClick()
            awaitState { sports.data.value.plans.size == 2 && !sports.busy.value }
            val saved = SportsSupport.read(app)
            assertTrue(original in saved.plans)
            val imported = saved.plans.single { it.sessionId != original.sessionId }
            assertEquals("Cardio", imported.category)
            assertEquals(today.toString(), imported.date)
            assertEquals(30, imported.targetMinutes)
            assertEquals(3, InstagramTreadmillImport.fromPlan(imported)?.stages?.size)
            assertEquals(imported.description, saved.reelLibrary.single().description)
            assertTrue(saved.history.isEmpty())
            assertTrue(saved.sets.isEmpty())
            // A second reel, different format and source, appends a new session
            // rather than reusing the previous scheme or overwriting PULL.
            compose.onNodeWithTag("sport_sections_list").performScrollToKey("instagram_treadmill_import")
            compose.onNodeWithTag("instagram_treadmill_expand").performClick()
            compose.onNodeWithTag("instagram_workout_kind_STRENGTH").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_treadmill_link").performScrollTo()
                .performTextInput("https://www.instagram.com/reel/another/")
            compose.onNodeWithTag("instagram_treadmill_text").performScrollTo().performTextInput("Przysiady – 3×12")
            compose.onNodeWithTag("instagram_treadmill_preview").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_strength_row_0").assertExists()
            compose.onNodeWithTag("instagram_strength_rest").performScrollTo().performTextInput("60")
            compose.onNodeWithTag("instagram_workout_one_source").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_treadmill_save").performScrollTo().assertIsEnabled().performClick()
            awaitState { sports.data.value.plans.size == 3 && !sports.busy.value }
            val all = SportsSupport.read(app)
            assertEquals(3, all.plans.map { it.sessionId }.distinct().size)
            assertTrue(original in all.plans)
            assertTrue(imported in all.plans)
            val strength = all.plans.single { it.sessionId != original.sessionId && it.sessionId != imported.sessionId }
            assertEquals(listOf(PlannedExercise("Przysiady", 3, 12, 60)), strength.exercises)
            assertEquals(today.toString(), strength.date)
            assertTrue(strength.description.contains("/another/"))
            assertTrue(all.history.isEmpty())
            assertTrue(all.sets.isEmpty())
            assertEquals(2, all.reelLibrary.size)
            // A third reel can be saved for later without scheduling any calendar activity.
            compose.onNodeWithTag("sport_sections_list").performScrollToKey("instagram_treadmill_import")
            compose.onNodeWithTag("instagram_treadmill_expand").performClick()
            compose.onNodeWithTag("instagram_workout_kind_MOBILITY").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_treadmill_text").performScrollTo().performTextInput("Rozciąganie — 2 min")
            compose.onNodeWithTag("instagram_treadmill_preview").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_workout_one_source").performScrollTo().performClick()
            compose.onNodeWithTag("instagram_workout_save_library").performScrollTo().assertIsEnabled().performClick()
            awaitState { sports.data.value.reelLibrary.size == 3 && !sports.busy.value }
            assertEquals(all.plans, SportsSupport.read(app).plans)
            compose.onNodeWithTag("sport_sections_list").performScrollToKey("reel_workout_library")
            compose.onNodeWithTag("reel_library_open").performClick()
            compose.onNodeWithText("Moje treningi z rolek").assertExists()
            compose.onNodeWithTag("reel_library_close").performScrollTo().performClick()
            compose.onNodeWithText("Moje treningi z rolek").assertDoesNotExist()
        } finally { compose.runOnIdle { store.clear() } }
    }

    @Test fun selectedSchemeDisplaysCappedGuidanceBeforeExplicitStart() {
        val scheme = requireNotNull(InstagramTreadmillImport.scheme(InstagramTreadmillImport.parse(text), 30, ""))
        val plan = SportPlan("2027-01-01", "Bieżnia", false, category = "Cardio",
            description = scheme.description, targetMinutes = 30, sessionId = "scheme")
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) { ImportedTreadmillTimer(plan) }
        } }
        compose.onNodeWithText("Pokaż licznik i limity").performClick()
        compose.onNodeWithText("Maksymalne nachylenie: 3%").assertExists()
        compose.onNodeWithText("Minuty 6–25 · 20 min · 4 km/h · 3%").assertExists()
        compose.onNodeWithText("Rozpocznij marsz").performScrollTo().assertIsEnabled()
        assertNull(TreadmillTimer.session)
    }

    @Test fun importedWalkFullscreenUsesTheSamePausedTimerAndReturnsWithoutEnding() {
        val scheme = requireNotNull(InstagramTreadmillImport.scheme(InstagramTreadmillImport.parse(text), 30, ""))
        val plan = SportPlan("2027-01-01", "Bieżnia", false, category = "Cardio",
            description = scheme.description, targetMinutes = 30, sessionId = "fullscreen-test")
        val id = "reel-scheme:fullscreen-test"
        val now = android.os.SystemClock.elapsedRealtime()
        TreadmillTimer.toggle(id, scheme.timerPlan(3, 4.5), now)
        TreadmillTimer.toggle(id, scheme.timerPlan(3, 4.5), now + 310_000L)
        try {
            compose.setContent { MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { ImportedTreadmillTimer(plan) }
            } }
            compose.onNodeWithTag("treadmill_now_incline").assertTextEquals("3%")
            compose.onNodeWithTag("treadmill_fullscreen").performScrollTo().performClick()
            compose.onNodeWithTag("treadmill_exit_fullscreen").assertExists().performClick()
            compose.onNodeWithTag("treadmill_now_incline").assertTextEquals("3%")
            compose.runOnIdle {
                assertEquals(id, TreadmillTimer.session?.workoutId)
                assertEquals(310_000L, TreadmillTimer.session?.accumulated)
                assertFalse(requireNotNull(TreadmillTimer.session).running)
            }
        } finally { compose.runOnIdle { TreadmillTimer.end(id) } }
    }

    @Test fun linkOnlyFetchesCaptionAndRequiresReviewBeforeSave() {
        var requested: String? = null
        var saved: InstagramWorkoutImport.Draft? = null
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                com.example.ui.components.InstagramTreadmillImportCard(LocalDate.parse("2027-01-01"), false,
                    fetchCaption = { requested = it; text }) { draft, completed ->
                    saved = draft
                    completed()
                }
            }
        } }
        compose.onNodeWithTag("instagram_treadmill_expand").performClick()
        compose.onNodeWithTag("instagram_treadmill_preview").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("instagram_treadmill_link").performScrollTo()
            .performTextInput("https://www.instagram.com/reel/DfFaCmztDFu/?hvrq=MXR5MnFxNGk0eGdrdQ==")
        compose.onNodeWithTag("instagram_treadmill_preview").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("instagram_treadmill_stage_26").assertExists()
        compose.runOnIdle {
            assertEquals("https://www.instagram.com/reel/DfFaCmztDFu/", requested)
            assertNull(saved)
        }
        compose.onNodeWithTag("instagram_treadmill_save").assertIsNotEnabled()
        compose.onNodeWithTag("instagram_workout_one_source").performScrollTo().performClick()
        compose.onNodeWithTag("instagram_treadmill_save").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(30, saved?.minutes)
            assertTrue(saved?.description.orEmpty().contains("/DfFaCmztDFu/"))
        }
    }

    @Test fun unavailableLinkOffersReaderAndNeverCreatesDraft() {
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                com.example.ui.components.InstagramTreadmillImportCard(LocalDate.parse("2027-01-01"), false,
                    fetchCaption = { null }) { _, _ -> error("Nothing to save") }
            }
        } }
        compose.onNodeWithTag("instagram_treadmill_expand").performClick()
        compose.onNodeWithTag("instagram_treadmill_link").performScrollTo()
            .performTextInput("https://www.instagram.com/reel/private/")
        compose.onNodeWithTag("instagram_treadmill_preview").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("instagram_treadmill_reader").assertExists()
        compose.onNodeWithTag("instagram_treadmill_save").assertDoesNotExist()
        compose.onNodeWithTag("instagram_treadmill_screenshots").assertIsEnabled()
    }

    @Test fun sharedLocalClipReadsExplicitFramesAndSavesOnlyAfterReview() {
        val uri = android.net.Uri.parse("content://test/video/7")
        val share = DietaViewModel.WorkoutShare("share-1", "https://www.instagram.com/reel/clip/", uri)
        var consumed: String? = null
        var read: android.net.Uri? = null
        var saved: InstagramWorkoutImport.Draft? = null
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                com.example.ui.components.InstagramTreadmillImportCard(LocalDate.parse("2027-01-02"), false,
                    incomingShare = share, onConsumeShare = { consumed = it },
                    readClip = { _, incoming, kind, progress ->
                        assertEquals(InstagramWorkoutImport.Kind.TREADMILL, kind)
                        read = incoming
                        progress(2, 2)
                        text
                    }) { draft, complete -> saved = draft; complete() }
            }
        } }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("share-1", consumed); assertNull(read); assertNull(saved) }
        compose.onNodeWithTag("instagram_workout_video_read").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("instagram_treadmill_stage_26").assertExists()
        compose.runOnIdle { assertEquals(uri, read); assertNull(saved) }
        compose.onNodeWithTag("instagram_treadmill_save").assertIsNotEnabled()
        compose.onNodeWithTag("instagram_workout_one_source").performScrollTo().performClick()
        compose.onNodeWithTag("instagram_treadmill_save").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(30, saved?.minutes)
            assertTrue(saved?.description.orEmpty().contains("/clip/"))
        }
    }

    @Test fun instagramShareCanRouteToRecipeOrTrainingAndNeverSavesAutomatically() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[DietaViewModel::class.java]
        try {
            val link = "https://www.instagram.com/reel/shared/?test=1"
            vm.handleIncomingShareText(link)
            assertEquals(link, vm.incomingInstagramShare.value)
            assertNull(vm.pendingSharedRecipeText.value)
            vm.resolveInstagramShare(false)
            assertEquals(link, vm.pendingSharedRecipeText.value)
            vm.consumePendingSharedRecipeText()
            vm.handleIncomingShareText(link)
            vm.resolveInstagramShare(true)
            val share = vm.pendingWorkoutShare.value!!
            assertEquals("https://www.instagram.com/reel/shared/", share.link)
            assertNull(share.video)
            vm.consumeWorkoutShare(share.id)
            assertNull(vm.pendingWorkoutShare.value)
            vm.handleSharedWorkoutVideo(android.net.Uri.parse("https://example.test/video.mp4"), null)
            assertNull(vm.pendingWorkoutShare.value)
        } finally { store.clear() }
    }
}
