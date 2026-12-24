package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.PersonalDataGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class HomeShortcutAction(val label: String, @DrawableRes val art: Int) {
    WATER("Dodaj napój", R.drawable.fit_clay_drink), // keep the persisted WATER shortcut ID
    REPEAT_MEAL("Powtórz posiłek", R.drawable.fit_icon_meal),
    MEASUREMENT("Dodaj pomiar", R.drawable.fit_icon_measure),
    RECIPES("Przepisy", R.drawable.fit_clay_recipes),
    SCAN("Skanuj produkt", R.drawable.fit_clay_camera),
    SPORT("Trening", R.drawable.sport_clay_strength);

    companion object {
        val defaults = listOf(WATER, REPEAT_MEAL, MEASUREMENT)

        fun decode(raw: String?): List<HomeShortcutAction> {
            val selected = raw.orEmpty().split(",").mapNotNull { value ->
                entries.firstOrNull { it.name == value }
            }.distinct()
            // A future or malformed entry should never leave an empty/inoperable slot.
            return (selected + defaults).distinct().take(defaults.size)
        }

        fun replace(current: List<HomeShortcutAction>, slot: Int, action: HomeShortcutAction): List<HomeShortcutAction> {
            if (slot !in current.indices) return current
            val other = current.indexOf(action)
            if (other == slot) return current
            return current.toMutableList().apply {
                if (other >= 0) this[other] = this[slot]
                this[slot] = action
            }
        }
    }
}

/** Existing dashboard preferences travel with FITMango's backup; no database migration. */
internal class HomeShortcutPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)

    fun read(): List<HomeShortcutAction> = HomeShortcutAction.decode(prefs.all[KEY] as? String)

    val shortcuts = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == KEY) trySend(Unit)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.map { read() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun save(list: List<HomeShortcutAction>): Boolean = withContext(Dispatchers.IO) {
        if (list.size != 3 || list.distinct().size != 3) return@withContext false
        PersonalDataGate.mutex.withLock {
            val previous = prefs.all[KEY] as? String
            val saved = prefs.edit().putString(KEY, list.joinToString(",") { it.name }).commit()
            if (!saved) {
                val rollback = prefs.edit()
                if (previous == null) rollback.remove(KEY) else rollback.putString(KEY, previous)
                rollback.commit()
            }
            saved
        }
    }

    companion object {
        const val KEY = "home_shortcuts_v1"
    }
}

@Composable
internal fun HomeShortcutBar(
    onAddBeverage: (String, Int, (String) -> Unit) -> Unit,
    onRepeatMeal: () -> Unit,
    onMeasurement: () -> Unit,
    onRecipes: () -> Unit,
    onScan: () -> Unit,
    onSport: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { HomeShortcutPreferences(context) }
    val initialShortcuts = remember(prefs) { prefs.read() }
    val shortcuts by prefs.shortcuts.collectAsStateWithLifecycle(initialValue = initialShortcuts)
    val scope = rememberCoroutineScope()
    var customizing by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var drinkDialog by rememberSaveable { mutableStateOf(false) }
    var drinkError by remember { mutableStateOf<String?>(null) }

    HomeShortcutRow(shortcuts, onCustomize = {
        saveError = false
        customizing = true
    }, onShortcut = {
        when (it) {
            HomeShortcutAction.WATER -> { drinkError = null; drinkDialog = true }
            HomeShortcutAction.REPEAT_MEAL -> onRepeatMeal()
            HomeShortcutAction.MEASUREMENT -> onMeasurement()
            HomeShortcutAction.RECIPES -> onRecipes()
            HomeShortcutAction.SCAN -> onScan()
            HomeShortcutAction.SPORT -> onSport()
        }
    })
    if (customizing) HomeShortcutEditor(
        current = shortcuts, saving = saving, saveError = saveError,
        onDismiss = { customizing = false },
        onSave = { planned ->
            if (!saving) {
                saving = true
                saveError = false
                scope.launch {
                    val saved = prefs.save(planned)
                    saveError = !saved
                    if (saved) customizing = false
                    saving = false
                }
            }
        },
    )
    drinkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (drinkDialog) QuickBeverageDialog(
        onDismiss = { drinkDialog = false },
        onConfirm = { type, ml ->
            // Closing before invoking the existing save path prevents repeated confirmation taps.
            if (drinkDialog) {
                drinkDialog = false
                onAddBeverage(type, ml) { drinkError = it }
            }
        },
    )
}

@Composable
private fun QuickBeverageDialog(onDismiss: () -> Unit, onConfirm: (String, Int) -> Unit) {
    val common = HydrationBeverageTypes.take(4)
    val presets = listOf(150, 250, 500)
    var type by rememberSaveable { mutableStateOf("Woda") }
    var customType by rememberSaveable { mutableStateOf("") }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("250") }
    var customAmount by rememberSaveable { mutableStateOf(false) }
    val ml = amount.toIntOrNull()?.takeIf { it in 1..10000 }
    val name = if (type == "Inny") customType.trim() else type
    val valid = ml != null && name.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj napój") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Rodzaj napoju", style = MaterialTheme.typography.labelLarge)
                common.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { option ->
                            FilterChip(selected = type == option, onClick = { type = option },
                                label = { Text(option) }, modifier = Modifier.weight(1f))
                        }
                    }
                }
                TextButton(onClick = { showMore = !showMore },
                    modifier = Modifier.testTag("home_shortcut_drink_more")) {
                    Text(if (showMore) "Mniej napojów" else "Inne napoje +")
                }
                if (showMore) {
                    HydrationBeverageTypes.drop(common.size).chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                FilterChip(selected = type == option, onClick = { type = option; showMore = false },
                                    label = { Text(option) }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (type !in common) Text("Wybrano: $type", style = MaterialTheme.typography.bodySmall)
                if (type == "Inny") OutlinedTextField(customType, { customType = it.take(40) },
                    label = { Text("Nazwa napoju") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("home_shortcut_drink_name"))
                Text("Ilość", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { value ->
                        FilterChip(
                            selected = !customAmount && ml == value,
                            onClick = { amount = value.toString(); customAmount = false },
                            label = { Text("$value ml") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                TextButton(onClick = { customAmount = !customAmount; if (!customAmount) amount = "250" },
                    modifier = Modifier.testTag("home_shortcut_drink_custom")) {
                    Text(if (customAmount) "Wybierz gotową ilość" else "Inna ilość")
                }
                if (customAmount) OutlinedTextField(amount, { next -> if (next.length <= 5 && next.all { it.isDigit() }) amount = next },
                    label = { Text("Ilość w ml") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = ml == null,
                    supportingText = { if (ml == null) Text("Podaj 1–10000 ml.") },
                    modifier = Modifier.fillMaxWidth().testTag("home_shortcut_drink_amount"))
                Text("Zapis do nawodnienia. Kaloryczne napoje dodaj też do jadłospisu.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(enabled = valid, onClick = { ml?.let { if (name.isNotBlank()) onConfirm(name, it) } },
                modifier = Modifier.testTag("home_shortcut_water_confirm")) {
                Text(if (ml != null) "Dodaj $ml ml" else "Dodaj napój")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
internal fun HomeShortcutRow(
    shortcuts: List<HomeShortcutAction>,
    onCustomize: () -> Unit,
    onShortcut: (HomeShortcutAction) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("home_shortcuts"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Moje skróty", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onCustomize, modifier = Modifier.testTag("home_shortcuts_customize")) {
                Text("Edytuj skróty")
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            shortcuts.forEach { action ->
                Card(
                    onClick = { onShortcut(action) },
                    modifier = Modifier.weight(1f).heightIn(min = 84.dp).testTag("home_shortcut_" + action.name),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FitMangoAssetIcon(action.art, modifier = Modifier.size(34.dp))
                        Text(action.label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeShortcutEditor(
    current: List<HomeShortcutAction>,
    saving: Boolean,
    saveError: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<HomeShortcutAction>) -> Unit,
) {
    var draftRaw by rememberSaveable { mutableStateOf(current.joinToString(",") { it.name }) }
    val draft = HomeShortcutAction.decode(draftRaw)
    var editingSlot by rememberSaveable { mutableIntStateOf(-1) }

    AlertDialog(
        onDismissRequest = {
            if (!saving) {
                if (editingSlot >= 0) editingSlot = -1 else onDismiss()
            }
        },
        title = { Text(if (editingSlot < 0) "Edytuj skróty" else "Wybierz skrót nr ${editingSlot + 1}") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (editingSlot < 0) {
                    Text("Wybierz, co ma być pod ręką na Pulpicie.")
                    draft.forEachIndexed { index, action ->
                        OutlinedButton(
                            onClick = { editingSlot = index }, enabled = !saving,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("home_shortcuts_slot_$index"),
                        ) {
                            FitMangoAssetIcon(action.art, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("${index + 1}. ${action.label}")
                        }
                    }
                    if (saveError) Text("Nie udało się zapisać skrótów. Spróbuj ponownie.", color = MaterialTheme.colorScheme.error)
                } else {
                    HomeShortcutAction.entries.forEach { choice ->
                        val existingIndex = draft.indexOf(choice)
                        val suffix = if (existingIndex >= 0 && existingIndex != editingSlot) " (zamień miejsca)" else ""
                        TextButton(
                            onClick = {
                                draftRaw = HomeShortcutAction.replace(draft, editingSlot, choice)
                                    .joinToString(",") { it.name }
                                editingSlot = -1
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("home_shortcut_choice_" + choice.name),
                        ) { Text(choice.label + suffix) }
                    }
                }
            }
        },
        confirmButton = {
            if (editingSlot < 0) Button(
                onClick = { onSave(draft) }, enabled = !saving,
                modifier = Modifier.testTag("home_shortcuts_save"),
            ) { Text(if (saving) "Zapisuję…" else "Zapisz skróty") }
        },
        dismissButton = {
            TextButton(onClick = {
                if (editingSlot >= 0) editingSlot = -1 else onDismiss()
            }, enabled = !saving) { Text(if (editingSlot < 0) "Anuluj" else "Wróć") }
        },
    )
}
