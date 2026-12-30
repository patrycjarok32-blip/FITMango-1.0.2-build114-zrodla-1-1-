package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.BodyMeasurementEntity
import com.example.data.BodyPhotoEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.BodyPhotoAngle
import com.example.viewmodel.BodyPhotoProgressSupport
import com.example.viewmodel.ScaleMeasurement
import com.example.viewmodel.photo
import java.util.Locale

@Composable
internal fun BodyPhotoSameDateDetails(row: BodyPhotoEntity, measurements: List<BodyMeasurementEntity>,
    logs: List<WeightLogEntity>, scale: List<ScaleMeasurement>) {
    val details = remember(row.date, measurements, logs, scale) {
        BodyPhotoProgressSupport.sameDay(row.date, measurements, logs, scale)
    }
    fun number(value: Float) = String.format(Locale.forLanguageTag("pl-PL"), "%.1f", value)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.testTag("body_photo_metrics_" + row.id)) {
        Text("Pomiary z daty zdjęć", style = MaterialTheme.typography.labelMedium)
        Text(details.weight?.let { "Waga: ${number(it)} kg • ${details.weightSource}" +
                if (details.separateWeightRecord) " (oddzielny zapis)" else "" } ?: "Waga: brak zapisu tego dnia",
            style = MaterialTheme.typography.labelSmall)
        Text(if (details.circumferences.isEmpty()) "Obwody: brak zapisu tego dnia"
            else details.circumferences.joinToString(" • ") { "${it.first}: ${number(it.second)} cm" } +
                " • ${details.circumferenceSource}" +
                if (details.circumferences.size < 5) " • Pozostałe: brak danych" else "",
            style = MaterialTheme.typography.labelSmall)
        if (details.sameDayMeasurementCount > 1) Text("Pokazano najnowszy z ${details.sameDayMeasurementCount} pomiarów tego dnia.",
            style = MaterialTheme.typography.labelSmall)
        if (BodyPhotoProgressSupport.day(row.date) == null) Text("Data zdjęcia nie została rozpoznana.",
            style = MaterialTheme.typography.labelSmall)
    }
}

/** Comparison is explicitly local. Fit both images without distortion; adjustment and face
 * covering affect this view only, never saved files or a subsequent (separate) AI action. */
@Composable
internal fun BodyPhotoComparison(pair: List<BodyPhotoEntity>, onPreview: (String, String) -> Unit) {
    if (pair.size != 2) return
    val left = pair[0]; val right = pair[1]
    var angleName by rememberSaveable(left.id, right.id) { mutableStateOf(BodyPhotoProgressSupport.defaultAngle(pair).name) }
    val angle = BodyPhotoAngle.valueOf(angleName)
    val a = left.photo(angle); val b = right.photo(angle)
    var sliderMode by rememberSaveable(left.id, right.id) { mutableStateOf(false) }
    var guides by rememberSaveable(left.id, right.id) { mutableStateOf(false) }
    var mask by rememberSaveable(left.id, right.id) { mutableStateOf(false) }
    var cover by rememberSaveable(left.id, right.id) { mutableFloatStateOf(.20f) }
    var alignmentOpen by rememberSaveable(left.id, right.id) { mutableStateOf(false) }
    var zoom by rememberSaveable(left.id, right.id, angleName) { mutableFloatStateOf(1f) }
    var dx by rememberSaveable(left.id, right.id, angleName) { mutableFloatStateOf(0f) }
    var dy by rememberSaveable(left.id, right.id, angleName) { mutableFloatStateOf(0f) }
    var split by rememberSaveable(left.id, right.id, angleName) { mutableFloatStateOf(.5f) }

    Text("Porównanie lokalne, bez wysyłania zdjęć. Wybierz ten sam widok.", style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BodyPhotoAngle.entries.forEach { option ->
            FilterChip(selected = angle == option, onClick = { angleName = option.name },
                label = { Text(option.label) }, modifier = Modifier.weight(1f).testTag("body_compare_angle_${option.name}"))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(!sliderMode, { sliderMode = false }, label = { Text("Obok siebie") },
            modifier = Modifier.weight(1f).testTag("body_compare_side_by_side"))
        FilterChip(sliderMode, { sliderMode = true }, enabled = a.isNotBlank() && b.isNotBlank(),
            label = { Text("Suwak przed/po") }, modifier = Modifier.weight(1f).testTag("body_compare_slider_mode"))
    }
    val showSlider = sliderMode && a.isNotBlank() && b.isNotBlank()
    if (sliderMode && !showSlider) Text("Brak zdjęcia z obu dat dla tego widoku; pokazuję dostępne zdjęcia obok siebie.",
        style = MaterialTheme.typography.bodySmall)

    val dateA = BodyPhotoProgressSupport.displayDate(left.date)
    val dateB = BodyPhotoProgressSupport.displayDate(right.date)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(dateA, style = MaterialTheme.typography.titleSmall)
        Text(dateB, style = MaterialTheme.typography.titleSmall)
    }
    if (showSlider) {
        Box(Modifier.fillMaxWidth().aspectRatio(.75f).background(MaterialTheme.colorScheme.surfaceVariant)
            .clipToBounds().testTag("body_compare_overlay")) {
            ComparisonImage(a, "${angle.label} • $dateA", Modifier.fillMaxSize())
            ComparisonImage(b, "${angle.label} • $dateB",
                Modifier.fillMaxSize().drawWithContent { clipRect(left = size.width * split) { this@drawWithContent.drawContent() } },
                zoom = zoom, dx = dx, dy = dy)
            ComparisonGuides(Modifier.matchParentSize(), guides, mask, cover, split)
        }
        Slider(value = split, onValueChange = { split = it }, modifier = Modifier.fillMaxWidth().testTag("body_compare_slider"))
        Text("Przeciągnij suwak, aby odsłonić jedno lub drugie zdjęcie.", style = MaterialTheme.typography.bodySmall)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).aspectRatio(.75f).clipToBounds().testTag("body_compare_left")) {
                ComparisonImage(a, "${angle.label} • $dateA", Modifier.fillMaxSize(),
                    onOpen = if (a.isBlank() || mask) null else ({ onPreview(a, "${angle.label} • $dateA") }))
                ComparisonGuides(Modifier.matchParentSize(), guides, mask, cover)
            }
            Box(Modifier.weight(1f).aspectRatio(.75f).clipToBounds().testTag("body_compare_right")) {
                ComparisonImage(b, "${angle.label} • $dateB", Modifier.fillMaxSize(), zoom, dx, dy,
                    if (b.isBlank() || mask) null else ({ onPreview(b, "${angle.label} • $dateB") }))
                ComparisonGuides(Modifier.matchParentSize(), guides, mask, cover)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(guides, { guides = !guides }, label = { Text("Siatka") },
            modifier = Modifier.weight(1f).testTag("body_compare_guides"))
        FilterChip(mask, { mask = !mask }, label = { Text("Maskuj górę") },
            modifier = Modifier.weight(1f).testTag("body_compare_mask"))
    }
    if (mask) {
        Text("Maska podglądu (nie wykrywa twarzy). Dostosuj wysokość. Nie zmienia zapisanych zdjęć.",
            style = MaterialTheme.typography.labelSmall)
        Slider(cover, { cover = it }, valueRange = 0.1f..0.45f, modifier = Modifier.fillMaxWidth().testTag("body_compare_mask_height"))
    }
    OutlinedButton(onClick = { alignmentOpen = !alignmentOpen }, modifier = Modifier.fillMaxWidth()
        .testTag("body_compare_align")) { Text(if (alignmentOpen) "Zwiń dopasowanie" else "Dopasuj kadr ręcznie") }
    if (alignmentOpen) {
        Text("Dopasowanie prawego zdjęcia tylko w tym podglądzie.", style = MaterialTheme.typography.bodySmall)
        Text("Powiększenie", style = MaterialTheme.typography.labelSmall)
        Slider(zoom, { zoom = it }, valueRange = 1f..1.4f, modifier = Modifier.testTag("body_compare_zoom"))
        Text("Przesunięcie w poziomie", style = MaterialTheme.typography.labelSmall)
        Slider(dx, { dx = it }, valueRange = -0.2f..0.2f, modifier = Modifier.testTag("body_compare_x"))
        Text("Przesunięcie w pionie", style = MaterialTheme.typography.labelSmall)
        Slider(dy, { dy = it }, valueRange = -.2f.. .2f, modifier = Modifier.testTag("body_compare_y"))
        TextButton(onClick = { zoom = 1f; dx = 0f; dy = 0f }) { Text("Resetuj dopasowanie") }
    }
    Text("Różnice oświetlenia, ułożenia ciała i odległości wpływają na wygląd. Nie są to pomiary tkanki tłuszczowej.",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ComparisonImage(uri: String, label: String, modifier: Modifier, zoom: Float = 1f,
    dx: Float = 0f, dy: Float = 0f, onOpen: (() -> Unit)? = null) {
    var failed by remember(uri) { mutableStateOf(false) }
    var loading by remember(uri) { mutableStateOf(uri.isNotBlank()) }
    val click = if (onOpen != null) Modifier.clickable(enabled = !failed && !loading) { onOpen() } else Modifier
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant).then(click).clipToBounds(),
        contentAlignment = Alignment.Center) {
        if (uri.isNotBlank()) AsyncImage(model = uri, contentDescription = label,
            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom; scaleY = zoom; translationX = size.width * dx; translationY = size.height * dy
            }, onSuccess = { failed = false; loading = false }, onError = { failed = true; loading = false })
        if (uri.isBlank() || failed) Text(if (failed) "Zdjęcie niedostępne" else "Brak zdjęcia",
            Modifier.padding(6.dp), style = MaterialTheme.typography.labelSmall)
        if (loading) CircularProgressIndicator(Modifier.size(24.dp))
    }
}

@Composable
private fun ComparisonGuides(modifier: Modifier, showGrid: Boolean, mask: Boolean, cover: Float, split: Float? = null) {
    Canvas(modifier) {
        if (mask) drawRect(Color.Black, size = androidx.compose.ui.geometry.Size(size.width, size.height * cover))
        if (showGrid) {
            listOf(1f / 3, 2f / 3).forEach { f ->
                drawLine(Color.Black.copy(alpha = .6f), Offset(size.width * f, 0f), Offset(size.width * f, size.height), 3.dp.toPx())
                drawLine(Color.White.copy(alpha = .85f), Offset(size.width * f, 0f), Offset(size.width * f, size.height), 1.dp.toPx())
                drawLine(Color.Black.copy(alpha = .6f), Offset(0f, size.height * f), Offset(size.width, size.height * f), 3.dp.toPx())
                drawLine(Color.White.copy(alpha = .85f), Offset(0f, size.height * f), Offset(size.width, size.height * f), 1.dp.toPx())
            }
        }
        if (split != null) drawLine(Color.White, Offset(size.width * split, 0f), Offset(size.width * split, size.height), 2.dp.toPx())
    }
}
