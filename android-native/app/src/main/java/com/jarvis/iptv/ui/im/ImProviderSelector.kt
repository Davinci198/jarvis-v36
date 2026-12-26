package com.jarvis.iptv.ui.im

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        providers.forEach { provider ->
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
            CircularProgressIndicator(
                color = ImColors.Accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp).align(Alignment.CenterVertically),
            )
        }
    }
}