@file:OptIn(ExperimentalMaterial3Api::class)

package com.geno1024.aigp.inspire.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.core.AgentBackends
import com.geno1024.aigp.inspire.data.ServerProfile
import com.geno1024.aigp.inspire.data.SettingsRepository

private data class ServerDraft(
    val id: String? = null,
    val name: String = "",
    val backend: String = AgentBackends.available.first().id,
    val url: String = "",
    val username: String = "",
    val password: String = "",
)

@Composable
fun ConnectScreen(viewModel: MainViewModel, snackbarHostState: SnackbarHostState) {
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val serverInfo by viewModel.serverInfo.collectAsStateWithLifecycle()

    var draft by remember { mutableStateOf<ServerDraft?>(null) }
    var removeTarget by remember { mutableStateOf<ServerProfile?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = viewModel::closeWorkspacePicker) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                title = {
                    Column {
                        Text(stringResource(R.string.servers_title))
                        Text(
                            stringResource(R.string.servers_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::openSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { draft = ServerDraft() },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_server)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (servers.isEmpty()) {
                item {
                    Card {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                stringResource(R.string.guide_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                stringResource(R.string.guide_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(R.string.empty_servers),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            items(servers, key = { it.id }) { profile ->
                val isActive = activeServer?.id == profile.id
                var menuOpen by remember(profile.id) { mutableStateOf(false) }
                ServerCard(
                    profile = profile,
                    isActive = isActive,
                    connected = isActive && connection == ConnectionState.Connected,
                    connecting = isActive && connection == ConnectionState.Connecting,
                    version = if (isActive && connection == ConnectionState.Connected) serverInfo?.version else null,
                    onConnect = {
                        viewModel.connect(profile, persistNew = false, afterConnect = Screen.Workspaces)
                    },
                    onOpenFolders = { viewModel.openWorkspaces() },
                    onDisconnect = { viewModel.disconnect() },
                    onEdit = { draft = profile.toDraft() },
                    menuOpen = menuOpen,
                    onMenuOpenChange = { menuOpen = it },
                    onRemove = { menuOpen = false; removeTarget = profile },
                )
            }
        }
    }

    draft?.let { current ->
        var connecting by remember(current.id, current.url, current.backend) { mutableStateOf(false) }
        var connectError by remember(current.id, current.url, current.backend) { mutableStateOf<String?>(null) }
        ServerEditorDialog(
            draft = current,
            editing = current.id != null,
            connecting = connecting,
            connectError = connectError,
            onDismiss = { if (!connecting) draft = null },
            onConfirm = { updated ->
                val profile = if (current.id == null) {
                    SettingsRepository.newServer(
                        url = updated.url,
                        username = updated.username,
                        password = updated.password,
                        name = updated.name,
                        backend = updated.backend,
                    )
                } else {
                    ServerProfile(
                        id = current.id,
                        url = updated.url.trim().trimEnd('/'),
                        backend = updated.backend,
                        username = updated.username.takeIf { it.isNotBlank() },
                        password = updated.password.takeIf { it.isNotBlank() },
                        name = updated.name.trim(),
                    )
                }
                if (current.id == null) {
                    connecting = true
                    connectError = null
                    viewModel.connect(
                        profile,
                        persistNew = true,
                        afterConnect = Screen.Workspaces,
                        onComplete = { ok, err ->
                            connecting = false
                            if (ok) draft = null else connectError = err
                        },
                    )
                } else {
                    viewModel.saveServer(profile)
                    draft = null
                }
            },
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text(stringResource(R.string.remove_server)) },
            text = { Text(stringResource(R.string.remove_server_confirm, target.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeServer(target)
                    removeTarget = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private fun ServerProfile.toDraft() = ServerDraft(
    id = id,
    name = name,
    backend = backend,
    url = url,
    username = username.orEmpty(),
    password = password.orEmpty(),
)

@Composable
private fun ServerCard(
    profile: ServerProfile,
    isActive: Boolean,
    connected: Boolean,
    connecting: Boolean,
    version: String?,
    onConnect: () -> Unit,
    onOpenFolders: () -> Unit,
    onDisconnect: () -> Unit,
    onEdit: () -> Unit,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(
                            R.string.server_backend_and_url,
                            profile.backendInfo.displayName,
                            profile.url,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (connected) {
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(
                                version?.let {
                                    stringResource(
                                        R.string.server_version,
                                        profile.backendInfo.displayName,
                                        it,
                                    )
                                } ?: stringResource(R.string.connect),
                            )
                        },
                    )
                }
                Box {
                    IconButton(onClick = { onMenuOpenChange(true) }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.edit_server)) },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = { onMenuOpenChange(false); onEdit() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.remove_server)) },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = onRemove,
                        )
                    }
                }
            }

            HorizontalDivider()

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (connecting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.connecting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (connected) {
                    Text(
                        stringResource(R.string.connected),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (connected) {
                    OutlinedButton(onClick = onOpenFolders) {
                        Text(stringResource(R.string.change_folder))
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = onDisconnect) {
                        Text(stringResource(R.string.disconnect))
                    }
                } else {
                    FilledTonalButton(onClick = onConnect, enabled = !connecting) {
                        Text(stringResource(R.string.connect))
                    }
                }
            }
        }
    }
}

@Composable
private fun BackendPicker(selectedId: String, onSelect: (String) -> Unit, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    val selected = AgentBackends.info(selectedId)
    Box {
        OutlinedButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    stringResource(R.string.server_backend),
                    style = MaterialTheme.typography.labelSmall,
                )
                Text(selected.displayName, style = MaterialTheme.typography.bodyLarge)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AgentBackends.available.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.displayName) },
                    onClick = {
                        onSelect(option.id)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ServerEditorDialog(
    draft: ServerDraft,
    editing: Boolean,
    connecting: Boolean,
    connectError: String?,
    onDismiss: () -> Unit,
    onConfirm: (ServerDraft) -> Unit,
) {
    var name by remember { mutableStateOf(draft.name) }
    var backendId by remember { mutableStateOf(draft.backend) }
    var url by remember { mutableStateOf(draft.url) }
    var username by remember { mutableStateOf(draft.username) }
    var password by remember { mutableStateOf(draft.password) }
    var showPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val invalidUrl = stringResource(R.string.error_invalid_url)
    val backend = AgentBackends.info(backendId)
    val displayError = connectError ?: error

    AlertDialog(
        onDismissRequest = { if (!connecting) onDismiss() },
        title = { Text(stringResource(if (editing) R.string.edit_server else R.string.add_server)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.server_name)) },
                    singleLine = true,
                    enabled = !connecting,
                    modifier = Modifier.fillMaxWidth(),
                )
                BackendPicker(selectedId = backendId, onSelect = { backendId = it }, enabled = !connecting)
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        if (error != null) error = null
                    },
                    label = { Text(stringResource(R.string.server_url)) },
                    placeholder = {
                        Text(stringResource(R.string.server_url_hint, backend.defaultPort ?: 4096))
                    },
                    singleLine = true,
                    enabled = !connecting,
                    isError = displayError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.server_username)) },
                    placeholder = { Text(backend.usernameHint.orEmpty()) },
                    singleLine = true,
                    enabled = !connecting,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.server_password)) },
                    singleLine = true,
                    enabled = !connecting,
                    visualTransformation = if (showPassword) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }, enabled = !connecting) {
                            Icon(
                                if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = null,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                displayError?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !connecting,
                onClick = {
                    val normalized = url.trim()
                    if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
                        error = invalidUrl
                        return@TextButton
                    }
                    error = null
                    onConfirm(
                        draft.copy(
                            name = name,
                            backend = backendId,
                            url = normalized,
                            username = username,
                            password = password,
                        ),
                    )
                },
            ) {
                if (connecting) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(16.dp),
                        strokeWidth = 2.dp,
                    )
                }
                Text(
                    stringResource(
                        when {
                            connecting -> R.string.connecting
                            editing -> R.string.save
                            else -> R.string.connect
                        },
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !connecting) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
