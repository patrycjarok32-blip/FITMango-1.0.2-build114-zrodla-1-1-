package com.example

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.RemoteViews
import com.example.data.AppDatabase
import com.example.data.BeverageLogEntity
import com.example.data.DietaRepository
import com.example.data.MealPlanEntity
import com.example.data.PersonalDataGate
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.SportTodaySupport
import com.example.viewmodel.SportsData
import com.example.viewmodel.SportsSupport
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.WorkoutSessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class SmallMangoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        SmallMangoWidgets.doUpdate(context, pending)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle,
    ) {
        SmallMangoWidgets.doUpdate(context, goAsync())
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        SmallMangoWidgets.clearDeletedWidgets(appWidgetIds)
    }

    override fun onDisabled(context: Context) = SmallMangoWidgets.stopObserving(context)
}

/** Intentionally not exported: a launcher receives only the immutable, one-use PendingIntent. */
class SmallMangoWaterReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SmallMangoWidgets.ADD_WATER_ACTION) return
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (!SmallMangoWidgets.isInstalled(context, id)) return
        SmallMangoWidgets.addWater(context, id, goAsync())
    }
}

internal data class SmallMangoNext(val title: String, val date: LocalDate, val meal: Boolean)

internal object SmallMangoWidgetData {
    const val WATER_ML = 250
    private const val LOOKAHEAD_DAYS = 7L
    private val slots = MealPlannerSupport.MEAL_CATEGORIES.map { it.canonicalName }

    fun next(
        today: LocalDate, meals: List<MealPlanEntity>, sports: SportsData, workouts: List<WorkoutSession>,
    ): SmallMangoNext? {
        val until = today.plusDays(LOOKAHEAD_DAYS)
        val mealsByDate = meals.asSequence()
            .mapNotNull { meal ->
                val date = MealPlannerSupport.dateForDay(meal.dayOfWeek, today) ?: return@mapNotNull null
                if (date < today || date > until || MealPlannerSupport.completedInCurrentWeek(meal, today)) null
                else date to meal
            }
            .groupBy({ it.first }, { it.second })
        val sportDates = sports.plans.asSequence().filterNot { it.rest }.map { it.date }.toSet()
        for (offset in 0L..LOOKAHEAD_DAYS) {
            val date = today.plusDays(offset)
            val meal = mealsByDate[date]?.minWithOrNull(compareBy<MealPlanEntity> {
                slots.indexOf(MealPlannerSupport.normalizeMealType(it.mealType)).let { i ->
                    if (i < 0) Int.MAX_VALUE else i
                }
            }.thenBy { it.id })
            if (meal != null) return SmallMangoNext(meal.recipeTitle.ifBlank { meal.mealType }, date, meal = true)
            if (date.toString() in sportDates) {
                val session = SportTodaySupport.build(date, sports, workouts).nextSession
                if (session != null) return SmallMangoNext(session.plan.title.ifBlank { session.kind.label }, date, meal = false)
            }
        }
        return null
    }

    suspend fun addWater(repository: DietaRepository, date: LocalDate): Long =
        PersonalDataGate.mutex.withLock {
            repository.insertBeverageLog(BeverageLogEntity(date = date.toString(), type = "Woda", amountMl = WATER_ML))
                .also { check(it > 0L) }
        }
}

/** Suppresses repeat taps during a single write and while the launcher displays its outcome. */
internal class SmallMangoWaterTapGate {
    private var busy = false
    @Synchronized fun begin(): Boolean {
        if (busy) return false
        busy = true
        return true
    }
    @Synchronized fun end() { busy = false }
}

internal object SmallMangoWidgets {
    // The receiver itself is not exported; only installed widgets receive this action.
    const val ADD_WATER_ACTION = "com.example.FITMANGO_WIDGET_ADD_WATER"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val gate = SmallMangoWaterTapGate()
    private enum class WaterFeedback { SAVING, SAVED, FAILED }
    private val feedback = ConcurrentHashMap<Int, WaterFeedback>()
    private val tapIntents = ConcurrentHashMap<Int, PendingIntent>()
    private val formatDate = DateTimeFormatter.ofPattern("dd.MM", java.util.Locale.ROOT)
    private var observer: Job? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun ids(context: Context) = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, SmallMangoWidget::class.java))

    fun isInstalled(context: Context, id: Int): Boolean =
        id != AppWidgetManager.INVALID_APPWIDGET_ID && id in ids(context)

    @Synchronized
    fun observeInstalledWidgets(context: Context) {
        val app = context.applicationContext
        if (ids(app).isEmpty() || observer?.isActive == true) return
        val prefs = app.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
        listener?.let(prefs::unregisterOnSharedPreferenceChangeListener)
        listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SportsSupport.KEY || key == "strength_workouts_v1") {
                scope.launch { refresh(app) }
            }
        }.also(prefs::registerOnSharedPreferenceChangeListener)
        observer = scope.launch {
            AppDatabase.getDatabase(app).dietaDao().getAllMealPlans().collect { refresh(app) }
        }
    }

    @Synchronized
    fun stopObserving(context: Context) {
        observer?.cancel()
        observer = null
        val prefs = context.applicationContext.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
        listener?.let(prefs::unregisterOnSharedPreferenceChangeListener)
        listener = null
        tapIntents.values.forEach { it.cancel() }
        tapIntents.clear()
    }

    fun clearDeletedWidgets(ids: IntArray) {
        ids.forEach { id ->
            feedback.remove(id)
            tapIntents.remove(id)?.cancel()
        }
    }

    fun doUpdate(context: Context, pending: BroadcastReceiver.PendingResult?) {
        val app = context.applicationContext
        scope.launch {
            try {
                refresh(app)
                observeInstalledWidgets(app)
            } finally { pending?.finish() }
        }
    }

    fun addWater(context: Context, id: Int, pending: BroadcastReceiver.PendingResult?) {
        val app = context.applicationContext
        if (!gate.begin()) {
            // A different widget instance may have consumed its valid one-shot while we were saving.
            tapIntents.remove(id)?.cancel()
            scope.launch {
                try { refresh(app) } finally { pending?.finish() }
            }
            return
        }
        scope.launch {
            try {
                feedback[id] = WaterFeedback.SAVING
                tapIntents.remove(id)?.cancel()
                runCatching { refresh(app) }
                feedback[id] = try {
                    if (!isInstalled(app, id)) return@launch
                    SmallMangoWidgetData.addWater(DietaRepository(AppDatabase.getDatabase(app).dietaDao()), LocalDate.now())
                    WaterFeedback.SAVED
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    WaterFeedback.FAILED
                }
                refresh(app)
                delay(1800)
            } finally {
                feedback.remove(id)
                gate.end()
                try { refresh(app) } finally { pending?.finish() }
            }
        }
    }

    private suspend fun refresh(context: Context) = refreshMutex.withLock {
        val installed = ids(context)
        if (installed.isEmpty()) return@withLock
        val today = LocalDate.now()
        val next = try {
            SmallMangoWidgetData.next(
                today, AppDatabase.getDatabase(context).dietaDao().mealPlansDirect(),
                SportsSupport.read(context), WorkoutSessionStore.read(context),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            installed.forEach { render(context, it, null, failed = true) }
            return@withLock
        }
        installed.forEach { render(context, it, next) }
        (tapIntents.keys - installed.toSet()).forEach { tapIntents.remove(it)?.cancel() }
    }

    private fun render(context: Context, id: Int, next: SmallMangoNext?, failed: Boolean = false) {
        val views = RemoteViews(context.packageName, R.layout.small_mango_widget)
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).setAction("com.example.FITMANGO_OPEN_SMALL_WIDGET")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.small_mango_widget_agenda, open)
        views.setTextViewText(R.id.small_mango_widget_label, if (next == null) {
            context.getString(R.string.small_mango_widget_name)
        } else {
            context.getString(if (next.meal) R.string.small_mango_widget_meal else R.string.small_mango_widget_training,
                next.date.format(formatDate))
        })
        views.setTextViewText(R.id.small_mango_widget_detail, when {
            failed -> context.getString(R.string.small_mango_widget_read_error)
            next == null -> context.getString(R.string.small_mango_widget_empty)
            else -> next.title
        })
        val state = feedback[id]
        views.setBoolean(R.id.small_mango_widget_water, "setEnabled", state == null)
        views.setTextViewText(R.id.small_mango_widget_water, context.getString(when (state) {
            WaterFeedback.SAVING -> R.string.small_mango_widget_saving_water
            WaterFeedback.SAVED -> R.string.small_mango_widget_saved_water
            WaterFeedback.FAILED -> R.string.small_mango_widget_failed_water
            null -> R.string.small_mango_widget_add_water
        }))
        if (state == null) {
            val water = tapIntents.getOrPut(id) {
                PendingIntent.getBroadcast(
                    context, id,
                    Intent(context, SmallMangoWaterReceiver::class.java).setAction(ADD_WATER_ACTION)
                        .setData(Uri.parse("fitmango://maly-mango/$id/${UUID.randomUUID()}"))
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                )
            }
            views.setOnClickPendingIntent(R.id.small_mango_widget_water, water)
        }
        AppWidgetManager.getInstance(context).updateAppWidget(id, views)
    }
}
