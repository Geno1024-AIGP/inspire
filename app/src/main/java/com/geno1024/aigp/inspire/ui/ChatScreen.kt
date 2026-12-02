@file:OptIn(ExperimentalMaterial3Api::class)

package com.geno1024.aigp.inspire.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.core.ChatMessage
import com.geno1024.aigp.inspire.core.MessagePart
import com.geno1024.aigp.inspire.core.ModelInfo
import com.geno1024.aigp.inspire.core.PermissionRequest
import com.geno1024.aigp.inspire.core.ToolPart
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(viewModel: MainViewModel, snackbarHostState: SnackbarHostState) {
    val session by viewModel.activeSession.collectAsStateWithLifecycle()
    val project by viewModel.project.collectAsStateWithLifecycle()
    val chat by viewModel.chat.collectAsStateWithLifecycle()
    val loading by viewModel.messagesLoading.collectAsStateWithLifecycle()
    val earlier by viewModel.earlierCursor.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val agents by viewModel.agents.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val workspaceRoot by viewModel.workspaceRoot.collectAsStateWithLifecycle()

    var input by rememberSaveable(session?.id) { mutableStateOf("") }
    var agentDialog by remember { mutableStateOf(false) }
    var modelDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // The transcript uses `reverseLayout`, so item 0 is the newest message and sits at
    // the bottom of the viewport. Follow new output only while the user is already there;
    // once they scroll up to read, streaming must not drag them back down.
    var followNewest by remember { mutableStateOf(true) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) followNewest = !listState.canScrollBackward
        }
    }

    val sessionId = session?.id
    val pendingPermission = permissions.firstOrNull { it.sessionId == sessionId }
    val lastMessage = chat.messages.lastOrNull()
    LaunchedEffect(
        chat.messages.size,
        lastMessage?.text?.length,
        lastMessage?.reasoning?.length,
        lastMessage?.parts?.size,
        followNewest,
    ) {
        if (followNewest && chat.messages.isNotEmpty() && !listState.isScrollInProgress) {
            listState.animateScrollToItem(0)
        }
    }

    fun send() {
        if (input.isBlank() || chat.busy) return
        followNewest = true
        viewModel.sendMessage(input)
        input = ""
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatDrawer(viewModel) { scope.launch { drawerState.close() } }
        },
    ) {
        Scaffold(
            modifier = Modifier.imePadding(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = stringResource(R.string.projects),
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                session?.title?.ifBlank { null }
                                    ?: stringResource(R.string.untitled_session),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.clickable { viewModel.openWorkspacePicker() },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    project?.name
                                        ?: workspaceRoot.ifBlank {
                                            stringResource(R.string.choose_workspace)
                                        },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    Icons.Filled.ArrowDropDown,
                                    contentDescription = stringResource(R.string.change_workspace),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = viewModel::openSessions) {
                            Icon(
                                Icons.AutoMirrored.Filled.List,
                                contentDescription = stringResource(R.string.sessions),
                            )
                        }
                        IconButton(onClick = viewModel::openSettings) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.settings),
                            )
                        }
                    },
                )
            },
        ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssistChip(
                    onClick = { agentDialog = true },
                    label = {
                        Text(session?.agent ?: stringResource(R.string.default_choice))
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.SmartToy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                AssistChip(
                    onClick = { modelDialog = true },
                    label = {
                        Text(
                            session?.modelId ?: stringResource(R.string.default_choice),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Memory,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(chat.messages.asReversed(), key = { it.id }) { message ->
                        MessageItem(message)
                    }

                    if (loading) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        }
                    }

                    if (chat.messages.isEmpty() && !loading) {
                        item {
                            Box(
                                modifier = Modifier.fillParentMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (project == null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            stringResource(R.string.empty_chat_no_workspace),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                        Button(onClick = viewModel::openWorkspacePicker) {
                                            Text(stringResource(R.string.choose_workspace))
                                        }
                                    }
                                } else {
                                    Text(
                                        stringResource(R.string.empty_chat),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (earlier != null) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                TextButton(onClick = viewModel::loadEarlierMessages) {
                                    Text(stringResource(R.string.load_earlier))
                                }
                            }
                        }
                    }
                }
            }

            pendingPermission?.let {
                PermissionCard(
                    request = it,
                    onAllow = { viewModel.answerPermission(it, "once") },
                    onAlways = { viewModel.answerPermission(it, "always") },
                    onReject = { viewModel.answerPermission(it, "reject") },
                )
            }

            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text(stringResource(R.string.message_hint)) },
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    if (chat.busy) {
                        FilledIconButton(onClick = viewModel::abort) {
                            Icon(Icons.Filled.Stop, contentDescription = stringResource(R.string.stop))
                        }
                    } else {
                        FilledIconButton(
                            onClick = { send() },
                            enabled = input.isNotBlank(),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.send),
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (agentDialog) {
        AgentDialog(
            agents = agents,
            selected = session?.agent,
            onDismiss = { agentDialog = false },
            onSelect = { id ->
                agentDialog = false
                viewModel.selectAgent(id)
            },
        )
    }

    if (modelDialog) {
        ModelDialog(
            models = models,
            selected = session?.modelId,
            onDismiss = { modelDialog = false },
            onSelect = { model ->
                modelDialog = false
                viewModel.selectModel(model)
            },
        )
    }
}

@Composable
private fun MessageItem(message: ChatMessage) {
    when {
        message.isUser -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                modifier = Modifier.widthIn(max = 340.dp),
            ) {
                SelectionContainer {
                    Text(
                        message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }

        message.isError -> AssistantCard(message) {
            Text(
                message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }

        message.isSystem -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                message.text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        else -> AssistantCard(message) {
            MessageBody(message)
        }
    }
}

@Composable
private fun AssistantCard(message: ChatMessage, content: @Composable () -> Unit) {
    val container = if (message.isError) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.surface
    val contentColor = if (message.isError) MaterialTheme.colorScheme.onErrorContainer
    else MaterialTheme.colorScheme.onSurface
    Card(
        colors = CardDefaults.cardColors(containerColor = container, contentColor = contentColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            message.modelId?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
private fun MessageBody(message: ChatMessage) {
    var reasoningOpen by remember(message.id) { mutableStateOf(false) }

    message.reasoning?.takeIf { it.isNotBlank() }?.let { reasoning ->
        Column {
            Row(
                modifier = Modifier.clickable { reasoningOpen = !reasoningOpen },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (reasoningOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.reasoning),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (reasoningOpen) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            reasoning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }

    message.parts.forEach { part ->
        if (part.type == "tool") part.tool?.let { ToolCard(it) }
    }

    if (message.text.isNotBlank()) {
        SelectionContainer {
            Text(
                message.text,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Default,
            )
        }
    } else if (message.parts.isEmpty() && message.reasoning.isNullOrBlank()) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
    }

    message.error?.takeIf { it.isNotBlank() }?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun ToolCard(tool: ToolPart) {
    var expanded by remember(tool.callId, tool.name) { mutableStateOf(false) }
    val statusColor = when (tool.status) {
        "error", "failed" -> MaterialTheme.colorScheme.error
        "completed", "success" -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }
    val statusText = when (tool.status) {
        "completed", "success" -> stringResource(R.string.tool_done)
        "error", "failed" -> stringResource(R.string.tool_error)
        "running", "pending" -> stringResource(R.string.tool_running)
        else -> tool.status.orEmpty()
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Build,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    tool.name.ifBlank { stringResource(R.string.tool_call) },
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                if (statusText.isNotBlank()) {
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }
            }

            val hasDetails = !tool.input.isNullOrBlank() || !tool.output.isNullOrBlank()
            if (hasDetails) {
                Text(
                    if (expanded) stringResource(R.string.hide_details) else stringResource(R.string.show_details),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { expanded = !expanded },
                )
                if (expanded) {
                    tool.input?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            stringResource(R.string.tool_input),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        CodeBlock(it)
                    }
                    tool.output?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            stringResource(R.string.tool_output),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        CodeBlock(it)
                    }
                } else {
                    val preview = tool.input?.takeIf { it.isNotBlank() } ?: tool.output.orEmpty()
                    Text(
                        preview,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(text: String) {
    SelectionContainer {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp),
        )
    }
}

@Composable
private fun PermissionCard(
    request: PermissionRequest,
    onAllow: () -> Unit,
    onAlways: () -> Unit,
    onReject: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.permissions),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                request.message ?: stringResource(
                    R.string.permission_ask,
                    request.action,
                    request.resources.joinToString(", "),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAllow) { Text(stringResource(R.string.permission_allow)) }
                TextButton(onClick = onAlways) { Text(stringResource(R.string.permission_always)) }
                TextButton(onClick = onReject) { Text(stringResource(R.string.permission_reject)) }
            }
        }
    }
}

@Composable
private fun AgentDialog(
    agents: List<com.geno1024.aigp.inspire.core.AgentInfo>,
    selected: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.agent)) },
        text = {
            if (agents.isEmpty()) {
                Text(stringResource(R.string.no_agents))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(agents, key = { it.id }) { agent ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(agent.id) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = agent.id == selected, onClick = { onSelect(agent.id) })
                            Column {
                                Text(agent.displayName, style = MaterialTheme.typography.bodyMedium)
                                agent.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun ModelDialog(
    models: List<ModelInfo>,
    selected: String?,
    onDismiss: () -> Unit,
    onSelect: (ModelInfo) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        if (query.isBlank()) models
        else models.filter {
            it.id.contains(query, ignoreCase = true) ||
                it.name?.contains(query, ignoreCase = true) == true ||
                it.providerId.contains(query, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.model)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_models)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Text(stringResource(R.string.no_models))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(filtered, key = { "${it.providerId}/${it.id}" }) { model ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(model) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = model.id == selected,
                                    onClick = { onSelect(model) },
                                )
                                Column {
                                    Text(
                                        model.name?.takeIf { it.isNotBlank() } ?: model.id,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        buildString {
                                            append(model.providerId)
                                            if (model.contextLimit > 0L) {
                                                append(" · ")
                                                append(formatTokens(model.contextLimit))
                                                append(" context")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}
