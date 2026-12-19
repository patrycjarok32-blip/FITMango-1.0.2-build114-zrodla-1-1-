package com.example

import android.app.Application
import android.app.Notification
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
}
