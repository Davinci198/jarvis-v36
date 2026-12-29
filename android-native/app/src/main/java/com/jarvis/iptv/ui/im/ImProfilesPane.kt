package com.jarvis.iptv.ui.im

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarvis.iptv.R
import com.jarvis.iptv.data.profiles.AppProfile
import com.jarvis.iptv.data.profiles.ProfileManager
import com.jarvis.iptv.data.settings.ParentalControl
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel

@Composable
internal fun ImProfilesPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val profiles = if (ui.profiles.isEmpty()) {
        listOf(ProfileManager.defaultProfile())
    } else {
        ui.profiles
    }
    val activeProfile = profiles.firstOrNull { it.id == ui.activeProfileId }
        ?: profiles.firstOrNull()
        ?: ProfileManager.defaultProfile()
    var nameDialog by remember { mutableStateOf<ProfileNameDialogState?>(null) }
    var deleteTarget by remember { mutableStateOf<AppProfile?>(null) }
    var pinRequest by remember { mutableStateOf<ProfilePinRequest?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "profiles_header") {
            PaneHeader(
                title = stringResource(R.string.im_settings_profiles),
                subtitle = stringResource(R.string.im_profiles_hint),
            )
        }
        item(key = "profiles_actions") {
            PaneCard {
                Text(
                    text = "${stringResource(R.string.im_profiles_active)}: ${profileLabel(activeProfile)}",
                    color = ImColors.Accent,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                ImNativeButton(
                    label = stringResource(R.string.im_profiles_add),
                    onClick = {
                        nameDialog = ProfileNameDialogState(
                            title = "",
                            initial = "",
                            rename = false,
                        )
                    },
                    primary = true,
                    height = 42.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_profiles_rename),
                    onClick = {
                        nameDialog = ProfileNameDialogState(
                            title = "",
                            initial = activeProfile.name,
                            rename = true,
                        )
                    },
                    height = 42.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                ImNativeButton(
                    label = stringResource(
                        if (activeProfile.pinHash != null) {
                            R.string.im_profiles_remove_pin
                        } else {
                            R.string.im_profiles_set_pin
                        },
                    ),
                    onClick = {
                        pinRequest = if (activeProfile.pinHash != null) {
                            ProfilePinRequest.RemovePin(activeProfile)
                        } else {
                            ProfilePinRequest.SetPin(activeProfile)
                        }
                    },
                    height = 42.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                ImNativeButton(
                    label = stringResource(R.string.im_profiles_delete),
                    onClick = { deleteTarget = activeProfile },
                    enabled = activeProfile.id != ProfileManager.DEFAULT_PROFILE_ID,
                    height = 42.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        items(profiles, key = { "profile_${it.id}" }) { profile ->
            val active = profile.id == ui.activeProfileId
            val lock = if (profile.pinHash != null) " 🔒" else ""
            ImNativeButton(
                label = if (active) {
                    "${profileLabel(profile)}$lock  ✓"
                } else {
                    "${profileLabel(profile)}$lock"
                },
                onClick = {
                    if (!active) {
                        if (profile.pinHash != null) {
                            pinRequest = ProfilePinRequest.SwitchProfile(profile)
                        } else {
                            viewModel.switchProfileWithPin(profile.id, "")
                        }
                    }
                },
                selected = active,
                height = 48.dp,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    nameDialog?.let { dialog ->
        ProfileNameDialog(
            isRename = dialog.rename,
            initialName = dialog.initial,
            onSave = { name ->
                if (dialog.rename) {
                    viewModel.renameProfile(activeProfile.id, name)
                } else {
                    viewModel.addProfile(name)
                }
                nameDialog = null
            },
            onDismiss = { nameDialog = null },
        )
    }

    deleteTarget?.let { target ->
        DeleteProfileDialog(
            profileName = profileLabel(target),
            onConfirm = {
                viewModel.deleteProfile(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }

    when (val request = pinRequest) {
        is ProfilePinRequest.SetPin -> ProfilePinDialog(
            title = stringResource(R.string.im_profiles_set_pin_title),
            hint = stringResource(R.string.im_profiles_set_pin_hint, profileLabel(request.profile)),
            confirmLabel = stringResource(R.string.im_profiles_save),
            errorMessage = stringResource(R.string.im_profiles_pin_invalid),
            onPin = { pin ->
                val saved = viewModel.setProfilePin(request.profile.id, pin)
                if (saved) pinRequest = null
                saved
            },
            onDismiss = { pinRequest = null },
        )

        is ProfilePinRequest.RemovePin -> ProfilePinDialog(
            title = stringResource(R.string.im_profiles_remove_pin_title),
            hint = stringResource(R.string.im_profiles_remove_pin_hint, profileLabel(request.profile)),
            confirmLabel = stringResource(R.string.im_profiles_remove_pin_confirm),
            errorMessage = stringResource(R.string.im_profiles_pin_wrong),
            onPin = { pin ->
                val verified = viewModel.verifyProfilePin(request.profile.id, pin)
                if (verified) {
                    val cleared = viewModel.setProfilePin(request.profile.id, null)
                    if (cleared) pinRequest = null
                    cleared
                } else {
                    false
                }
            },
            onDismiss = { pinRequest = null },
        )

        is ProfilePinRequest.SwitchProfile -> ProfilePinDialog(
            title = stringResource(R.string.im_profiles_pin_title),
            hint = stringResource(R.string.im_profiles_pin_enter_hint, profileLabel(request.profile)),
            confirmLabel = stringResource(R.string.im_profiles_pin_continue),
            errorMessage = stringResource(R.string.im_profiles_pin_wrong),
            onPin = { pin ->
                val switched = viewModel.switchProfileWithPin(request.profile.id, pin)
                if (switched) pinRequest = null
                switched
            },
            onDismiss = { pinRequest = null },
        )

        null -> Unit
    }
}

private sealed interface ProfilePinRequest {
    data class SetPin(val profile: AppProfile) : ProfilePinRequest
    data class RemovePin(val profile: AppProfile) : ProfilePinRequest
    data class SwitchProfile(val profile: AppProfile) : ProfilePinRequest
}

private data class ProfileNameDialogState(
    val title: String,
    val initial: String,
    val rename: Boolean,
)

@Composable
private fun profileLabel(profile: AppProfile): String {
    if (profile.id == ProfileManager.DEFAULT_PROFILE_ID &&
        profile.name == ProfileManager.DEFAULT_PROFILE_NAME
    ) {
        return stringResource(R.string.im_profiles_default_name)
    }
    return profile.name
}

@Composable
private fun ProfileNameDialog(
    isRename: Boolean,
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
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
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .imTap { }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isRename) R.string.im_profiles_rename else R.string.im_profiles_add,
                    ),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.im_profiles_name_hint),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                )
                ImTextField(
                    value = name,
                    onValueChange = { if (it.length <= ProfileManager.MAX_NAME_LENGTH) name = it },
                    placeholder = stringResource(R.string.im_profiles_name_hint),
                    modifier = Modifier.focusRequester(fieldFocus),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.im_profiles_save),
                        onClick = { onSave(name.trim()) },
                        primary = true,
                        enabled = name.trim().isNotEmpty(),
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_profiles_cancel),
                        onClick = onDismiss,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun DeleteProfileDialog(
    profileName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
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
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(ImDimens.CardRadius))
                    .background(ImColors.Menu)
                    .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                    .imTap { }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.im_profiles_delete_confirm_title),
                    color = ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.im_profiles_delete_confirm_desc, profileName),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.im_profiles_delete),
                        onClick = onConfirm,
                        primary = true,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_profiles_cancel),
                        onClick = onDismiss,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfilePinDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    errorMessage: String,
    onPin: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val fieldFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { fieldFocus.requestFocus() }
    }

    fun submit() {
        if (pin.length != ParentalControl.PIN_LENGTH) return
        if (!onPin(pin)) {
            error = errorMessage
            pin = ""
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
                .imTap(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth(0.92f)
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
                    text = hint,
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                ImTextField(
                    value = pin,
                    onValueChange = { raw ->
                        pin = raw.filter { it.isDigit() }.take(ParentalControl.PIN_LENGTH)
                        if (error != null) error = null
                    },
                    placeholder = stringResource(R.string.im_profiles_pin_placeholder),
                    modifier = Modifier.focusRequester(fieldFocus),
                    isError = error != null,
                    keyboardType = KeyboardType.Number,
                    visualTransformation = PasswordVisualTransformation(),
                )
                error?.let { message ->
                    Text(
                        text = message,
                        color = ImColors.Danger,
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
                        onClick = { submit() },
                        primary = true,
                        enabled = pin.length == ParentalControl.PIN_LENGTH,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                    ImNativeButton(
                        label = stringResource(R.string.im_profiles_cancel),
                        onClick = onDismiss,
                        height = 42.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
