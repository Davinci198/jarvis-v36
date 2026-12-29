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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.model.CustomCategory

private enum class CategoryManageStage { LIST, ACTIONS, CONFIRM_DELETE }

private enum class CategoryManageAction {
    OPEN_CATEGORY,
    CREATE,
    RENAME,
    DELETE_START,
    DELETE_CONFIRM,
    BACK,
    CANCEL,
}

private data class CategoryManageRow(
    val action: CategoryManageAction,
    val label: String,
    val trailing: String? = null,
    val categoryId: String? = null,
)

@Composable
internal fun ImCategoryManageDialog(
    categories: List<CustomCategory>,
    counts: Map<String, Int>,
    onRename: (CustomCategory) -> Unit,
    onDelete: (String) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val rootFocus = remember { FocusRequester() }
    var stage by remember { mutableStateOf(CategoryManageStage.LIST) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var focusIndex by remember { mutableIntStateOf(0) }
    var centerDownSeen by remember { mutableStateOf(false) }
    val selected = categories.firstOrNull { it.id == selectedId }
    val title = when (stage) {
        CategoryManageStage.LIST -> stringResource(R.string.im_category_manage_title)
        else -> selected?.name ?: stringResource(R.string.im_category_manage_title)
    }
    val listSubtitle = stringResource(R.string.im_category_manage_title)
    val createLabel = stringResource(R.string.im_category_create)
    val backLabel = stringResource(R.string.im_back)
    val renameLabel = stringResource(R.string.im_category_rename)
    val deleteLabel = stringResource(R.string.im_category_delete)
    val cancelLabel = stringResource(R.string.im_category_cancel)
    val rows: List<CategoryManageRow> = when (stage) {
        CategoryManageStage.LIST -> {
            val list = mutableListOf<CategoryManageRow>()
            categories.forEach { category ->
                list += CategoryManageRow(
                    action = CategoryManageAction.OPEN_CATEGORY,
                    label = category.name,
                    trailing = (counts[category.id] ?: category.entries.size).toString(),
                    categoryId = category.id,
                )
            }
            list += CategoryManageRow(action = CategoryManageAction.CREATE, label = createLabel)
            list += CategoryManageRow(action = CategoryManageAction.BACK, label = backLabel)
            list
        }

        CategoryManageStage.ACTIONS -> listOf(
            CategoryManageRow(action = CategoryManageAction.RENAME, label = renameLabel),
            CategoryManageRow(action = CategoryManageAction.DELETE_START, label = deleteLabel),
            CategoryManageRow(action = CategoryManageAction.BACK, label = backLabel),
        )

        CategoryManageStage.CONFIRM_DELETE -> listOf(
            CategoryManageRow(action = CategoryManageAction.DELETE_CONFIRM, label = deleteLabel),
            CategoryManageRow(action = CategoryManageAction.CANCEL, label = cancelLabel),
        )
    }
    val safeIndex = focusIndex.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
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

    fun goBack() {
        when (stage) {
            CategoryManageStage.LIST -> onDismiss()
            CategoryManageStage.ACTIONS -> stage = CategoryManageStage.LIST
            CategoryManageStage.CONFIRM_DELETE -> stage = CategoryManageStage.ACTIONS
        }
    }

    fun runAction(row: CategoryManageRow) {
        when (row.action) {
            CategoryManageAction.OPEN_CATEGORY -> {
                row.categoryId?.let {
                    selectedId = it
                    stage = CategoryManageStage.ACTIONS
                }
            }

            CategoryManageAction.CREATE -> onCreate()
            CategoryManageAction.RENAME -> selected?.let(onRename)
            CategoryManageAction.DELETE_START -> if (selected != null) {
                stage = CategoryManageStage.CONFIRM_DELETE
            }

            CategoryManageAction.DELETE_CONFIRM -> selectedId?.let(onDelete)
            CategoryManageAction.BACK -> goBack()
            CategoryManageAction.CANCEL -> stage = CategoryManageStage.ACTIONS
        }
    }

    fun activate(index: Int) {
        val row = rows.getOrNull(index) ?: return
        focusIndex = index.coerceAtLeast(0)
        runAction(row)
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
                    val key = native.keyCode
                    val center = key == KeyEvent.KEYCODE_DPAD_CENTER ||
                        key == KeyEvent.KEYCODE_ENTER ||
                        key == KeyEvent.KEYCODE_NUMPAD_ENTER
                    when {
                        center -> {
                            if (action == KeyEvent.ACTION_DOWN) {
                                if (native.repeatCount == 0) centerDownSeen = true
                            } else if (action == KeyEvent.ACTION_UP) {
                                val activateNow = centerDownSeen && native.repeatCount == 0
                                centerDownSeen = false
                                if (activateNow) activate(safeIndex)
                            }
                            true
                        }
                        key == KeyEvent.KEYCODE_DPAD_UP && action == KeyEvent.ACTION_DOWN -> {
                            if (safeIndex > 0) focusIndex = safeIndex - 1
                            true
                        }

                        key == KeyEvent.KEYCODE_DPAD_DOWN && action == KeyEvent.ACTION_DOWN -> {
                            if (safeIndex < rows.lastIndex) focusIndex = safeIndex + 1
                            true
                        }

                        (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) &&
                            action == KeyEvent.ACTION_UP && native.repeatCount == 0 -> {
                            goBack()
                            true
                        }

                        key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE -> true
                        else -> false
                    }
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
                    text = title,
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                when (stage) {
                    CategoryManageStage.LIST -> Text(
                        text = listSubtitle,
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )

                    CategoryManageStage.ACTIONS -> Text(
                        text = stringResource(
                            R.string.im_category_count,
                            selected?.entries?.size ?: 0,
                        ),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )

                    CategoryManageStage.CONFIRM_DELETE -> Text(
                        text = stringResource(
                            R.string.im_category_delete_confirm,
                            selected?.name.orEmpty(),
                        ),
                        color = ImColors.TextDim,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(rows, key = { index, row -> "${row.action.name}|${row.categoryId.orEmpty()}|$index" }) { index, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(ImDimens.CardRadius))
                                .background(if (index == safeIndex) ImColors.Accent else ImColors.ButtonIdle)
                                .then(
                                    if (index == safeIndex) {
                                        Modifier.border(
                                            1.5.dp,
                                            ImColors.Text,
                                            RoundedCornerShape(ImDimens.CardRadius),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .imTap { activate(index) }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = row.label,
                                color = ImColors.Text,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 15.sp,
                                fontWeight = if (index == safeIndex) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            row.trailing?.let { trailing ->
                                Text(
                                    text = trailing,
                                    color = if (index == safeIndex) ImColors.Text else ImColors.TextDim,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                ImDpadHint(stringResource(R.string.im_category_manage_controls_hint))
            }
        }
    }
}

@Composable
internal fun ImCategoryNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    errorMessage: String? = null,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val fieldFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { fieldFocus.requestFocus() }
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
                .imTap(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .imTap { }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = title,
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.im_category_name_label),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                ImTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    placeholder = stringResource(R.string.im_category_name_label),
                    modifier = Modifier.focusRequester(fieldFocus),
                )
                Text(
                    text = stringResource(R.string.im_category_name_hint),
                    color = ImColors.TextMuted,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 11.sp,
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = ImColors.Pink,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImNativeButton(
                        label = confirmLabel,
                        onClick = { onConfirm(name.trim()) },
                        primary = true,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_category_cancel),
                        onClick = onDismiss,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                ImDpadHint(stringResource(R.string.im_category_name_controls_hint))
            }
        }
    }
}
