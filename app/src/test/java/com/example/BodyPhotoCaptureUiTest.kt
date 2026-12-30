package com.example

import android.Manifest
import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.BodyPhotoCaptureDialog
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.BodyPhotoAngle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BodyPhotoCaptureUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun deniedPermissionKeepsGalleryRouteAvailableAndCannotStartCapture() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        var captured = false
        compose.setContent { MojaDietaAiTheme {
            var open by remember { mutableStateOf(true) }
            if (open) BodyPhotoCaptureDialog(BodyPhotoAngle.SIDE, onCaptured = { captured = true },
                onDismiss = { open = false })
        } }
        compose.onNodeWithTag("body_capture_dialog").assertExists()
        compose.onNodeWithText("Aparat • Bok").assertExists()
        compose.onNodeWithTag("body_capture_permission").assertExists()
        compose.onNodeWithTag("body_capture_shutter").assertDoesNotExist()
        compose.onNodeWithTag("body_capture_close").performClick()
        compose.onNodeWithTag("body_capture_dialog").assertDoesNotExist()
        compose.runOnIdle { assertFalse(captured) }
    }
}
