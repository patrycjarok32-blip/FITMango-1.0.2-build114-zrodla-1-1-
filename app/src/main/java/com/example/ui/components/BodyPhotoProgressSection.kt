package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.DarkBackground
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.ScaleMeasurement
import com.example.viewmodel.ScaleMeasurementsSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Both entry points deliberately use the same Room flows and private photo store. */
@Composable
internal fun BodyPhotosWithData(viewModel: DietaViewModel, newFirst: Boolean = false) {
    val photos by viewModel.bodyPhotos.collectAsStateWithLifecycle()
    val weights by viewModel.weightLogs.collectAsStateWithLifecycle()
    val measurements by viewModel.bodyMeasurements.collectAsStateWithLifecycle()
    val revision by viewModel.usability.revision.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext
    val scaleMeasurements by produceState<List<ScaleMeasurement>>(emptyList(), context, revision) {
        value = withContext(Dispatchers.IO) { runCatching { ScaleMeasurementsSupport.read(context) }.getOrDefault(emptyList()) }
    }
    BodyPhotosCard(photos,
        onSave = { front, side, back, date, done -> viewModel.addBodyPhoto(front, side, back, date, done) },
        onReplace = { id, angle, uri, done -> viewModel.replaceBodyPhoto(id, angle, uri, done) },
        onDelete = { id, done -> viewModel.deleteBodyPhoto(id, done) },
        onSecureLegacy = { viewModel.secureLegacyBodyPhotos() },
        newFirst = newFirst, measurements = measurements, weightLogs = weights,
        scaleMeasurements = scaleMeasurements)
}

@Composable
internal fun BodyPhotoProgressScreen(viewModel: DietaViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    LazyColumn(Modifier.fillMaxSize().background(DarkBackground).padding(horizontal = 16.dp)
        .testTag("body_progress_screen"), contentPadding = PaddingValues(top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Sylwetka", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack, modifier = Modifier.testTag("body_progress_back")) { Text("← Postępy") }
            }
            Text("Zdjęcia i pomiary z tych samych dat. Przy podobnym świetle, odległości i pozycji łatwiej je porównać.",
                style = MaterialTheme.typography.bodySmall)
        }
        item {
            BodyPhotosWithData(viewModel, newFirst = true)
        }
        item {
            Text("Zwykłe porównanie odbywa się lokalnie. Kopie zdjęć i lokalne archiwa FITMango są wyłączone z automatycznej kopii Androida. Aby przenieść zdjęcia, wybierz szyfrowaną hasłem kopię w Profilu → Kopia zapasowa.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
