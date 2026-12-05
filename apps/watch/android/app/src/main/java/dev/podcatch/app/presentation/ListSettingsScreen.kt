package dev.podcatch.app.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import dev.podcatch.app.data.EpisodeListSort
import dev.podcatch.app.data.EpisodeSort

/** Options for the episode list. Opened from the gear button at the end of that list. */
@Composable
fun ListSettingsScreen(onBack: () -> Unit) {
    val current by EpisodeListSort.sort.collectAsState()
    val listState = rememberScalingLazyListState()

    // Draws its own scroll bar: the app Scaffold's indicator follows the episode list only.
    Box(modifier = Modifier.fillMaxSize()) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                // Same reserve for the clock as the episode list.
                top = 32.dp * LocalDensity.current.fontScale,
                start = 8.dp,
                end = 8.dp,
            ),
        ) {
            item { ListHeader { Text("Sort episodes") } }
            items(EpisodeSort.entries) { sort ->
                Chip(
                    onClick = {
                        EpisodeListSort.set(sort)
                        onBack()
                    },
                    label = { Text(sort.label) },
                    icon = if (sort == current) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                            )
                        }
                    } else {
                        null
                    },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        PositionIndicator(scalingLazyListState = listState)
    }
}
