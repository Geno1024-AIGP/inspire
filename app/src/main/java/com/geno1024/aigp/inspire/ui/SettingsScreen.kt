@file:OptIn(ExperimentalMaterial3Api::class)

package com.geno1024.aigp.inspire.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.geno1024.aigp.inspire.BuildConfig
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.update.UpdateViewModel

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    updateViewModel: UpdateViewModel = viewModel(),
) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
    val serverInfo by viewModel.serverInfo.collectAsStateWithLifecycle()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = viewModel::closeSettings) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.settings)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsSection(stringResource(R.string.theme)) {
                    ChoiceRow(
                        label = stringResource(R.string.theme_system),
                        selected = theme == "system",
                        onClick = { viewModel.setTheme("system") },
                    )
                    ChoiceRow(
                        label = stringResource(R.string.theme_light),
                        selected = theme == "light",
                        onClick = { viewModel.setTheme("light") },
                    )
                    ChoiceRow(
                        label = stringResource(R.string.theme_dark),
                        selected = theme == "dark",
                        onClick = { viewModel.setTheme("dark") },
                    )
                }
            }

            item {
                SettingsSection(stringResource(R.string.language)) {
                    ChoiceRow(
                        label = stringResource(R.string.language_system),
                        selected = language == "system",
                        onClick = { viewModel.setLanguage("system") },
                    )
                    ChoiceRow(
                        label = stringResource(R.string.language_en),
                        selected = language == "en",
                        onClick = { viewModel.setLanguage("en") },
                    )
                    ChoiceRow(
                        label = stringResource(R.string.language_zh),
                        selected = language == "zh",
                        onClick = { viewModel.setLanguage("zh") },
                    )
                }
            }

            activeServer?.let { server ->
                item {
                    SettingsSection(stringResource(R.string.connection)) {
                        Text(server.displayName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            server.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        serverInfo?.version?.let {
                            Text(
                                stringResource(
                                    R.string.server_version,
                                    server.backendInfo.displayName,
                                    it,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = viewModel::disconnect) {
                            Text(stringResource(R.string.disconnect))
                        }
                    }
                }
            }

            item {
                SettingsSection(stringResource(R.string.update_title)) {
                    UpdateSectionContent(updateViewModel)
                }
            }

            item {
                SettingsSection(stringResource(R.string.about)) {
                    InfoRow(stringResource(R.string.version), BuildConfig.VERSION_NAME)
                    InfoRow(stringResource(R.string.build_number), BuildConfig.GIT_COMMIT)
                    Text(
                        stringResource(R.string.about_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
    }
}
