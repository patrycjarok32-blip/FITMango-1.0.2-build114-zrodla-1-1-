package com.example.ui.screens

import com.example.ui.components.FitMangoIcon as Icon

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.ChatRecipeSuggestion
import com.example.viewmodel.ChatRecipeSupport
import com.example.viewmodel.DietaViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCoachScreen(
    viewModel: DietaViewModel,
    initialDraft: String = "",
    onInitialDraftConsumed: () -> Unit = {},
    onBackToMealPlan: (() -> Unit)? = null,
    onEffects: () -> Unit = {},
    onBackToSport: (() -> Unit)? = null,
) {
    AiCoachScreenContent(
        viewModel = viewModel,
        mangoOnline = com.example.ui.components.rememberMangoOnline(),
        initialDraft = initialDraft,
        onInitialDraftConsumed = onInitialDraftConsumed,
        onBackToMealPlan = onBackToMealPlan,
        onEffects = onEffects,
        onBackToSport = onBackToSport
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiCoachScreenContent(
    viewModel: DietaViewModel,
    mangoOnline: Boolean,
    initialDraft: String = "",
    onInitialDraftConsumed: () -> Unit = {},
    onBackToMealPlan: (() -> Unit)? = null,
    onEffects: () -> Unit = {},
    onBackToSport: (() -> Unit)? = null,
) {
    val messages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isLoading by viewModel.isChatLoading.collectAsStateWithLifecycle()
    val retryPrompt by viewModel.chatRetryPrompt.collectAsStateWithLifecycle()
    val chatListState = rememberLazyListState()
    LaunchedEffect(messages.size, isLoading, retryPrompt) {
        if (messages.isNotEmpty()) {
            chatListState.scrollToItem(messages.lastIndex + if (isLoading || retryPrompt != null) 1 else 0)
        }
    }
    var selectedRecipe by remember { mutableStateOf<ChatRecipeSuggestion?>(null) }
    var savedFeedback by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                actions = { IconButton(onClick = onEffects) { Icon(Icons.Default.TrendingUp, "Efekty i analiza") } },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FitMangoAssetIcon(com.example.R.drawable.fit_icon_ai, modifier = Modifier.size(34.dp))
                        Column {
                            Text("Centrum Mango AI", fontWeight = FontWeight.Black, fontSize = 16.sp, color = Cream)
                            Text("Żywienie • trening • regeneracja ✦", fontSize = 10.sp, color = GoldAccent)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkBackground,
                    titleContentColor = Cream
                )
            )
        },
        bottomBar = {
            ChatComposer(
                isLoading = isLoading || !mangoOnline,
                initialDraft = initialDraft,
                onInitialDraftConsumed = onInitialDraftConsumed,
                onCancel = if (isLoading) viewModel::cancelChatRequest else null,
            ) { if (mangoOnline) viewModel.sendChatMessage(it) }
        },
        containerColor = DarkBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(DarkBackground, MangoPremiumGlow.copy(alpha = 0.20f), DarkBackground)
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SuccessFeedback(savedFeedback, "Zapisano przepis")
            onBackToMealPlan?.let { goBack ->
                TextButton(onClick = goBack, modifier = Modifier.testTag("ai_back_to_meal_plan")) {
                    Text("← Wróć do Jadłospisu")
                }
            }
            onBackToSport?.let { goBack ->
                TextButton(onClick = goBack, modifier = Modifier.testTag("ai_back_to_sport")) {
                    Text("← Wróć do treningu")
                }
            }
            if (!mangoOnline) {
                Text("📴 Offline: rozmowa z Gemini jest wstrzymana. Twoje zapisane dane pozostają dostępne.",
                    color = GoldAccent, style = MaterialTheme.typography.bodyMedium)
            }
            Text("W jednym miejscu możesz zapytać o posiłki, trening, regenerację i postępy. " +
                "Wskazówki nie zmieniają automatycznie Twoich zapisanych danych.",
                color = Cream, style = MaterialTheme.typography.bodySmall)
            Text("Szybkie funkcje Mango AI", color = GoldAccent,
                style = MaterialTheme.typography.labelMedium)
            androidx.compose.foundation.lazy.LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    AssistChip(enabled = !isLoading, onClick = {
                        viewModel.suggestSavedMealsToday()
                    }, label = { Text("🥗 Pomysły na dziś") })
                }
                item {
                    AssistChip(enabled = !isLoading && mangoOnline, onClick = {
                        viewModel.sendChatMessage("Na podstawie dostępnych zapisów zaproponuj maksymalnie 3 praktyczne priorytety na tydzień: posiłki, trening i odpoczynek. Nie zgaduj brakujących danych, nie zmieniaj planu.")
                    }, label = { Text("🗓️ Plan tygodnia") })
                }
                item {
                    AssistChip(enabled = !isLoading && mangoOnline, onClick = {
                        viewModel.sendChatMessage("Na podstawie dostępnych danych podaj krótko najważniejszą wskazówkę treningową. Jeśli brak danych o konkretnym ćwiczeniu, skieruj mnie do Mango Trenera przy ćwiczeniu zamiast ankiety. Nie proponuj zmiany ciężaru bez porównywalnej historii i nie zmieniaj planu.")
                    }, label = { Text("🏋️ Trener Mango") })
                }
                item {
                    AssistChip(enabled = !isLoading && mangoOnline, onClick = {
                        viewModel.sendChatMessage("Zaproponuj posiłki z produktów, które mam w lodówce. Najpierw poproś o listę produktów i ilości; podaj też brakujące składniki do zakupów.")
                    }, label = { Text("🥕 Moja lodówka") })
                }
                item {
                    AssistChip(enabled = !isLoading && mangoOnline, onClick = {
                        viewModel.sendChatMessage("Chcę rozpoznać posiłek ze zdjęcia i poprawić wielkości porcji. Jeżeli nie masz dostępu do obrazu, powiedz to wyraźnie i poproś o składniki oraz gramatury. Nie wymyślaj dokładnych kalorii bez danych.")
                    }, label = { Text("📸 Skan posiłku 2.0") })
                }
                item {
                    AssistChip(enabled = !isLoading && mangoOnline, onClick = {
                        viewModel.sendChatMessage("Pomóż wybrać zamiennik posiłku o zbliżonej kaloryczności. Wykorzystaj dostępne zapisy; jeśli brakuje składników lub makro, nie zgaduj i wskaż istniejącą opcję dopasowania w Jadłospisie. Nie zmieniaj jadłospisu bez potwierdzenia.")
                    }, label = { Text("🔁 Zamienniki posiłków") })
                }
                item {
                    AssistChip(enabled = !isLoading && mangoOnline, onClick = {
                        viewModel.sendChatMessage("FITMANGO_FULL_ANALYSIS: Pomóż zinterpretować mój tydzień: jedzenie, trening, sen i regeneracja. Oddziel dostępne fakty od brakujących danych. Nie zakładaj dostępu do brakujących pomiarów. Maksymalnie trzy priorytety, bez powtarzania statystyk i bez zbędnych pytań.")
                    }, label = { Text("📈 Wspólna analiza") })
                }
                item {
                    AssistChip(enabled = !isLoading && mangoOnline, onClick = onEffects,
                        label = { Text("📊 Analiza tygodnia") })
                }
            }

            LazyColumn(
                state = chatListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("chat_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                reverseLayout = false
            ) {
                items(messages) { msg ->
                    val isUser = msg.role == "user"
                    val recipes = remember(msg.content, isUser, msg.savedMeal) {
                        if (isUser || msg.savedMeal != null) emptyList() else ChatRecipeSupport.suggestions(msg.content)
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                    ) {
                        Surface(
                            modifier = Modifier
                                .widthIn(max = 280.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 20.dp,
                                        topEnd = 20.dp,
                                        bottomStart = if (isUser) 20.dp else 4.dp,
                                        bottomEnd = if (isUser) 4.dp else 20.dp
                                    )
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isUser) MangoYellow.copy(alpha = 0.3f) else WarmBrown.copy(alpha = 0.3f),
                                    shape = RoundedCornerShape(
                                        topStart = 20.dp,
                                        topEnd = 20.dp,
                                        bottomStart = if (isUser) 20.dp else 4.dp,
                                        bottomEnd = if (isUser) 4.dp else 20.dp
                                    )
                                ),
                            color = if (isUser) JuicyOrange else MutedSurface2
                        ) {
                            Column {
                            Text(
                                text = msg.content,
                                modifier = Modifier.padding(14.dp),
                                color = if (isUser) DarkBackground else Cream,
                                fontSize = 14.sp,
                                fontWeight = if (isUser) FontWeight.Bold else FontWeight.Normal
                            )
                            msg.savedMeal?.let { meal ->
                                var saving by remember(meal) { mutableStateOf(false) }
                                var saved by remember(meal) { mutableStateOf(false) }
                                var error by remember(meal) { mutableStateOf<String?>(null) }
                                TextButton(enabled = !saving && !saved, onClick = {
                                    saving = true; error = null
                                    viewModel.addChatSavedMeal(meal) { result ->
                                        saving = false; error = result; saved = result == null
                                        if (saved) savedFeedback++
                                    }
                                }) { Text(if (saved) "Dodano do jadłospisu" else if (saving) "Zapisywanie…" else "Dodaj do jadłospisu →") }
                                error?.let { Text(it, modifier = Modifier.padding(12.dp)) }
                            }
                            recipes.forEach { suggestion ->
                                TextButton(onClick = { selectedRecipe = suggestion }) {
                                    val label = suggestion.mealSlot?.let { "$it: " }.orEmpty()
                                    Text("Dodaj: $label${suggestion.recipe.title}")
                                }
                            }
                            }
                        }
                    }
                }
                if (isLoading) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = OrangeInk)
                            Text("Mango AI przygotowuje odpowiedź…", fontSize = 12.sp, color = GoldAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (retryPrompt != null) {
                    item {
                        TextButton(
                            enabled = mangoOnline,
                            onClick = viewModel::retryChatRequest,
                            modifier = Modifier.testTag("chat_retry")
                        ) { Text("Ponów ostatnie pytanie") }
                    }
                }
            }
        }
    }
    selectedRecipe?.let { suggestion ->
        key(suggestion) {
            ChatRecipeDialog(suggestion, viewModel, onDismiss = { selectedRecipe = null },
                onSaved = { selectedRecipe = null; savedFeedback++ })
        }
    }
}

@Composable
internal fun ChatComposer(
    isLoading: Boolean,
    initialDraft: String = "",
    onInitialDraftConsumed: () -> Unit = {},
    onCancel: (() -> Unit)? = null,
    onSend: (String) -> Unit,
) {
    var inputMessage by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    LaunchedEffect(initialDraft) {
        if (initialDraft.isNotBlank()) {
            inputMessage = initialDraft
            onInitialDraftConsumed()
        }
    }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = DarkBackground,
                tonalElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputMessage,
                        onValueChange = { inputMessage = it },
                        modifier = Modifier.weight(1f).testTag("chat_message_input"),
                        placeholder = { Text("Zapytaj o dietę, przepisy, kalorie...", color = Cream.copy(alpha = 0.4f)) },
                        trailingIcon = {
                            AiChatVoiceButton { spoken ->
                                inputMessage = if (inputMessage.isBlank()) spoken
                                    else "${inputMessage.trimEnd()} $spoken"
                            }
                        },
                        maxLines = 3,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JuicyOrange,
                            unfocusedBorderColor = WarmBrown,
                            focusedContainerColor = MutedSurface1,
                            unfocusedContainerColor = MutedSurface1,
                            focusedTextColor = Cream,
                            unfocusedTextColor = Cream
                        )
                    )
                    if (onCancel != null) {
                        TextButton(onClick = onCancel, modifier = Modifier.testTag("chat_cancel")) {
                            Text("Przerwij")
                        }
                    } else IconButton(
                        enabled = !isLoading,
                        onClick = {
                            if (inputMessage.isNotBlank()) {
                                onSend(inputMessage)
                                inputMessage = ""
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Brush.radialGradient(listOf(MangoYellow, JuicyOrange)))
                            .pressScaleEffect()
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Wyślij", tint = Cream, modifier = Modifier.size(20.dp))
                    }
                }
            }
}
