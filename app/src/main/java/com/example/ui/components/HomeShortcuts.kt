package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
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
    WATER("Dodaj wodę", R.drawable.fit_clay_water),
    REPEAT_MEAL("Powtórz posiłek", R.drawable.fit_clay_meal),
    MEASUREMENT("Dodaj pomiar", R.drawable.fit_clay_measure),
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
    onAddWater: (Int) -> Unit,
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
    var waterDialog by rememberSaveable { mutableStateOf(false) }
    var waterAmount by rememberSaveable { mutableIntStateOf(250) }

    HomeShortcutRow(shortcuts, onCustomize = {
        saveError = false
        customizing = true
    }, onShortcut = {
        when (it) {
            HomeShortcutAction.WATER -> { waterAmount = 250; waterDialog = true }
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
    if (waterDialog) AlertDialog(
        onDismissRequest = { waterDialog = false },
        title = { Text("Dodaj wodę") },
        text = {
            Column(Modifier.selectableGroup().testTag("home_shortcut_water_options")) {
                for (ml in listOf(150, 250, 500)) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = ml == waterAmount, onClick = { waterAmount = ml }, role = Role.RadioButton,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = ml == waterAmount, onClick = null)
                        Text("$ml ml")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { waterDialog = false; onAddWater(waterAmount) }, modifier = Modifier.testTag("home_shortcut_water_confirm")) {
                Text("Dodaj $waterAmount ml")
            }
        },
        dismissButton = { TextButton(onClick = { waterDialog = false }) { Text("Anuluj") } },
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
