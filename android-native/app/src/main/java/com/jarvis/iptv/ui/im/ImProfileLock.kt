package com.jarvis.iptv.ui.im

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import com.jarvis.iptv.R
import com.jarvis.iptv.data.settings.ParentalControl

@Composable
internal fun ImProfileLockScreen(
    profileName: String,
    onUnlock: (String) -> Boolean,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val fieldFocus = remember { FocusRequester() }
    val wrongPinMessage = stringResource(R.string.im_profiles_pin_wrong)

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { fieldFocus.requestFocus() }
    }

    fun submit() {
        if (pin.length != ParentalControl.PIN_LENGTH) return
        if (!onUnlock(pin)) {
            error = wrongPinMessage
            pin = ""
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ImColors.Bg)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(ImDimens.CardRadius))
                .background(ImColors.Menu)
                .border(1.dp, ImColors.Outline, RoundedCornerShape(ImDimens.CardRadius))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.im_profiles_locked_title),
                color = ImColors.Text,
                fontFamily = FontFamily.SansSerif,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.im_profiles_pin_enter_hint, profileName),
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
            ImNativeButton(
                label = stringResource(R.string.im_profiles_pin_continue),
                onClick = { submit() },
                primary = true,
                enabled = pin.length == ParentalControl.PIN_LENGTH,
                height = 42.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
