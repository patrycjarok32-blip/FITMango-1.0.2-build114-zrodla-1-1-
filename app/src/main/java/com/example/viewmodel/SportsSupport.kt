package com.example.viewmodel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.Instant

data class SportSet(val id: String, val date: String, val exercise: String, val reps: Int, val kg: Double, val time: Long)
data class PlannedExercise(val name: String, val sets: Int, val reps: Int, val restSeconds: Int = 90)
data class SportPlan(val date: String, val title: String, val rest: Boolean, val exercises: List<PlannedExercise> = emptyList(),
    val category: String = "Siłowy", val description: String = "", val targetDistanceKm: Double? = null,
    val targetMinutes: Int? = null, val distanceRange: String = "", val sessionId: String = "")
data class SportSession(val id: String, val title: String, val start: String, val end: String, val source: String,
    val activeKcal: Double? = null, val distanceKm: Double? = null, val activityType: Int? = null)
data class SportsData(val sets: List<SportSet> = emptyList(), val plans: List<SportPlan> = emptyList(),
    val history: List<SportSession> = emptyList(), val updated: Long = 0, val goal: Int = 3,
    val daily: List<ActivityDay> = emptyList(), val recovery: List<RecoveryCheck> = emptyList(),
    val goalMode: String = "days", val minuteGoal: Int = 150, val walkGoal: Int = 3,
    val healthUpdated: Long = 0, val readNote: String = "",
    val linkedActivities: Map<String, String> = emptyMap(),
    val linkedWorkouts: Map<String, String> = emptyMap(),
    val permanentSetCounts: List<PermanentSetCount> = emptyList(),
    val availableExerciseLoads: Map<String, List<Double>> = emptyMap(),
    // An explicit undo blocks re-linking this target automatically on future refreshes.
    val declinedAutoLinks: Set<String> = emptySet(),
    val automaticWorkoutLinks: Set<String> = emptySet(),
    val declinedWatchRecords: Set<String> = emptySet(),
    val postStrengthVideos: List<PostStrengthVideoAttendance> = emptyList(),
    val reelLibrary: List<ReelWorkoutTemplate> = emptyList())

/** Read-only completion projection: only unique, same-day, same-sport records qualify. */
object PlannedActivityMatching {
    private fun isRun(plan: SportPlan): Boolean =
        !plan.rest && (plan.category.equals("Cardio", true) ||
            plan.category.equals("Bieganie", true)) &&
            listOf("run", "bieg", "jogging").any { plan.title.contains(it, ignoreCase = true) }

    private val strengthTitle = Regex("""\b(?:push|pull|legs|leg day|upper body|lower body)\b""")

    private fun kind(text: String): String? {
        val value = text.lowercase()
        return when {
            listOf("run", "bieg", "jogging").any { it in value } -> "run"
            listOf("rower", "cycling", "biking", "bike").any { it in value } -> "bike"
            listOf("spacer", "walking", "walk").any { it in value } -> "walk"
            listOf("pływ", "swim").any { it in value } -> "swim"
            listOf("stretch", "rozciąg", "mobilność", "mobility").any { it in value } -> "stretch"
            listOf("siłow", "strength", "weightlifting", "wzmacnianie", "kalisten", "calisthen",
                "masą własnego ciała", "bodyweight").any { it in value } || strengthTitle.containsMatchIn(value) -> "strength"
            "yoga" in value || "joga" in value -> "yoga"
            "pilates" in value -> "pilates"
            else -> null
        }
    }
    private fun planKind(plan: SportPlan): String? =
        if (plan.rest || plan.exercises.isNotEmpty() || plan.description.startsWith(InstagramTreadmillImport.marker) ||
            plan.description.startsWith(InstagramWorkoutImport.timedMarker)) null
        else if (isRun(plan)) "run" else (kind(plan.title) ?: kind(plan.category)).takeUnless { it == "strength" }

    private fun recordKind(record: SportSession): String? =
        reviewKind(record)

    /** The known exercise type wins over a misleading custom title. */
    private fun reviewKind(record: SportSession): String? = when (SportSessionPresentation.typeKey(record.activityType)) {
        "RUNNING", "RUNNING_TREADMILL" -> "run"
        "STRENGTH_TRAINING", "WEIGHTLIFTING", "CALISTHENICS" -> "strength"
        null, "OTHER_WORKOUT", "UNKNOWN" -> kind(record.title)
        else -> kind(SportSessionPresentation.typeLabel(record.activityType).orEmpty())
    }

    private fun reviewKind(plan: SportPlan): String? = when {
        plan.rest -> null
        plan.exercises.isNotEmpty() -> "strength"
        else -> kind(plan.title) ?: kind(plan.category)
    }

    internal fun isRunRecording(record: SportSession) = reviewKind(record) == "run"

    internal fun planForRecord(record: SportSession, data: SportsData): SportPlan? {
        val day = Instant.parse(record.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        return data.plans.firstOrNull { plan ->
            !plan.rest && plan.date == day && match(plan, data)?.let {
                ActivityRecoverySupport.duplicate(it, record)
            } == true
        }
    }

    /** An explicit saved strength match does not rewrite the workout or create another session. */
    internal fun localStrength(plan: SportPlan, workouts: List<WorkoutSession>): List<WorkoutSession> =
        workouts.filter { it.date == plan.date && it.ended > 0L && it.entries.any { entry -> entry.done } &&
            (plan.sessionId.isNotBlank() && it.plannedSessionId == plan.sessionId ||
                plan.sessionId.isBlank() && it.plannedSessionId.isBlank() && it.title == plan.title) }

    private fun linkedRecord(record: SportSession, data: SportsData): Boolean =
        (data.linkedActivities.values + data.linkedWorkouts.values).any { id ->
            id == record.id || data.history.firstOrNull { it.id == id }?.let {
                ActivityRecoverySupport.duplicate(it, record)
            } == true
        }

    internal fun linkOptions(record: SportSession, data: SportsData, workouts: List<WorkoutSession>): List<SportPlan> {
        val day = Instant.parse(record.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        if (planForRecord(record, data) != null || linkedRecord(record, data)) return emptyList()
        val recordingKind = reviewKind(record)
        return data.plans.filter { plan ->
            plan.date == day && !plan.rest && plan.sessionId.isNotBlank() &&
                data.linkedActivities[plan.sessionId] == null &&
                (MangoWorkoutInsights.plannedStatus(plan, data, workouts) == "◷ Zaplanowany" ||
                    (recordingKind == "strength" && localStrength(plan, workouts).let { local ->
                        local.size == 1 && local.single().id !in data.linkedWorkouts
                    })) &&
                (if (plan.description.startsWith(InstagramTreadmillImport.marker)) {
                    // Imported instructions never imply attendance. Offer a manual link
                    // only to a compatible actual watch recording from the same day.
                    InstagramTreadmillImport.fromPlan(plan) != null &&
                        when (SportSessionPresentation.typeKey(record.activityType)) {
                            "RUNNING_TREADMILL", "WALKING" -> true
                            null, "OTHER_WORKOUT", "UNKNOWN" -> record.title.trim().lowercase() in
                                setOf("bieżnia", "treadmill", "marsz na bieżni", "bieg na bieżni", "treadmill walking")
                            else -> false
                        }
                } else recordingKind != null && recordingKind == reviewKind(plan) ||
                    recordingKind == null && reviewKind(plan) == null &&
                    !SportSessionPresentation.isGenericTitle(record.title) && record.title.trim().equals(plan.title.trim(), ignoreCase = true))
        }
    }

    internal data class LinkTarget(val key: String, val title: String, val saved: Boolean,
        val planId: String? = null, val workoutId: String? = null, val started: Long? = null)

    private fun videoTarget(row: PostStrengthVideoAttendance) = LinkTarget(
        row.key, "Cardio z YouTube · " + row.title, true, started = row.openedAt)

    private const val WORKOUT_PREFIX = "workout:"
    private fun workoutTarget(workout: WorkoutSession) = LinkTarget(
        WORKOUT_PREFIX + workout.id, workout.title, true, workout.plannedSessionId.takeIf { it.isNotBlank() },
        workout.id, workout.started,
    )

    /** Keep a single plan option for a saved LEGS/PUSH/PULL associated with it. If a workout
     * has no live plan, is legacy, or several workouts share a plan, link the exact saved ID. */
    internal fun linkTargets(record: SportSession, data: SportsData, workouts: List<WorkoutSession>): List<LinkTarget> {
        if (planForRecord(record, data) != null || linkedRecord(record, data)) return emptyList()
        val plans = linkOptions(record, data, workouts).map { plan ->
            val local = localStrength(plan, workouts).singleOrNull()
            if (local != null) workoutTarget(local)
            else LinkTarget(plan.sessionId, plan.title, false, plan.sessionId)
        }
        val videoTargets = data.postStrengthVideos.filter { row ->
            row.key !in data.linkedActivities && PostStrengthVideoAttendanceSupport.matches(row, record)
        }.map(::videoTarget)
        if (reviewKind(record) != "strength") return videoTargets + plans
        val day = Instant.parse(record.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        val standalone = workouts.filter { local ->
            local.date == day && local.ended > 0L && local.entries.any { it.done } &&
                local.id !in data.linkedWorkouts &&
                data.linkedActivities[local.plannedSessionId] == null &&
                plans.none { it.planId == local.plannedSessionId }
        }.map(::workoutTarget)
        return (plans + standalone).sortedByDescending { it.saved }
    }

    private fun declinedRecords(data: SportsData): List<SportSession> =
        if (data.declinedWatchRecords.isEmpty()) emptyList() else data.history.filter { it.id in data.declinedWatchRecords }

    private fun declinedRecord(record: SportSession, data: SportsData, declined: List<SportSession>): Boolean =
        record.id in data.declinedWatchRecords || declined.any { ActivityRecoverySupport.duplicate(it, record) }

    internal fun applyLink(targetKey: String, activityId: String, data: SportsData,
        workouts: List<WorkoutSession>): SportsData {
        val activity = data.history.firstOrNull { it.id == activityId }
            ?: error("Nie znaleziono aktywności. Odśwież Health Connect.")
        val target = linkTargets(activity, data, workouts).firstOrNull { it.key == targetKey }
            ?: error("Ta aktywność nie pasuje do sesji z tego samego dnia albo jest już powiązana.")
        val clearedRecords = data.declinedWatchRecords - activityId -
            declinedRecords(data).filter { ActivityRecoverySupport.duplicate(it, activity) }.map { it.id }.toSet()
        return if (target.workoutId != null) data.copy(
            linkedWorkouts = data.linkedWorkouts + (target.workoutId to activityId),
            declinedAutoLinks = data.declinedAutoLinks - targetKey,
            declinedWatchRecords = clearedRecords,
            automaticWorkoutLinks = data.automaticWorkoutLinks - target.workoutId)
        else data.copy(linkedActivities = data.linkedActivities + (target.key to activityId),
            declinedAutoLinks = data.declinedAutoLinks - targetKey, declinedWatchRecords = clearedRecords)
    }

    internal fun unlink(targetKey: String, data: SportsData): SportsData {
        require(targetKey.isNotBlank())
        if (targetKey.startsWith(WORKOUT_PREFIX)) {
            val workoutId = targetKey.removePrefix(WORKOUT_PREFIX)
            val recordId = data.linkedWorkouts[workoutId] ?: error("Nie znaleziono powiązanej sesji.")
            return data.copy(linkedWorkouts = data.linkedWorkouts - workoutId,
                automaticWorkoutLinks = data.automaticWorkoutLinks - workoutId,
                declinedAutoLinks = data.declinedAutoLinks + targetKey,
                declinedWatchRecords = data.declinedWatchRecords + recordId)
        }
        val recordId = data.linkedActivities[targetKey] ?: data.plans.firstOrNull { it.sessionId == targetKey }
            ?.let { match(it, data)?.id } ?: error("Nie znaleziono powiązanej sesji.")
        return data.copy(linkedActivities = data.linkedActivities - targetKey,
            declinedAutoLinks = data.declinedAutoLinks + targetKey, declinedWatchRecords = data.declinedWatchRecords + recordId)
    }

    /** A watch session can represent a saved strength workout only with explicit exercise
     * type, same recorded day, close start/end times and a near-complete overlap.
     * Resolve the whole candidate graph before writing any links: a competing workout
     * or watch record makes the association ambiguous. Declined links remain manual. */
    internal fun autoLinkSavedWorkouts(data: SportsData, workouts: List<WorkoutSession>,
        now: Instant = Instant.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        freshRecordIds: Set<String>? = null, eligibleWorkoutIds: Set<String>? = null): SportsData {
        val strengthTypes = setOf("STRENGTH_TRAINING", "WEIGHTLIFTING", "CALISTHENICS")
        // The watch fetch covers the last 30 days. Historical retained records are not
        // newly auto-linked simply because a backup has been restored.
        val earliest = now.minus(30, java.time.temporal.ChronoUnit.DAYS)
        val recent = data.history.filter { record ->
            !ActivityRecoverySupport.manual(record) && record.source.isNotBlank() &&
                SportSessionPresentation.typeKey(record.activityType).let { it == null || it in strengthTypes || it in setOf("OTHER_WORKOUT", "UNKNOWN") } &&
                Instant.parse(record.start) >= earliest && Instant.parse(record.end) <= now
        }
        val recorded = ActivityRecoverySupport.unique(recent)
            .groupBy { Instant.parse(it.start).atZone(zone).toLocalDate().toString() }
        val fresh = if (freshRecordIds == null) emptyMap() else recent.filter { it.id in freshRecordIds }
            .groupBy { Instant.parse(it.start).atZone(zone).toLocalDate().toString() }
        val declined = declinedRecords(data)
        val finished = workouts.filter { workout ->
            workout.started > 0 && workout.ended > workout.started && workout.entries.any { it.done } &&
                Instant.ofEpochMilli(workout.ended) <= now &&
                workout.date == Instant.ofEpochMilli(workout.started).atZone(zone).toLocalDate().toString()
        }.distinctBy { it.id }
        fun intervalsFit(workout: WorkoutSession, record: SportSession): Boolean {
            val aStart = Instant.ofEpochMilli(workout.started); val aEnd = Instant.ofEpochMilli(workout.ended)
            val bStart = Instant.parse(record.start); val bEnd = Instant.parse(record.end)
            val aDuration = java.time.Duration.between(aStart, aEnd).toMillis()
            val bDuration = java.time.Duration.between(bStart, bEnd).toMillis()
            // Extremely short or interrupted sessions have insufficient evidence.
            if (minOf(aDuration, bDuration) < 5 * 60_000L) return false
            val overlap = java.time.Duration.between(maxOf(aStart, bStart), minOf(aEnd, bEnd)).toMillis()
            return overlap > 0L && overlap.toDouble() / maxOf(aDuration, bDuration) >= 0.85 &&
                kotlin.math.abs(java.time.Duration.between(aStart, bStart).toMillis()) <= 5 * 60_000L &&
                kotlin.math.abs(java.time.Duration.between(aEnd, bEnd).toMillis()) <= 5 * 60_000L
        }
        // Include even linked/declined workouts in ambiguity checks so a refresh cannot
        // steal the same activity for another candidate after the user undoes a match.
        val pairs = finished.associateWith { workout -> recorded[workout.date].orEmpty().filter { intervalsFit(workout, it) } }
        val contenders = pairs.values.flatten().groupingBy { it.id }.eachCount()
        var result = data
        pairs.forEach { (workout, records) ->
            if (eligibleWorkoutIds != null && workout.id !in eligibleWorkoutIds) return@forEach
            val representative = records.singleOrNull() ?: return@forEach
            if (contenders[representative.id] != 1 ||
                SportSessionPresentation.typeKey(representative.activityType)?.let { it in strengthTypes } != true ||
                declinedRecord(representative, result, declined)) return@forEach
            // A prior read's canonical duplicate can stand for the fresh ID only if
            // the returned record itself still satisfies the strict interval test.
            val record = if (freshRecordIds == null || representative.id in freshRecordIds) representative
                else fresh[workout.date].orEmpty().firstOrNull {
                    SportSessionPresentation.typeKey(it.activityType)?.let { type -> type in strengthTypes } == true &&
                        ActivityRecoverySupport.duplicate(representative, it) && intervalsFit(workout, it)
                } ?: return@forEach
            val target = workoutTarget(workout)
            if (declinedRecord(record, result, declined) || target.key in result.declinedAutoLinks ||
                workout.plannedSessionId in result.declinedAutoLinks || workout.id in result.linkedWorkouts ||
                workout.plannedSessionId in result.linkedActivities || linkedRecord(record, result)) return@forEach
            // Use the same eligibility constraints as the manual entry point.
            if (linkTargets(record, result, workouts).none { it.key == target.key }) return@forEach
            if (result.linkedWorkouts.size >= 5000) return@forEach
            result = result.copy(linkedWorkouts = result.linkedWorkouts + (workout.id to record.id),
                automaticWorkoutLinks = result.automaticWorkoutLinks + workout.id)
        }
        return result
    }

    internal fun targetForRecord(record: SportSession, data: SportsData, workouts: List<WorkoutSession>): LinkTarget? {
        val video = data.postStrengthVideos.firstOrNull { row ->
            row.completed && data.linkedActivities[row.key]?.let { id ->
                id == record.id || data.history.firstOrNull { it.id == id }?.let {
                    ActivityRecoverySupport.duplicate(it, record)
                } == true
            } == true
        }
        if (video != null) return videoTarget(video)
        val plan = planForRecord(record, data)
        if (plan != null) return LinkTarget(plan.sessionId, plan.title, localStrength(plan, workouts).isNotEmpty(), plan.sessionId)
        val workoutId = data.linkedWorkouts.entries.firstOrNull { (_, id) ->
            id == record.id || data.history.firstOrNull { it.id == id }?.let {
                ActivityRecoverySupport.duplicate(it, record)
            } == true
        }?.key ?: return null
        return workouts.firstOrNull { it.id == workoutId }?.let(::workoutTarget)
            ?: LinkTarget(WORKOUT_PREFIX + workoutId, "Zapisany wcześniej trening", true, workoutId = workoutId)
    }

    internal fun selectedRecord(plan: SportPlan, data: SportsData, workouts: List<WorkoutSession>): SportSession? =
        match(plan, data) ?: localStrength(plan, workouts).mapNotNull { local ->
            data.linkedWorkouts[local.id]?.let { id -> data.history.firstOrNull { it.id == id } }
        }.singleOrNull()

    internal fun watchChoices(plan: SportPlan, data: SportsData, workouts: List<WorkoutSession>): List<SportSession> =
        ActivityRecoverySupport.daySessions(data, LocalDate.parse(plan.date)).filter { record ->
            !ActivityRecoverySupport.manual(record) && linkTargets(record, data, workouts).any { target ->
                target.planId == plan.sessionId && plan.sessionId.isNotBlank() ||
                    target.workoutId != null && localStrength(plan, workouts).any { it.id == target.workoutId }
            }
        }

    private fun candidates(plan: SportPlan, data: SportsData): List<SportSession> {
        val declined = declinedRecords(data)
        return ActivityRecoverySupport.unique(data.history).filter { record ->
            val start = runCatching { Instant.parse(record.start) }.getOrNull() ?: return@filter false
            val end = runCatching { Instant.parse(record.end) }.getOrNull() ?: return@filter false
            val duration = java.time.Duration.between(start, end).toMinutes()
            val day = start.atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
            val minutesFit = plan.targetMinutes == null ||
                duration >= (plan.targetMinutes * 0.75).toLong()
            val distanceFit = plan.targetDistanceKm == null || record.distanceKm == null ||
                record.distanceKm >= plan.targetDistanceKm * 0.8
            day == plan.date && planKind(plan) != null && planKind(plan) == recordKind(record) && duration > 0 &&
                minutesFit && distanceFit &&
                !linkedRecord(record, data) && !declinedRecord(record, data, declined)
        }
    }

    /** Only an unambiguous same-sport record can complete a plan automatically.
     * Manual links always take precedence; no Health Connect record is modified.
     */
    fun match(plan: SportPlan, data: SportsData): SportSession? {
        if (plan.rest) return null
        val explicit = data.linkedActivities[plan.sessionId]
        if (explicit != null) return data.history.firstOrNull { it.id == explicit &&
            Instant.parse(it.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() == plan.date }
        if (plan.sessionId in data.declinedAutoLinks || planKind(plan) == null) return null
        val matches = candidates(plan, data)
        // Identical records without distance, calories or an activity type are
        // insufficient evidence to decide which Health Connect entry completed
        // the plan. Keep both records for manual confirmation.
        val uncertainDuplicates = data.history.filter { record ->
            record.id !in data.linkedActivities.values &&
                record.distanceKm == null && record.activeKcal == null &&
                record.activityType == null &&
                matches.any { ActivityRecoverySupport.duplicate(it, record) }
        }
        if (uncertainDuplicates.size > 1) return null
        if (matches.size != 1) return null
        val record = matches.single()
        // A run cannot automatically complete two planned sessions on the same day.
        val competing = data.plans.any { other ->
            other != plan && planKind(other) == planKind(plan) && other.date == plan.date &&
                candidates(other, data).any { it.id == record.id }
        }
        return record.takeUnless { competing }
    }
}

object SportsSupport {
    const val KEY = "sports_v1"
    fun week(date: LocalDate) = date.minusDays(date.dayOfWeek.value - 1L)
    fun activeDays(data: SportsData, date: LocalDate): Int {
        val from = week(date); val until = from.plusDays(6)
        val days = ActivityRecoverySupport.unique(data.history).map { Instant.parse(it.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
        return days.filter { it >= from && it <= until && it <= LocalDate.now() }.distinct().size
    }

    fun previous(data: SportsData, exercise: String, date: String): List<SportSet> {
        val candidates = data.sets.filter { it.exercise.trim().equals(exercise.trim(), true) && it.date < date }
        val last = candidates.maxOfOrNull { it.date } ?: return emptyList()
        return candidates.filter { it.date == last }.sortedBy { it.time }
    }
    fun encode(data: SportsData): String = JSONObject().put("goal", data.goal).put("updated", data.updated)
        .put("goalMode", data.goalMode).put("minuteGoal", data.minuteGoal).put("walkGoal", data.walkGoal)
        .put("healthUpdated", data.healthUpdated).put("readNote", data.readNote)
        .put("linkedActivities", JSONObject(data.linkedActivities))
        .put("linkedWorkouts", JSONObject(data.linkedWorkouts))
        .put("declinedAutoLinks", JSONArray(data.declinedAutoLinks.sorted()))
        .put("automaticWorkoutLinks", JSONArray(data.automaticWorkoutLinks.sorted()))
        .put("declinedWatchRecords", JSONArray(data.declinedWatchRecords.sorted()))
        .put("postStrengthVideos", JSONArray().also { a -> data.postStrengthVideos.forEach { row ->
            a.put(JSONObject().put("id", row.id).put("workoutId", row.workoutId).put("videoId", row.videoId)
                .put("title", row.title).put("date", row.date).put("openedAt", row.openedAt)
                .put("confirmedAt", row.confirmedAt)) } })
        .put("permanentSetCounts", JSONArray().also { a -> data.permanentSetCounts.forEach { rule ->
            a.put(JSONObject().put("title", rule.title).put("names", JSONArray(rule.exerciseNames))
                .put("reps", JSONArray(rule.repetitions)).put("index", rule.exerciseIndex).put("sets", rule.sets)) } })
        .put("availableExerciseLoads", JSONObject().also { obj -> data.availableExerciseLoads.forEach { (name, loads) ->
            obj.put(name, JSONArray(loads))
        } })
        .put("daily", JSONArray().also { a -> data.daily.forEach { d -> a.put(JSONObject().put("date", d.date)
            .put("steps", d.steps ?: JSONObject.NULL).put("sleep", d.sleepMinutes ?: JSONObject.NULL)
            .put("sleepEstimated", d.sleepEstimated).put("sources", d.sources).put("readAt", d.readAt)
            .put("sleepStartMillis", d.sleepStartMillis ?: JSONObject.NULL).put("sleepEndMillis", d.sleepEndMillis ?: JSONObject.NULL)) } })
        .put("recovery", JSONArray().also { a -> data.recovery.forEach { d -> a.put(JSONObject().put("date", d.date)
            .put("energy", d.energy).put("fatigue", d.fatigue)) } })
        .put("sets", JSONArray().also { array -> data.sets.forEach { s -> array.put(JSONObject().put("id", s.id).put("date", s.date)
            .put("exercise", s.exercise).put("reps", s.reps).put("kg", s.kg).put("time", s.time)) } })
        .put("reelLibrary", JSONArray().also { array -> data.reelLibrary.forEach { t ->
            array.put(JSONObject().put("id", t.id).put("title", t.title).put("category", t.category)
                .put("minutes", t.minutes ?: JSONObject.NULL).put("description", t.description)
                .put("exercises", JSONArray().also { b -> t.exercises.forEach { e ->
                    b.put(JSONObject().put("name", e.name).put("sets", e.sets).put("reps", e.reps).put("restSeconds", e.restSeconds))
                } }))
        } })
        .put("plans", JSONArray().also { array -> data.plans.forEach { p -> array.put(JSONObject().put("date", p.date).put("title", p.title).put("rest", p.rest).put("category", p.category).put("description", p.description).put("targetDistanceKm", p.targetDistanceKm ?: JSONObject.NULL).put("targetMinutes", p.targetMinutes ?: JSONObject.NULL).put("distanceRange", p.distanceRange).put("sessionId", p.sessionId).put("exercises", JSONArray().also { a -> p.exercises.forEach { e -> a.put(JSONObject().put("name", e.name).put("sets", e.sets).put("reps", e.reps).put("restSeconds", e.restSeconds)) } })) } })
        .put("history", JSONArray().also { array -> data.history.forEach { h -> array.put(JSONObject().put("id", h.id).put("title", h.title)
            .put("start", h.start).put("end", h.end).put("source", h.source).put("kcal", h.activeKcal ?: JSONObject.NULL)
            .put("km", h.distanceKm ?: JSONObject.NULL).put("type", h.activityType ?: JSONObject.NULL)) } }).toString()
    fun decode(raw: String): SportsData {
        if (raw.isBlank()) return SportsData()
        val json = JSONObject(raw)
        fun rows(key: String): List<JSONObject> {
            val a = json.optJSONArray(key) ?: JSONArray(); require(a.length() <= 50_000)
            return (0 until a.length()).map { a.getJSONObject(it) }
        }
        val decoded = SportsData(rows("sets").map { SportSet(it.getString("id"), it.getString("date"), it.getString("exercise"),
            it.getInt("reps"), it.getDouble("kg"), it.getLong("time")) },
            rows("plans").map { SportPlan(it.getString("date"), it.getString("title"), it.getBoolean("rest"),
                (it.optJSONArray("exercises") ?: JSONArray()).let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { e -> PlannedExercise(e.getString("name"), e.getInt("sets"), e.getInt("reps"), e.optInt("restSeconds", 90)) } } },
                it.optString("category", "Siłowy"), it.optString("description", ""),
                if (it.isNull("targetDistanceKm")) null else it.getDouble("targetDistanceKm"),
                if (it.isNull("targetMinutes")) null else it.getInt("targetMinutes"),
                it.optString("distanceRange", ""), it.optString("sessionId", "")) },
            rows("history").map { SportSession(it.getString("id"), it.getString("title"), it.getString("start"), it.getString("end"),
                it.getString("source"), if (it.isNull("kcal")) null else it.getDouble("kcal"), if (it.isNull("km")) null else it.getDouble("km"), if (it.isNull("type")) null else it.getInt("type")) },
            json.optLong("updated", 0), json.optInt("goal", 3),
            rows("daily").map { ActivityDay(it.getString("date"), if (it.isNull("steps")) null else it.getLong("steps"),
                if (it.isNull("sleep")) null else it.getLong("sleep"), it.optBoolean("sleepEstimated", false),
                it.optString("sources", "Health Connect"), it.optLong("readAt", 0),
                if (it.isNull("sleepStartMillis")) null else it.getLong("sleepStartMillis"),
                if (it.isNull("sleepEndMillis")) null else it.getLong("sleepEndMillis")) },
            rows("recovery").map { RecoveryCheck(it.getString("date"), it.getInt("energy"), it.getInt("fatigue")) },
            json.optString("goalMode", "days"), json.optInt("minuteGoal", 150), json.optInt("walkGoal", 3),
            json.optLong("healthUpdated", 0), json.optString("readNote", ""),
            json.optJSONObject("linkedActivities")?.let { links -> links.keys().asSequence().associateWith { links.getString(it) } } ?: emptyMap(),
            json.optJSONObject("linkedWorkouts")?.let { links -> links.keys().asSequence().associateWith { links.getString(it) } } ?: emptyMap(),
            rows("permanentSetCounts").map { rule ->
                val names = rule.getJSONArray("names"); val reps = rule.getJSONArray("reps")
                PermanentSetCount(rule.getString("title"), (0 until names.length()).map { names.getString(it) },
                    (0 until reps.length()).map { reps.getInt(it) }, rule.getInt("index"), rule.getInt("sets"))
            }, json.optJSONObject("availableExerciseLoads")?.let { obj ->
                obj.keys().asSequence().associateWith { name ->
                    val values = obj.getJSONArray(name)
                    require(values.length() <= AvailableStrengthLoads.MAX_LOADS)
                    (0 until values.length()).map { values.getDouble(it) }
                }
            } ?: emptyMap(), json.optJSONArray("declinedAutoLinks")?.let { a ->
                require(a.length() <= 50_000); (0 until a.length()).map { a.getString(it) }.toSet()
            } ?: emptySet(), json.optJSONArray("automaticWorkoutLinks")?.let { a ->
                require(a.length() <= 5000); (0 until a.length()).map { a.getString(it) }.toSet()
            } ?: emptySet(), json.optJSONArray("declinedWatchRecords")?.let { a ->
                require(a.length() <= 50_000); (0 until a.length()).map { a.getString(it) }.toSet()
            } ?: emptySet(), rows("postStrengthVideos").map { row -> PostStrengthVideoAttendance(
                row.getString("id"), row.getString("workoutId"), row.getString("videoId"), row.getString("title"),
                row.getString("date"), row.getLong("openedAt"), row.optLong("confirmedAt", 0L)) },
            rows("reelLibrary").map { t -> ReelWorkoutTemplate(t.getString("id"), t.getString("title"),
                t.getString("category"), if (t.isNull("minutes")) null else t.getInt("minutes"),
                t.getString("description"), t.getJSONArray("exercises").let { a ->
                    require(a.length() <= 30)
                    (0 until a.length()).map { i -> a.getJSONObject(i).let { e ->
                        PlannedExercise(e.getString("name"), e.getInt("sets"), e.getInt("reps"), e.getInt("restSeconds"))
                    } }
                }) })
        val data = if (!json.has("reelLibrary")) decoded.copy(reelLibrary = ReelWorkoutLibrary.fromOldPlans(decoded.plans)) else decoded
        ReelWorkoutLibrary.validate(data.reelLibrary)
        PostStrengthVideoAttendanceSupport.validate(data.postStrengthVideos)
        require(data.linkedActivities.keys.filter { it.startsWith(PostStrengthVideoAttendanceSupport.PREFIX) }
            .all { key -> data.postStrengthVideos.any { it.key == key && it.completed } })
        require(data.declinedAutoLinks.size <= 50_000 && data.declinedAutoLinks.all { it.length in 1..208 })
        require(data.declinedWatchRecords.size <= 50_000 && data.declinedWatchRecords.all { it.length in 1..500 })
        require(data.automaticWorkoutLinks.size <= 5000 && data.automaticWorkoutLinks.all { it in data.linkedWorkouts })
        require(data.availableExerciseLoads.size <= 5000)
        data.availableExerciseLoads.forEach { (name, loads) ->
            require(name.length in 1..120 && name == AvailableStrengthLoads.key(name) && loads.isNotEmpty() &&
                AvailableStrengthLoads.normalize(loads) == loads)
        }
        require(data.permanentSetCounts.size <= 5000 &&
            data.permanentSetCounts.map { it.copy(sets = 1) }.distinct().size == data.permanentSetCounts.size)
        data.permanentSetCounts.forEach { rule ->
            require(rule.title.length in 1..120 && rule.exerciseNames.size in 1..30 &&
                rule.exerciseNames.all { it.length in 1..120 } && rule.repetitions.size == rule.exerciseNames.size &&
                rule.repetitions.all { it in 1..100 } && rule.exerciseIndex in rule.exerciseNames.indices && rule.sets in 1..12)
        }
        require(data.goal in 1..7 && data.updated >= 0)
        require(data.goalMode in setOf("days", "minutes", "walks") && data.minuteGoal in 10..1500 && data.walkGoal in 1..21)
        require(data.healthUpdated >= 0 && data.readNote.length <= 2000)
        require(data.daily.size <= 400 && data.recovery.size <= 730)
        require(data.daily.map { it.date }.distinct().size == data.daily.size && data.recovery.map { it.date }.distinct().size == data.recovery.size)
        data.daily.forEach { LocalDate.parse(it.date); require((it.steps == null || it.steps in 0..1000000L) &&
            (it.sleepMinutes == null || it.sleepMinutes in 1..1440L) && it.readAt >= 0 && it.sources.length <= 2000)
            require((it.sleepStartMillis == null && it.sleepEndMillis == null) ||
                (it.sleepStartMillis != null && it.sleepEndMillis != null && it.sleepStartMillis >= 0 && it.sleepEndMillis > it.sleepStartMillis)) }
        data.recovery.forEach { LocalDate.parse(it.date); require(it.energy in 1..5 && it.fatigue in 1..5) }
        require(data.sets.map { it.id }.distinct().size == data.sets.size && data.plans.filter { it.sessionId.isNotBlank() }.map { it.sessionId }.distinct().size == data.plans.count { it.sessionId.isNotBlank() } && data.plans.filter { it.sessionId.isBlank() }.map { it.date }.distinct().size == data.plans.count { it.sessionId.isBlank() })
        require(data.history.map { it.id }.distinct().size == data.history.size)
        require(data.linkedActivities.size <= 5000 && data.linkedActivities.keys.all { it.isNotBlank() && it.length <= 200 } &&
            data.linkedActivities.values.all { it.isNotBlank() && it.length <= 500 } &&
            data.linkedActivities.values.distinct().size == data.linkedActivities.size)
        require(data.linkedWorkouts.size <= 5000 && data.linkedWorkouts.keys.all { it.isNotBlank() && it.length <= 200 } &&
            data.linkedWorkouts.values.all { it.isNotBlank() && it.length <= 500 } &&
            (data.linkedActivities.values + data.linkedWorkouts.values).let { it.distinct().size == it.size })
        data.sets.forEach { require(it.id.length in 1..200 && it.exercise.length in 1..120 && it.reps in 1..1000 && it.kg.isFinite() && it.kg in 0.0..2000.0 && it.time >= 0); LocalDate.parse(it.date) }
        data.plans.forEach { require(it.title.length in 1..120); LocalDate.parse(it.date); require(it.exercises.size <= 30); require(it.category.length in 1..80 && it.description.length <= 1000 && it.distanceRange.length <= 80); require(it.targetDistanceKm == null || (it.targetDistanceKm.isFinite() && it.targetDistanceKm > 0.0 && it.targetDistanceKm <= 1000.0)); require(it.targetMinutes == null || it.targetMinutes in 1..1440); it.exercises.forEach { e -> require(e.name.length in 1..120 && e.sets in 1..12 && e.reps in 1..100 && e.restSeconds in 10..3600) } }
        data.history.forEach { require(it.id.length in 1..500 && it.title.length in 1..200 && it.source.length <= 200)
            require(Instant.parse(it.end) > Instant.parse(it.start))
            require(it.activeKcal == null || it.activeKcal.isFinite() && it.activeKcal >= 0)
            require(it.distanceKm == null || it.distanceKm.isFinite() && it.distanceKm >= 0) }
        return data
    }
    fun read(context: Context) = decode(context.getSharedPreferences("FITMangoUsability", 0).getString(KEY, "").orEmpty())
    fun write(context: Context, data: SportsData) {
        val raw = encode(data); decode(raw)
        check(context.getSharedPreferences("FITMangoUsability", 0).edit().putString(KEY, raw).commit()) { "Nie udało się zapisać treningu." }
    }
}

data class RestTimer(val deadline: Long = 0, val paused: Long = 0) {
    fun seconds(now: Long) = ((if (deadline > 0) (deadline - now).coerceAtLeast(0) else paused.coerceAtLeast(0)) + 999) / 1000
    fun pause(now: Long) = RestTimer(paused = (deadline - now).coerceAtLeast(0))
    fun resume(now: Long) = if (paused > 0) RestTimer(now + paused) else this
    companion object { fun start(seconds: Int, now: Long): RestTimer { require(seconds in 10..3600); return RestTimer(now + seconds * 1000L) } }
}

/** Read-only achievement projection. Existing storage and backups remain unchanged. */
data class CompletedPlanAward(val id: String, val title: String, val completedAt: Long, val completed: Int, val total: Int)

object PlanAchievementSupport {
    fun awards(data: SportsData, sessions: List<WorkoutSession>,
        challenges: List<VideoChallenge>): List<CompletedPlanAward> {
        val video = challenges.filter { it.workouts.isNotEmpty() && it.workouts.all { w -> w.completedAt > 0L } }
            .map { c -> CompletedPlanAward("video:" + c.id, c.title,
                c.workouts.maxOf { it.completedAt }, c.workouts.size, c.workouts.size) }
        // Group scheduled strength days by plan title. A multi-day cycle earns
        // one medal only after every scheduled day has a matching finished session.
        val strength = data.plans.filter { !it.rest && it.exercises.isNotEmpty() }
            .groupBy { it.title.trim().lowercase(java.util.Locale.ROOT) }
            .values.mapNotNull { days ->
                val uniqueDays = days.distinctBy { it.date }
                val matches = uniqueDays.map { day ->
                    sessions.filter { it.ended > 0L && it.date == day.date &&
                        it.title.equals(day.title, ignoreCase = true) }
                        .maxByOrNull { it.ended }
                }
                if (matches.any { it == null }) null else {
                    val completed = matches.filterNotNull()
                    CompletedPlanAward("strength:" + days.first().title + ":" +
                        uniqueDays.minOf { it.date }, days.first().title,
                        completed.maxOf { it.ended }, uniqueDays.size, uniqueDays.size)
                }
            }
        return (video + strength).sortedByDescending { it.completedAt }
    }
}

/** Conservative local coaching suggestions. Never modifies saved workout history. */
data class MangoLoadSuggestion(val exercise: String, val previousKg: Double, val suggestedKg: Double,
    val explanation: String)

object MangoTrainingCoach {
    fun suggestions(sessions: List<WorkoutSession>): List<MangoLoadSuggestion> {
        val finished = sessions.filter { it.ended > 0L }.sortedBy { it.ended }
        return finished.flatMap { session ->
            session.entries.filter { it.done && it.kg > 0.0 }.map { session to it }
        }.groupBy { (_, entry) -> entry.exercise.trim().lowercase(java.util.Locale.ROOT) }
            .values.mapNotNull { group ->
                val last = group.lastOrNull() ?: return@mapNotNull null
                val latestSession = last.first
                val latest = last.second
                val sameSession = group.filter { it.first.id == latestSession.id }
                val completedAll = latestSession.entries.filter { it.exercise.equals(latest.exercise, true) }
                    .all { it.done }
                val suggested = when {
                    latestSession.effort >= 8 -> latest.kg
                    completedAll && sameSession.isNotEmpty() && latestSession.effort in 1..6 ->
                        (latest.kg + if (latest.kg >= 20.0) 2.5 else 1.0).coerceAtMost(2000.0)
                    else -> latest.kg
                }
                MangoLoadSuggestion(latest.exercise, latest.kg, suggested,
                    if (suggested > latest.kg) "Propozycja niewielkiej progresji po lekkiej sesji"
                    else "Utrzymaj ciężar; priorytetem jest technika i regeneracja")
            }.sortedBy { it.exercise }
    }
}

/** Conservative load recommendations requiring repeat evidence, with no automatic history changes. */
object MangoProgressiveOverload {
    fun suggestions(sessions: List<WorkoutSession>): List<MangoLoadSuggestion> {
        val completed = sessions.filter { it.ended > 0L && it.effort in 1..10 }
            .sortedBy { it.ended }
        val groups = completed.flatMap { session ->
            session.entries.groupBy { it.exercise.trim().lowercase(java.util.Locale.ROOT) }
                .map { (key, entries) -> Triple(key, session, entries) }
        }.groupBy { it.first }
        return groups.values.mapNotNull { records ->
            val recent = records.takeLast(3)
            val last = recent.lastOrNull() ?: return@mapNotNull null
            val entries = last.third
            val lastKg = entries.filter { it.done && it.kg > 0 }.map { it.kg }
                .takeIf { it.isNotEmpty() }?.minOrNull() ?: return@mapNotNull null
            val distinctRecentDays = recent.takeLast(2).map { it.second.date }.distinct().size == 2
            val easyAndComplete = recent.size >= 2 && distinctRecentDays &&
                recent.takeLast(2).all { (_, session, sets) ->
                session.effort in 1..6 && sets.isNotEmpty() &&
                    sets.all { it.done && it.kg > 0 && it.reps > 0 } &&
                    sets.minOf { it.kg } >= lastKg * 0.95
            }
            val hardOrIncomplete = last.second.effort >= 8 || entries.any { !it.done }
            val step = if (lastKg >= 20.0) 2.5 else 1.0
            val proposed = if (easyAndComplete && !hardOrIncomplete)
                lastKg + step else lastKg
            val reason = when {
                hardOrIncomplete -> "Bez zwiększania: wysoki wysiłek lub nieukończone serie"
                recent.size < 2 -> "Zbierz dane z co najmniej dwóch ukończonych sesji"
                easyAndComplete -> "Dwie lekkie, ukończone sesje — rozważ mały wzrost ciężaru"
                else -> "Utrzymaj ciężar i obserwuj regenerację oraz technikę"
            }
            MangoLoadSuggestion(entries.first().exercise, lastKg, proposed, reason)
        }.sortedBy { it.exercise }
    }
}
