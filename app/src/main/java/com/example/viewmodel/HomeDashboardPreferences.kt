package com.example.viewmodel

import android.content.Context
import android.content.SharedPreferences
import com.example.data.PersonalDataGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class HomeDashboardOption(val default: Boolean) {
    CLASSIC(false),
    MACROS(true),
    MACRO_DETAILS(false),
    WATER(true),
    ACTIVITY(true),
    NEXT_MEAL(true),
    AI(true),
    GOAL_REVIEW(true),
    PROGRESS(false),
    MASCOT(true),
    CREATINE(false),
    DAY_COLORS(false);

    val key: String get() = "home3_layout_v1_" + name.lowercase(java.util.Locale.ROOT)
}

internal data class HomeDashboardLayout(
    private val values: Map<HomeDashboardOption, Boolean> = emptyMap(),
) {
    operator fun get(option: HomeDashboardOption): Boolean = values[option] ?: option.default
}

/** Same preference file as the old dashboard so existing FITMango backup/restore covers the new keys. */
internal class HomeDashboardPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)

    private val legacy = context.applicationContext.getSharedPreferences("FITMangoPremium", Context.MODE_PRIVATE)

    private fun legacyDayColors() = legacy.all["automaticDayPhase"] as? Boolean

    suspend fun migrateLegacyDayColors() = withContext(Dispatchers.IO) {
        PersonalDataGate.mutex.withLock {
            val key = HomeDashboardOption.DAY_COLORS.key
            if (!prefs.contains(key)) legacyDayColors()?.let { prefs.edit().putBoolean(key, it).commit() }
            Unit
        }
    }

    fun read(): HomeDashboardLayout {
        val all = prefs.all
        return HomeDashboardLayout(HomeDashboardOption.entries.associateWith { option ->
            (all[option.key] as? Boolean)
                ?: (if (option == HomeDashboardOption.DAY_COLORS) legacyDayColors() else null)
                ?: option.default
        })
    }

    val layouts = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || HomeDashboardOption.entries.any { it.key == key }) trySend(Unit)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.map { read() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun save(option: HomeDashboardOption, enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        PersonalDataGate.mutex.withLock {
            val previous = prefs.all[option.key] as? Boolean
            val saved = prefs.edit().putBoolean(option.key, enabled).commit()
            if (!saved) {
                // SharedPreferences updates its in-memory copy before writing; restore it on failure.
                val rollback = prefs.edit()
                if (previous == null) rollback.remove(option.key) else rollback.putBoolean(option.key, previous)
                rollback.commit()
            }
            saved
        }
    }
}
