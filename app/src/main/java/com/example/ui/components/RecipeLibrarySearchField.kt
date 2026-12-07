package com.example.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.Cream
import com.example.ui.theme.JuicyOrange
import com.example.ui.theme.MangoYellow
import com.example.ui.theme.MutedSurface1
import com.example.ui.theme.WarmBrown

@Composable
internal fun RecipeLibrarySearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().testTag("recipes_search_input"),
        placeholder = { Text("Np. obiad do 30 min, do 500 kcal", color = Cream.copy(alpha = 0.5f)) },
        leadingIcon = { FitMangoIcon(Icons.Outlined.Search, contentDescription = null, tint = MangoYellow) },
        trailingIcon = { RecipeVoiceSearchButton(onQueryChange) },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = JuicyOrange,
            unfocusedBorderColor = WarmBrown.copy(alpha = 0.5f),
            focusedContainerColor = MutedSurface1,
            unfocusedContainerColor = MutedSurface1,
            focusedTextColor = Cream,
            unfocusedTextColor = Cream,
        ),
    )
}
