package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.RecipeLibrarySource

private val librarySourceFilters = listOf(
    RecipeLibrarySource.ALL, RecipeLibrarySource.INSTAGRAM, RecipeLibrarySource.COOKIDOO,
)

@Composable
internal fun RecipeLibrarySourceChips(
    selected: RecipeLibrarySource,
    onSelect: (RecipeLibrarySource) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text("Źródło przepisu", style = MaterialTheme.typography.labelMedium)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().testTag("recipe_source_categories"),
        ) {
            items(librarySourceFilters, key = { it.name }) { source ->
                FilterChip(
                    selected = source == selected,
                    onClick = { onSelect(source) },
                    label = { Text(source.label) },
                    modifier = Modifier.testTag("recipe_source_${source.name}"),
                )
            }
        }
    }
}
