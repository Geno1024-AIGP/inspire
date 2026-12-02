@file:OptIn(ExperimentalMaterial3Api::class)

package com.geno1024.aigp.inspire.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.core.update.Updater
import com.geno1024.aigp.inspire.core.update.UpdateChannel
import com.geno1024.aigp.inspire.core.update.UpdateSource
import com.geno1024.aigp.inspire.update.UpdateViewModel

/**
 * The update body inside the settings card: channel, download source, and the
 * build currently on offer.
 */
@Composable
fun UpdateSectionContent(viewModel: UpdateViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Entering settings is a fresh look; the view model throttles the actual call.
    LaunchedEffect(Unit) { viewModel.recheckIfStale() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.update_channel),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChannelRow(
            label = stringResource(R.string.update_channel_canary),
            selected = state.channel == UpdateChannel.Canary,
            enabled = !state.downloading,
            onClick = { viewModel.setChannel(UpdateChannel.Canary) },
        )
        ChannelRow(
            label = stringResource(R.string.update_channel_stable),
            selected = state.channel == UpdateChannel.Stable,
            enabled = !state.downloading,
            onClick = { viewModel.setChannel(UpdateChannel.Stable) },
        )

        Text(
            stringResource(R.string.update_source),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SourcePicker(
            source = state.source,
            enabled = !state.downloading,
            onSelect = viewModel::setSource,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.checking) {
                CircularProgressIndicator(modifier = Modifier.height(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.update_checking),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            TextButton(onClick = viewModel::check, enabled = !state.checking && !state.downloading) {
                Text(stringResource(R.string.update_check))
            }
        }

        ReleaseCard(
            state = state,
            onDownload = viewModel::download,
            onInstall = {
                val activity = context.findActivity()
                if (activity == null) {
                    // No activity to hand to the installer; report rather than do nothing.
                    viewModel.installFailedNoActivity()
                } else {
                    viewModel.install(activity)
                }
            },
            onDismissNotice = viewModel::dismiss,
        )

        state.message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    state.error?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            confirmButton = {
                TextButton(onClick = viewModel::clearError) { Text(stringResource(R.string.ok)) }
            },
            title = { Text(stringResource(R.string.update_error_title)) },
            text = { Text(message) },
        )
    }
}

@Composable
private fun ReleaseCard(
    state: com.geno1024.aigp.inspire.update.UpdateUiState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    val release = state.available
    when {
        release != null -> {
            Text(release.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                release.version?.toString().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.downloading) {
                val total = state.totalBytes.takeIf { it > 0 } ?: 1L
                LinearProgressIndicator(
                    progress = { (state.downloadedBytes.toFloat() / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(
                        R.string.update_downloading,
                        percent(state.downloadedBytes, state.totalBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else if (state.downloaded != null) {
                Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.update_install))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onDownload, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.update_download))
                    }
                    TextButton(onClick = onDismissNotice) {
                        Text(stringResource(R.string.update_not_now))
                    }
                }
            }
        }

        state.upToDate -> Text(
            stringResource(R.string.update_up_to_date),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ChannelRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun SourcePicker(
    source: UpdateSource,
    enabled: Boolean,
    onSelect: (UpdateSource) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(source.labelRes()))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Updater.SOURCES.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes())) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun UpdateSource.labelRes(): Int = when (id) {
    "mirror-ghproxy" -> R.string.update_source_mirror_ghproxy
    "gh-proxy" -> R.string.update_source_gh_proxy
    "ghfast" -> R.string.update_source_ghfast
    else -> R.string.update_source_github
}

/** A whole percent, or a dash while the size is still unknown. */
private fun percent(done: Long, total: Long): String =
    if (total <= 0) "—" else "${done * 100 / total}%"

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
