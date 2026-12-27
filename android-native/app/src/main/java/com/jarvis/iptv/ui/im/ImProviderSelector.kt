package com.jarvis.iptv.ui.im

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarvis.iptv.data.model.SavedList

@Composable
internal fun ImProviderSelector(
    providers: List<SavedList>,
    selectedId: String?,
    focusedId: String?,
    loading: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (providers.size < 2) return
    val listState = rememberLazyListState()
    val focusedIndex = providers.indexOfFirst { it.id == focusedId }
    LaunchedEffect(focusedIndex, providers.size) {
        if (focusedIndex >= 0) listState.animateScrollToItem(focusedIndex)
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(providers, key = { it.id }) { provider ->
            ImPill(
                text = provider.name,
                selected = provider.id == selectedId,
                focused = provider.id == focusedId,
                onClick = {
                    if (!loading && provider.id != selectedId) onSelect(provider.id)
                },
                height = 32.dp,
                textSize = 11,
                modifier = Modifier.widthIn(max = 180.dp),
            )
        }
        if (loading) {
            item {
                CircularProgressIndicator(
                    color = ImColors.Accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}