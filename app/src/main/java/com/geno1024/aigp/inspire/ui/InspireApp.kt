package com.geno1024.aigp.inspire.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun InspireApp(viewModel: MainViewModel) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.dismissMessage()
    }

    BackHandler(enabled = screen != Screen.Servers) {
        when (screen) {
            Screen.Settings -> viewModel.closeSettings()
            Screen.Chat -> viewModel.backToProjects()
            Screen.Sessions -> viewModel.closeSessions()
            Screen.Projects -> viewModel.openWorkspaces()
            Screen.Workspaces -> viewModel.closeWorkspaces()
            Screen.Servers -> Unit
        }
    }

    when (screen) {
        Screen.Servers -> ConnectScreen(viewModel, snackbarHostState)
        Screen.Workspaces -> WorkspacesScreen(viewModel, snackbarHostState)
        Screen.Projects -> ProjectsScreen(viewModel, snackbarHostState)
        Screen.Sessions -> SessionsScreen(viewModel, snackbarHostState)
        Screen.Chat -> ChatScreen(viewModel, snackbarHostState)
        Screen.Settings -> SettingsScreen(viewModel, snackbarHostState)
    }
}
