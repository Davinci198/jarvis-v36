package com.jarvis.iptv.ui.im

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.iptv.R
import com.jarvis.iptv.data.omdb.OmdbConnectResult
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.util.JarvisLog

@Composable
internal fun ImOmdbPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val omdb = ui.omdb
    var input by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "omdb_header") {
            PaneHeader(
                title = stringResource(R.string.im_omdb_title),
                subtitle = stringResource(R.string.im_omdb_hint),
            )
        }
        item(key = "omdb_status") {
            PaneCard {
                Text(
                    text = stringResource(
                        when {
                            omdb.busy -> R.string.im_omdb_checking
                            omdb.connected -> R.string.im_omdb_connected
                            else -> R.string.im_omdb_disconnected
                        },
                    ),
                    color = if (omdb.connected) ImColors.Accent else ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                omdb.status?.let { status ->
                    val labelRes = when (status) {
                        OmdbConnectResult.CONNECTED -> R.string.im_omdb_ok
                        OmdbConnectResult.INVALID_KEY -> R.string.im_omdb_invalid
                        OmdbConnectResult.REJECTED -> R.string.im_omdb_rejected
                        OmdbConnectResult.NETWORK_ERROR -> R.string.im_omdb_network
                    }
                    Text(
                        text = stringResource(labelRes),
                        color = if (status == OmdbConnectResult.CONNECTED) {
                            ImColors.Accent
                        } else {
                            ImColors.Danger
                        },
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        item(key = "omdb_key") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_omdb_key_label))
                ImTextField(
                    value = input,
                    onValueChange = {
                        input = it.trim().take(64)
                        viewModel.consumeOmdbStatus()
                    },
                    placeholder = stringResource(R.string.im_omdb_key_placeholder),
                    keyboardType = KeyboardType.Password,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.im_omdb_connect),
                        onClick = { viewModel.connectOmdb(input) },
                        enabled = input.isNotBlank() && !omdb.busy,
                        primary = true,
                        height = 40.dp,
                        modifier = Modifier.weight(1f),
                    )
                    if (omdb.connected) {
                        ImNativeButton(
                            label = stringResource(R.string.im_omdb_disconnect),
                            onClick = {
                                input = ""
                                viewModel.disconnectOmdb()
                            },
                            height = 40.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "omdb_help") {
            PaneCard {
                Text(
                    text = stringResource(R.string.im_omdb_help),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                ImNativeButton(
                    label = stringResource(R.string.im_omdb_open_site),
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.omdbapi.com/apikey.aspx"),
                                ),
                            )
                        }.onFailure {
                            JarvisLog.w("OMDB open site failed: ${it.javaClass.simpleName}")
                        }
                    },
                    height = 40.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
