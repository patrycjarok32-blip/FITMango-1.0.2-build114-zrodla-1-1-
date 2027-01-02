package com.example

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import java.util.concurrent.TimeUnit
import org.robolectric.RuntimeEnvironment
import android.os.SystemClock
import com.example.viewmodel.PostStrengthTreadmill
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TreadmillTimerServiceTest {
    @Test fun stageChangeAlertPostsOnlyAtTheBoundaryAndClearsOnPauseAndEnd() {
        val plan = PostStrengthTreadmill.suggest(PostStrengthTreadmill.Focus.UPPER, 4).withInclineLimit(12)
        val controller = Robolectric.buildService(TreadmillTimerService::class.java).create()
        val service = controller.get()
        val manager = service.getSystemService(NotificationManager::class.java)
        val id = TreadmillTimerService.STAGE_CHANGE_ID
        val looper = shadowOf(Looper.getMainLooper())
        fun change() = shadowOf(manager).getNotification(id)
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        try {
            TreadmillTimer.toggle("stage-test", plan, SystemClock.elapsedRealtime())
            service.onStartCommand(null, 0, 1)
            assertNull(change())
            looper.idleFor(4, TimeUnit.MINUTES)
            val walk = requireNotNull(change())
            assertTrue(walk.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("Marsz"))
            assertEquals(plan.stages[1].settings, walk.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel(walk.channelId).importance)
            assertNotNull(walk.contentIntent)
            manager.cancel(id)
            looper.idleFor(1, TimeUnit.SECONDS)
            assertNull(change())

            TreadmillTimer.toggle("stage-test", plan, SystemClock.elapsedRealtime())
            looper.idleFor(1, TimeUnit.MINUTES)
            assertNull(change())
            TreadmillTimer.toggle("stage-test", plan, SystemClock.elapsedRealtime())
            service.onStartCommand(null, 0, 2)
            assertNull(change())
            looper.idleFor(12, TimeUnit.MINUTES)
            val coolDown = requireNotNull(change())
            assertTrue(coolDown.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("Schłodzenie"))
            assertEquals(plan.stages[2].settings, coolDown.extras.getCharSequence(Notification.EXTRA_TEXT))

            TreadmillTimer.end("stage-test")
            looper.idleFor(1, TimeUnit.SECONDS)
            assertNull(change())
        } finally {
            TreadmillTimer.end("stage-test")
            controller.destroy()
        }
    }

    @Test fun advanceAlertShowsNextCappedSettingsOnlyOnceThenClears() {
        val plan = PostStrengthTreadmill.suggest(PostStrengthTreadmill.Focus.UPPER, 4).withInclineLimit(2)
        val controller = Robolectric.buildService(TreadmillTimerService::class.java).create()
        val service = controller.get()
        val manager = service.getSystemService(NotificationManager::class.java)
        val advance = TreadmillTimerService.STAGE_ADVANCE_ID
        val looper = shadowOf(Looper.getMainLooper())
        fun warning() = shadowOf(manager).getNotification(advance)
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        try {
            TreadmillTimer.toggle("advance-test", plan, SystemClock.elapsedRealtime())
            service.onStartCommand(null, 0, 1)
            looper.idleFor(234, TimeUnit.SECONDS)
            assertNull(warning())
            looper.idleFor(2, TimeUnit.SECONDS)
            val alert = requireNotNull(warning())
            assertEquals(plan.stages[1].settings, alert.extras.getCharSequence(Notification.EXTRA_TEXT))
            manager.cancel(advance)
            looper.idleFor(1, TimeUnit.SECONDS)
            assertNull(warning())
            looper.idleFor(3, TimeUnit.SECONDS)
            assertNull(warning())
            TreadmillTimer.end("advance-test")
            looper.idleFor(1, TimeUnit.SECONDS)
            assertNull(warning())
        } finally {
            TreadmillTimer.end("advance-test")
            controller.destroy()
        }
    }

    @Test fun ongoingNotificationShowsStageThenPauseAndIsRemovedOnEnd() {
        val plan = PostStrengthTreadmill.suggest(PostStrengthTreadmill.Focus.LOWER_OR_FULL, 8)
        val controller = Robolectric.buildService(TreadmillTimerService::class.java).create()
        val service = controller.get()
        val shadow = shadowOf(service)
        try {
            TreadmillTimer.toggle("notification-test", plan, SystemClock.elapsedRealtime())
            service.onStartCommand(null, 0, 1)
            val running = requireNotNull(shadow.lastForegroundNotification)
            assertEquals("Bieżnia • Rozgrzewka", running.extras.getCharSequence(Notification.EXTRA_TITLE))
            assertTrue(running.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertNotNull(running.contentIntent)

            TreadmillTimer.toggle("notification-test", plan, SystemClock.elapsedRealtime())
            service.onStartCommand(null, 0, 2)
            val paused = requireNotNull(shadow.lastForegroundNotification)
            assertEquals("Bieżnia • pauza", paused.extras.getCharSequence(Notification.EXTRA_TITLE))
            assertFalse(paused.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))

            TreadmillTimer.end("notification-test")
            service.onStartCommand(null, 0, 3)
            assertTrue(shadow.isForegroundStopped)
        } finally {
            TreadmillTimer.end("notification-test")
            controller.destroy()
        }
    }
    @Test fun timerKeepsTheActualStartedPlanDuringPauseAndResume() {
        val t = PostStrengthTreadmill
        val high = t.suggestGuided(PostStrengthTreadmill.Focus.UPPER, 3).withInclineLimit(3)
        val caution = t.suggestGuided(PostStrengthTreadmill.Focus.UPPER, 9)
        try {
            TreadmillTimer.end("incline-plan")
            TreadmillTimer.toggle("incline-plan", high, 1_000L)
            TreadmillTimer.toggle("incline-plan", caution, 241_000L)
            val paused = requireNotNull(TreadmillTimer.session)
            assertFalse(paused.running)
            assertEquals(high, paused.plan)
            TreadmillTimer.toggle("incline-plan", caution, 500_000L)
            val running = requireNotNull(TreadmillTimer.session)
            assertTrue(running.running)
            assertEquals(high, running.plan)
            assertEquals("2%", running.plan.stageAt(running.elapsed(500_000L))?.incline)
        } finally {
            TreadmillTimer.end("incline-plan")
        }
    }


    @Test fun importedThirtyMinuteTimerDoesNotEndAtLegacyTwentyMinuteLimit() {
        val plan = PostStrengthTreadmill.Plan(PostStrengthTreadmill.Variant.EASY, listOf(
            PostStrengthTreadmill.Stage("First", 5, "Manual", "3", "0%"),
            PostStrengthTreadmill.Stage("Middle", 20, "Manual", "4", "3%"),
            PostStrengthTreadmill.Stage("Last", 5, "Manual", "3", "0%")
        ))
        try {
            TreadmillTimer.toggle("imported-test", plan, 0L)
            TreadmillTimer.finishIfElapsed(1_200_000L)
            assertTrue(requireNotNull(TreadmillTimer.session).running)
            assertEquals(1_500_000L, requireNotNull(TreadmillTimer.session).elapsed(1_500_000L))
            TreadmillTimer.finishIfElapsed(1_800_000L)
            assertFalse(requireNotNull(TreadmillTimer.session).running)
            assertEquals(1_800_000L, requireNotNull(TreadmillTimer.session).elapsed(2_000_000L))
        } finally { TreadmillTimer.end("imported-test") }
    }

}
