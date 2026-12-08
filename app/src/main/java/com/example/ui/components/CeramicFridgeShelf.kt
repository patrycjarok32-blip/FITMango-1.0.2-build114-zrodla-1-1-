package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R

internal const val FRIDGE_CONTENTS_KEY = "fridge_contents_v1"

/** Use the existing app-private preferences so the pantry travels with FITMango settings backups. */
@Composable
fun rememberFridgeContents(): MutableState<String> {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE) }
    val state = remember(prefs) { mutableStateOf(prefs.getString(FRIDGE_CONTENTS_KEY, "").orEmpty()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == FRIDGE_CONTENTS_KEY) state.value = prefs.getString(FRIDGE_CONTENTS_KEY, "").orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return remember(prefs, state) {
        object : MutableState<String> {
            override var value: String
                get() = state.value
                set(value) {
                    if (state.value == value) return
                    state.value = value
                    prefs.edit().putString(FRIDGE_CONTENTS_KEY, value).apply()
                }
            override fun component1(): String = value
            override fun component2(): (String) -> Unit = { value = it }
        }
    }
}

@Composable
internal fun CeramicFridgeShelf(
    products: List<String>,
    selected: Set<String>?,
    isOpen: Boolean,
    onDoorClick: () -> Unit,
    onToggleProduct: (String) -> Unit,
    onUseAll: () -> Unit,
) {
    val reduceMotion = LocalReducedMangoMotion.current
    val hinge by animateFloatAsState(
        targetValue = if (isOpen) -124f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 330),
        label = "ceramic_fridge_hinge",
    )
    val shell = RoundedCornerShape(22.dp)
    val cream = Color(0xFFFFECCD)
    val ink = Color(0xFF382C22)
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().testTag("fridge_ceramic"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDoorClick, modifier = Modifier.testTag("fridge_door")) {
                Text(if (isOpen) "Zamknij lodówkę" else "Otwórz lodówkę")
            }
            if (selected != null && products.isNotEmpty()) {
                TextButton(onClick = onUseAll, modifier = Modifier.testTag("fridge_use_all")) { Text("Użyj wszystkich") }
            }
        }
        Box(
            Modifier.fillMaxWidth().shadow(5.dp, shell).clip(shell)
                .background(Brush.verticalGradient(listOf(Color(0xFF795F56), Color(0xFFB89880))))
                .border(1.dp, Color(0xFFD9BA9E), shell).padding(8.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFFFDDBB), cream))).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Ceramiczna lodówka", style = MaterialTheme.typography.titleSmall,
                    color = ink, fontWeight = FontWeight.Bold)
                if (isOpen) {
                    Text(
                        text = if (products.isEmpty()) "Na półkach nic nie ma. Wpisz swoje produkty poniżej."
                        else "Stuknij produkty, których chcesz użyć.",
                        color = ink,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    products.chunked(2).forEachIndexed { rowIndex, row ->
                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEachIndexed { columnIndex, product ->
                                    val picked = selected?.contains(product) == true
                                    Row(
                                        Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                                            .background(if (picked) Color(0xFFCCE1BD) else Color(0xFFFFF7E8))
                                            .border(1.dp, if (picked) Color(0xFF517151) else Color(0xFFCAAB88), shape)
                                            .toggleable(value = picked, role = Role.Checkbox, onValueChange = { onToggleProduct(product) })
                                            .testTag("fridge_product_${rowIndex * 2 + columnIndex}").padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        FitMangoAssetIcon(
                                            if (picked) R.drawable.fit_clay_check else R.drawable.fit_clay_vegetable,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(product, color = ink, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (row.size < 2) Spacer(Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(2.dp))
                            Box(
                                Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                                    .background(Brush.verticalGradient(listOf(Color(0xFFFFF5DC), Color(0xFFAA7757)))),
                            )
                        }
                    }
                } else Spacer(Modifier.height(58.dp))
            }
            if (hinge > -88f) {
                Box(
                    Modifier.matchParentSize().graphicsLayer {
                        rotationY = hinge
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        cameraDistance = 12f * density
                    }.shadow(5.dp, shell).clip(shell)
                        .then(if (!isOpen) Modifier.clickable(role = Role.Button, onClickLabel = "Otwórz lodówkę", onClick = onDoorClick) else Modifier)
                        .background(
                        Brush.linearGradient(listOf(Color(0xFFFFECCC), Color(0xFFEFB98E), Color(0xFFC78F75))),
                    ).border(1.dp, Color(0xFFF5D6B5), shell).padding(12.dp),
                ) {
                    if (!isOpen) Row(
                        Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FitMangoAssetIcon(R.drawable.fit_clay_vegetable, modifier = Modifier.size(35.dp))
                        Text("Moje produkty", modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.Bold, color = ink)
                        Box(Modifier.width(8.dp).height(40.dp).shadow(3.dp, shape)
                            .clip(shape).background(Brush.horizontalGradient(listOf(cream, Color(0xFF986D56)))))
                    }
                }
            }
        }
    }
}
