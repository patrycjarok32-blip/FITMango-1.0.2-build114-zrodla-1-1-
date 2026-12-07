package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.viewmodel.*

private val RewardInk = Color(0xFF43235E)
private val RewardMuted = Color(0xFF625573)
private val RewardAccent = Color(0xFF8641B2)
private val RewardBackground = Color(0xFFFFFAF4)

@Composable
internal fun MangoRewardsPanel(
    finishedCount: Int,
    planCount: Int,
    legacyBadges: MangoLegacyBadges,
    weeklyProgress: Pair<Int, Int>,
    weeklyUnit: String,
    activityHighlights: List<String>,
    onGoal: () -> Unit,
    onChanged: () -> Unit,
    celebration: MangoBadgeCelebration? = null,
    claimCelebration: (Long) -> Boolean = { false },
) {
    val context = LocalContext.current
    var state by remember(context) { mutableStateOf(MangoRewardShop.load(context)) }
    var showWardrobe by rememberSaveable { mutableStateOf(false) }
    var showRules by rememberSaveable { mutableStateOf(false) }
    var showBadges by rememberSaveable { mutableStateOf(false) }
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf("") }
    val points = MangoDailyTools.rewardPoints(finishedCount, planCount)
    val balance = MangoRewardShop.balance(points, state)
    val nextOutfit = MangoRewardProgress.nextOutfit(state)
    val equipped = MangoRewardShop.catalog.first { it.id == state.equipped }
    val milestones = MangoRewardProgress.milestones
    val badgeCount = milestones.count { it.sessions <= finishedCount } + planCount +
        (if (legacyBadges.regularity) 1 else 0) + (if (legacyBadges.strength) 1 else 0)

    fun equip(id: String) {
        // Recheck the live balance before writing; choosing an owned outfit costs nothing.
        val latest = MangoRewardShop.load(context)
        val updated = MangoRewardShop.purchase(latest, id, points)
        if (updated == null) {
            state = latest
            feedback = "Za mało punktów na ten strój."
            return
        }
        MangoRewardShop.save(context, updated)
        state = updated
        feedback = "Założono: ${MangoRewardShop.catalog.first { it.id == id }.title}"
        onChanged()
    }

    val reduceMotion = LocalReducedMangoMotion.current
    val hop = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var announcement by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(celebration?.id) {
        val event = celebration ?: return@LaunchedEffect
        if (claimCelebration(event.id)) {
            // Claim before playing to avoid replay if the panel is closed during the animation.
            scope.launch {
                announcement = event.titles
                if (!reduceMotion) {
                    hop.snapTo(0f)
                    hop.animateTo(1f, tween(160))
                    hop.animateTo(0f, tween(220))
                }
                delay(1100)
                announcement = emptyList()
            }
        }
    }
    RewardCard(Color(0xFFF2EAFB)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FitMangoAssetIcon(R.drawable.fit_mango_medal_mascot,
                modifier = Modifier.size(52.dp).graphicsLayer {
                    val amount = if (reduceMotion) 0f else hop.value
                    translationY = -7.dp.toPx() * amount
                    scaleX = 1f + amount * .08f
                    scaleY = scaleX
                })
            Column {
                RewardTitle("Nagrody Mango")
                Text("Poziom ${points / 100 + 1} • $points pkt zdobytych", color = RewardInk)
            }
        }
        if (announcement.isNotEmpty()) {
            Text("Nowa odznaka: " + announcement.joinToString(" · "), color = RewardInk,
                modifier = Modifier.testTag("mango_badge_celebration").semantics { liveRegion = LiveRegionMode.Polite })
        }
        RewardMeter((points % 100) / 100f)
        Text("Do następnego poziomu: ${MangoRewardProgress.pointsToNextLevel(points)} pkt", color = RewardMuted)
        Text("$balance pkt do wydania", fontWeight = FontWeight.Bold, color = RewardInk)
        Text("${equipped.icon} Noszone: ${equipped.title}", color = RewardInk)
        nextOutfit?.let {
            val missing = MangoRewardProgress.missingFor(it, balance)
            Text(if (missing == 0) "Możesz odblokować: ${it.title}"
                else "Do ${it.title}: $missing pkt", color = RewardMuted)
        }
        if (nextOutfit == null) Text("Masz już wszystkie stroje.", color = RewardMuted)
        TextButton(onClick = { showRules = !showRules }) {
            Text(if (showRules) "Zwiń zasady" else "Jak zdobywam punkty?")
        }
        if (showRules) {
            Text("10 pkt za ukończoną sesję siłową i 50 pkt za ukończony plan. Stroje są kosmetyczne.",
                color = RewardMuted)
            Text("Wydano: ${MangoRewardShop.spent(state)} pkt. Zakup nie obniża poziomu.",
                color = RewardMuted)
        }
    }

    val (done, configuredTarget) = weeklyProgress
    val target = configuredTarget.coerceAtLeast(1)
    RewardCard {
        RewardTitle("Twój cel na ten tydzień")
        Text("$done / $target $weeklyUnit", color = RewardInk)
        RewardMeter((done.toFloat() / target).coerceIn(0f, 1f))
        Text(
            when {
                done >= target -> "Cel osiągnięty ✓ Nie musisz dokładać treningu."
                done > 0 -> "Zapisany ruch się liczy. Odpoczynek też ma swoje miejsce."
                else -> "Zacznij, kiedy Ci pasuje. Nowy tydzień nie zabiera nagród."
            }, color = RewardMuted,
        )
        if (activityHighlights.isNotEmpty()) {
            Text("Twój zapisany ruch: " + activityHighlights.joinToString(" · "), color = RewardInk)
        }
        TextButton(onClick = onGoal) { Text("Zmień cel tygodniowy") }
    }

    RewardCard(Color(0xFFFFE7C7)) {
        RewardTitle("Moje osiągnięcia")
        Text("Zdobyte odznaki: $badgeCount • Treningi siłowe: $finishedCount", color = RewardInk)
        val next = MangoRewardProgress.nextMilestone(finishedCount)
        if (next != null) {
            Text("Następna odznaka: ${next.title}", fontWeight = FontWeight.SemiBold, color = RewardInk)
            RewardMeter((finishedCount.toFloat() / next.sessions).coerceIn(0f, 1f))
            Text("$finishedCount / ${next.sessions} treningów siłowych", color = RewardMuted)
        } else {
            Text("Kolekcja odznak za liczbę treningów jest kompletna.", color = RewardMuted)
        }
        TextButton(onClick = { showBadges = !showBadges }) {
            Text(if (showBadges) "Zwiń odznaki" else "Pokaż wszystkie odznaki")
        }
        if (showBadges) {
            milestones.forEach { badge ->
                val unlocked = badge.sessions <= finishedCount
                Text("${if (unlocked) badge.icon else "○"} ${badge.title} · ${if (unlocked) "Zdobyta ✓" else "$finishedCount / ${badge.sessions}"}",
                    color = if (unlocked) RewardInk else RewardMuted)
            }
            Text(if (legacyBadges.regularity) "🏅 Regularność · Zdobyta ✓"
                else "○ Regularność · 3 sesje siłowe w dowolnym tygodniu", color = RewardInk)
            Text(if (legacyBadges.strength) "🏋️ Progres siłowy · Zdobyta ✓"
                else "○ Progres siłowy", color = RewardInk)
        }
    }

    RewardCard {
        RewardTitle("Garderoba Mango")
        Text("Stroje są opcjonalne. Możesz wrócić do wcześniej zdobytych.", color = RewardMuted)
        TextButton(
            onClick = { showWardrobe = !showWardrobe },
            modifier = Modifier.testTag("mango_wardrobe_toggle"),
        ) { Text(if (showWardrobe) "Zwiń garderobę" else "Otwórz garderobę") }
        if (showWardrobe) {
            MangoRewardShop.catalog.forEach { reward ->
                val isEquipped = reward.id == state.equipped
                val owned = reward.price == 0 || reward.id in state.purchased
                val missing = MangoRewardProgress.missingFor(reward, balance)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${reward.icon} ${reward.title}", fontWeight = FontWeight.SemiBold, color = RewardInk)
                        Text(when {
                            isEquipped -> "Noszone ✓"
                            owned -> "W garderobie"
                            missing > 0 -> "${reward.price} pkt • brakuje $missing pkt"
                            else -> "${reward.price} pkt"
                        }, color = RewardMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!isEquipped && (owned || missing == 0)) {
                        TextButton(
                            onClick = { if (owned) equip(reward.id) else pendingId = reward.id },
                            modifier = Modifier.testTag("mango_wardrobe_${reward.id}"),
                        ) { Text(if (owned) "Załóż" else "Odblokuj") }
                    }
                }
            }
        }
        if (feedback.isNotBlank()) {
            Text(feedback, color = RewardInk, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }

    MangoRewardShop.catalog.firstOrNull { it.id == pendingId }?.let { reward ->
        AlertDialog(
            onDismissRequest = { pendingId = null },
            title = { Text("Odblokować strój?") },
            text = { Text("${reward.title} kosztuje ${reward.price} pkt. Po zakupie automatycznie go założysz.") },
            confirmButton = { TextButton(onClick = { pendingId = null; equip(reward.id) },
                modifier = Modifier.testTag("mango_wardrobe_confirm")) { Text("Odblokuj") } },
            dismissButton = { TextButton(onClick = { pendingId = null }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun RewardCard(background: Color = RewardBackground, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = background),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun RewardTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = RewardInk)
}

@Composable
private fun RewardMeter(fraction: Float) {
    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth(), color = RewardAccent)
}
