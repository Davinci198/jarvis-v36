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
import com.jarvis.iptv.data.tmdb.TmdbConnectResult
import com.jarvis.iptv.ui.JarvisUiState
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.util.JarvisLog

@Composable
internal fun ImTmdbPane(
    ui: JarvisUiState,
    viewModel: JarvisViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tmdb = ui.tmdb
    var input by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "tmdb_header") {
            PaneHeader(
                title = stringResource(R.string.im_tmdb_title),
                subtitle = stringResource(R.string.im_tmdb_hint),
            )
        }
        item(key = "tmdb_status") {
            PaneCard {
                Text(
                    text = stringResource(
                        when {
                            tmdb.busy -> R.string.im_tmdb_checking
                            tmdb.connected -> R.string.im_tmdb_connected
                            else -> R.string.im_tmdb_disconnected
                        },
                    ),
                    color = if (tmdb.connected) ImColors.Accent else ImColors.Text,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                tmdb.status?.let { status ->
                    val labelRes = when (status) {
                        TmdbConnectResult.CONNECTED -> R.string.im_tmdb_ok
                        TmdbConnectResult.INVALID_KEY -> R.string.im_tmdb_invalid
                        TmdbConnectResult.REJECTED -> R.string.im_tmdb_rejected
                        TmdbConnectResult.NETWORK_ERROR -> R.string.im_tmdb_network
                    }
                    Text(
                        text = stringResource(labelRes),
                        color = if (status == TmdbConnectResult.CONNECTED) {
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
        item(key = "tmdb_key") {
            PaneCard {
                SettingLabel(stringResource(R.string.im_tmdb_key_label))
                ImTextField(
                    value = input,
                    onValueChange = {
                        input = it.trim().take(512)
                        viewModel.consumeTmdbStatus()
                    },
                    placeholder = stringResource(R.string.im_tmdb_key_placeholder),
                    keyboardType = KeyboardType.Password,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImNativeButton(
                        label = stringResource(R.string.im_tmdb_connect),
                        onClick = { viewModel.connectTmdb(input) },
                        enabled = input.isNotBlank() && !tmdb.busy,
                        primary = true,
                        height = 40.dp,
                        modifier = Modifier.weight(1f),
                    )
                    if (tmdb.connected) {
                        ImNativeButton(
                            label = stringResource(R.string.im_tmdb_disconnect),
                            onClick = {
                                input = ""
                                viewModel.disconnectTmdb()
                            },
                            height = 40.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "tmdb_help") {
            PaneCard {
                Text(
                    text = stringResource(R.string.im_tmdb_help),
                    color = ImColors.TextDim,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                ImNativeButton(
                    label = stringResource(R.string.im_tmdb_open_site),
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.themoviedb.org/settings/api"),
                                ),
                            )
                        }.onFailure {
                            JarvisLog.w("TMDB open site failed: ${it.javaClass.simpleName}")
                        }
                    },
                    height = 40.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
