package com.jarvis.iptv.ui.im

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.ui.JarvisUiState

/** Context for the long-press channel menu. [listId] owns [channel]; [categoryId] is set in categories. */
data class ChannelMenuTarget(
    val channel: Channel,
    val listId: String,
    val categoryId: String? = null,
    val refListId: String? = null,
)

enum class ImChannelMenuStage { MENU, CATEGORIES }

private enum class ChannelMenuAction {
    TOGGLE_FAVORITE,
    ADD_SHORTCUT,
    HIDE,
    REMOVE_FROM_CATEGORY,
    OPEN_CATEGORIES,
    NEW_CATEGORY,
    TOGGLE_CATEGORY,
    BACK_TO_MENU,
}

private data class ChannelMenuRow(
    val action: ChannelMenuAction,
    val label: String,
    val categoryId: String? = null,
    val checked: Boolean? = null,
    val iconRes: Int? = null,
)

@Composable
internal fun ImChannelMenuDialog(
    target: ChannelMenuTarget,
    ui: JarvisUiState,
    stage: ImChannelMenuStage,
    onStageChange: (ImChannelMenuStage) -> Unit,
    onToggleFavorite: () -> Unit,
    onAddShortcut: () -> Unit,
    onHide: () -> Unit,
    onToggleCategory: (String) -> Unit,
    onCreateCategory: () -> Unit,
    onRemoveFromCategory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val rootFocus = remember { FocusRequester() }
    var focusIndex by remember { mutableIntStateOf(0) }
    var centerDownSeen by remember { mutableStateOf(false) }
    val belongsToCurrent = ui.source.currentListId != null && target.listId == ui.source.currentListId
    val isFavorite = belongsToCurrent && target.channel.id in ui.source.favorites
    val menuHint = stringResource(R.string.im_channel_menu_hint)
    val categoriesHint = stringResource(R.string.im_channel_categories_hint)

    val favoriteLabel = stringResource(
        if (isFavorite) R.string.im_remove_from_favorites else R.string.im_add_to_favorites,
    )
    val addShortcutLabel = stringResource(R.string.im_channel_add_shortcut)
    val hideLabel = stringResource(R.string.im_channel_hide)
    val removeFromCategoryLabel = stringResource(R.string.im_channel_remove_category)
    val categoriesLabel = stringResource(R.string.im_channel_categories)
    val newCategoryLabel = stringResource(R.string.im_category_new)
    val backLabel = stringResource(R.string.im_back)
    val rows: List<ChannelMenuRow> = when (stage) {
        ImChannelMenuStage.MENU -> {
            val list = mutableListOf<ChannelMenuRow>()
            if (belongsToCurrent) {
                list += ChannelMenuRow(
                    action = ChannelMenuAction.TOGGLE_FAVORITE,
                    label = favoriteLabel,
                    iconRes = R.drawable.ic_star_menu,
                )
                list += ChannelMenuRow(
                    action = ChannelMenuAction.HIDE,
                    label = hideLabel,
                    iconRes = R.drawable.ic_close_menu,
                )
            }
            list += ChannelMenuRow(
                action = ChannelMenuAction.ADD_SHORTCUT,
                label = addShortcutLabel,
                iconRes = R.drawable.ic_live_tv,
            )
            if (target.categoryId != null) {
                list += ChannelMenuRow(
                    action = ChannelMenuAction.REMOVE_FROM_CATEGORY,
                    label = removeFromCategoryLabel,
                    iconRes = R.drawable.ic_close_menu,
                )
            }
            list += ChannelMenuRow(
                action = ChannelMenuAction.OPEN_CATEGORIES,
                label = categoriesLabel,
                iconRes = R.drawable.ic_playlist,
            )
            list
        }

        ImChannelMenuStage.CATEGORIES -> {
            val list = mutableListOf<ChannelMenuRow>()
            val refListId = target.refListId
            list += ChannelMenuRow(
                action = ChannelMenuAction.NEW_CATEGORY,
                label = newCategoryLabel,
                iconRes = R.drawable.ic_playlist,
            )
            ui.source.customCategories.forEach { category ->
                val checked = category.entries.any {
                    it.channelId == target.channel.id && (
                        it.listId == target.listId ||
                            (refListId != null && it.listId == refListId)
                        )
                }
                list += ChannelMenuRow(
                    action = ChannelMenuAction.TOGGLE_CATEGORY,
                    label = category.name,
                    categoryId = category.id,
                    checked = checked,
                )
            }
            list += ChannelMenuRow(
                action = ChannelMenuAction.BACK_TO_MENU,
                label = backLabel,
            )
            list
        }
    }
    val safeIndex = focusIndex.coerceIn(0, (rows.lastIndex).coerceAtLeast(0))
    val listState = rememberLazyListState()
    LaunchedEffect(safeIndex, rows.size) {
        val visible = listState.layoutInfo.visibleItemsInfo
        if (rows.isNotEmpty() && visible.isNotEmpty()) {
            val first = visible.first().index
            val last = visible.last().index
            when {
                safeIndex < first -> listState.animateScrollToItem(safeIndex)
                safeIndex > last -> listState.animateScrollToItem((safeIndex - 2).coerceAtLeast(0))
            }
        }
    }

    LaunchedEffect(stage) {
        focusIndex = 0
    }
    LaunchedEffect(rows.size) {
        if (focusIndex > rows.lastIndex) focusIndex = rows.lastIndex.coerceAtLeast(0)
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocus.requestFocus() }
    }

    fun runAction(row: ChannelMenuRow) {
        when (row.action) {
            ChannelMenuAction.TOGGLE_FAVORITE -> onToggleFavorite()
            ChannelMenuAction.ADD_SHORTCUT -> onAddShortcut()
            ChannelMenuAction.HIDE -> onHide()
            ChannelMenuAction.REMOVE_FROM_CATEGORY -> onRemoveFromCategory()
            ChannelMenuAction.OPEN_CATEGORIES -> onStageChange(ImChannelMenuStage.CATEGORIES)
            ChannelMenuAction.NEW_CATEGORY -> onCreateCategory()
            ChannelMenuAction.TOGGLE_CATEGORY -> row.categoryId?.let(onToggleCategory)
            ChannelMenuAction.BACK_TO_MENU -> onStageChange(ImChannelMenuStage.MENU)
        }
    }

    fun activate(index: Int) {
        val row = rows.getOrNull(index) ?: return
        focusIndex = index.coerceAtLeast(0)
        runAction(row)
    }

    fun back() {
        if (stage == ImChannelMenuStage.CATEGORIES) {
            onStageChange(ImChannelMenuStage.MENU)
        } else {
            onDismiss()
        }
    }

    PhoneRemoteDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ImColors.Scrim)
                .focusRequester(rootFocus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    val action = native.action
                    val key = when (native.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> "UP"
                        KeyEvent.KEYCODE_DPAD_DOWN -> "DOWN"
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> "CENTER"

                        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> "BACK"
                        else -> null
                    } ?: return@onPreviewKeyEvent false
                    when (key) {
                        "UP" -> if (action == KeyEvent.ACTION_DOWN && safeIndex > 0) focusIndex = safeIndex - 1
                        "DOWN" -> if (action == KeyEvent.ACTION_DOWN && safeIndex < rows.lastIndex) {
                            focusIndex = safeIndex + 1
                        }

                        "CENTER" -> if (action == KeyEvent.ACTION_DOWN) {
                            if (native.repeatCount == 0) centerDownSeen = true
                        } else if (action == KeyEvent.ACTION_UP) {
                            val activateNow = centerDownSeen && native.repeatCount == 0
                            centerDownSeen = false
                            if (activateNow) activate(safeIndex)
                        }

                        "BACK" -> if (action == KeyEvent.ACTION_UP && native.repeatCount == 0) back()
                    }
                    true
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .padding(16.dp),
            ) {
                Text(
                    text = target.channel.name,
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.im_channel_menu_title),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (stage == ImChannelMenuStage.MENU) menuHint else categoriesHint,
                    color = ImColors.TextMuted,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(
                        items = rows,
                        key = { index, row -> "${row.action.name}|${row.categoryId.orEmpty()}|$index" },
                    ) { index, row ->
                        ChannelMenuRowView(
                            row = row,
                            focused = index == safeIndex,
                            onClick = { activate(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelMenuRowView(
    row: ChannelMenuRow,
    focused: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(ImDimens.CardRadius))
            .background(if (focused) ImColors.Accent else ImColors.ButtonIdle)
            .then(
                if (focused) Modifier.border(1.5.dp, ImColors.Text, RoundedCornerShape(ImDimens.CardRadius))
                else Modifier,
            )
            .imTap(onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        row.iconRes?.let { iconRes ->
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = ImColors.Text,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = row.label,
            color = ImColors.Text,
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        row.checked?.let { checked ->
            if (checked) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = ImColors.Text,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(18.dp),
                )
            }
        }
    }
}
