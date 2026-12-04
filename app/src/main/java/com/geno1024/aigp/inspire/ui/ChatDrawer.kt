@file:OptIn(ExperimentalMaterial3Api::class)

package com.geno1024.aigp.inspire.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.core.FileEntry

/**
 * Left drawer of the landing chat: current workspace on top, the projects that
 * live in it below, then the secondary entries (sessions, settings).
 */
@Composable
fun ChatDrawer(viewModel: MainViewModel, onClose: () -> Unit) {
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val workspaceRoot by viewModel.workspaceRoot.collectAsStateWithLifecycle()
    val projects by viewModel.drawerProjects.collectAsStateWithLifecycle()
    val loading by viewModel.drawerProjectsLoading.collectAsStateWithLifecycle()
    val lastProjectPath by viewModel.lastProjectPath.collectAsStateWithLifecycle()
    val opening by viewModel.openingProject.collectAsStateWithLifecycle()
    val creating by viewModel.creatingProject.collectAsStateWithLifecycle()
    val createError by viewModel.createProjectError.collectAsStateWithLifecycle()
    var newProjectOpen by rememberSaveable { mutableStateOf(false) }
    var newProjectName by rememberSaveable { mutableStateOf("") }

    ModalDrawerSheet {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
        ) {
            Text(
                stringResource(R.string.workspace),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onClose()
                        viewModel.openWorkspacePicker()
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        workspaceRoot.ifBlank { stringResource(R.string.choose_workspace) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = activeServer?.displayName.orEmpty()
                    if (subtitle.isNotBlank()) {
                        Text(
                            if (connection == ConnectionState.Connected) {
                                stringResource(R.string.connected)
                            } else {
                                subtitle
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    Icons.Filled.SwapHoriz,
                    contentDescription = stringResource(R.string.change_workspace),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.projects),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    viewModel.clearCreateProjectError()
                    newProjectName = ""
                    newProjectOpen = true
                },
                enabled = workspaceRoot.isNotBlank() && activeServer != null,
            ) {
                Icon(
                    Icons.Filled.CreateNewFolder,
                    contentDescription = stringResource(R.string.new_project),
                )
            }
            IconButton(onClick = viewModel::refreshDrawerProjects) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (loading && projects.isEmpty()) {
                item { LoadingRow(stringResource(R.string.loading_projects)) }
            } else if (projects.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.no_projects),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            items(projects, key = { it.absolutePath }) { folder ->
                DrawerProjectRow(
                    project = folder,
                    last = lastProjectPath == folder.absolutePath,
                    opening = opening == folder.absolutePath,
                    enabled = opening == null,
                    onClick = {
                        onClose()
                        viewModel.openProject(folder.absolutePath)
                    },
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
        ) {
            NavigationDrawerItem(
                label = { Text(stringResource(R.string.sessions)) },
                icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                selected = false,
                onClick = {
                    onClose()
                    viewModel.openSessions()
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            NavigationDrawerItem(
                label = { Text(stringResource(R.string.settings)) },
                icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                selected = false,
                onClick = {
                    onClose()
                    viewModel.openSettings()
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            if (activeServer != null) {
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.disconnect)) },
                    icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                    selected = false,
                    onClick = {
                        onClose()
                        viewModel.disconnect()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }

    if (newProjectOpen) {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
        AlertDialog(
            onDismissRequest = { if (!creating) newProjectOpen = false },
            title = { Text(stringResource(R.string.new_project)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = {
                            newProjectName = it
                            viewModel.clearCreateProjectError()
                        },
                        label = { Text(stringResource(R.string.new_project_name)) },
                        placeholder = { Text(stringResource(R.string.new_project_name_hint)) },
                        singleLine = true,
                        enabled = !creating,
                        modifier = Modifier.focusRequester(focusRequester),
                    )
                    createError?.let { error ->
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createProject(newProjectName) {
                            newProjectOpen = false
                            newProjectName = ""
                            onClose()
                        }
                    },
                    enabled = !creating && newProjectName.isNotBlank(),
                ) {
                    if (creating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.create))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { newProjectOpen = false },
                    enabled = !creating,
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun DrawerProjectRow(
    project: FileEntry,
    last: Boolean,
    opening: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = {
            Column {
                Text(
                    project.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (last) {
                    Text(
                        stringResource(R.string.last_project),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        icon = {
            Icon(
                Icons.Filled.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        badge = if (opening) {
            {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
            }
        } else {
            null
        },
        selected = last,
        onClick = { if (enabled) onClick() },
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}
