package com.geno1024.aigp.inspire.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.data.ServerProfile
import com.geno1024.aigp.inspire.data.Selections
import com.geno1024.aigp.inspire.data.SettingsRepository
import com.geno1024.aigp.inspire.data.SettingsRepository.Companion.sessionKey
import com.geno1024.aigp.inspire.core.AgentBackend
import com.geno1024.aigp.inspire.core.AgentBackends
import com.geno1024.aigp.inspire.core.AgentEvent
import com.geno1024.aigp.inspire.core.AgentInfo
import com.geno1024.aigp.inspire.core.ChatMessage
import com.geno1024.aigp.inspire.core.ChatState
import com.geno1024.aigp.inspire.core.FileEntry
import com.geno1024.aigp.inspire.core.ModelInfo
import com.geno1024.aigp.inspire.core.PermissionRequest
import com.geno1024.aigp.inspire.core.ServerInfo
import com.geno1024.aigp.inspire.core.Session
import com.geno1024.aigp.inspire.core.applyEvent
import com.geno1024.aigp.inspire.core.v2ErrorText
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

enum class Screen { Servers, Workspaces, Sessions, Chat, Settings }

enum class ConnectionState { Disconnected, Connecting, Connected }

data class ProjectRef(val path: String, val name: String)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = SettingsRepository(application)
    private val app = application
    private val json = Json { ignoreUnknownKeys = true }

    private val _servers = MutableStateFlow<List<ServerProfile>>(emptyList())
    val servers: StateFlow<List<ServerProfile>> = _servers.asStateFlow()

    private val _activeServer = MutableStateFlow<ServerProfile?>(null)
    val activeServer: StateFlow<ServerProfile?> = _activeServer.asStateFlow()

    private val _connection = MutableStateFlow(ConnectionState.Disconnected)
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()

    private val _serverInfo = MutableStateFlow<ServerInfo?>(null)
    val serverInfo: StateFlow<ServerInfo?> = _serverInfo.asStateFlow()

    private val _theme = MutableStateFlow("system")
    val theme: StateFlow<String> = _theme.asStateFlow()

    private val _language = MutableStateFlow("system")
    val language: StateFlow<String> = _language.asStateFlow()

    private val _screen = MutableStateFlow(Screen.Chat)
    val screen: StateFlow<Screen> = _screen.asStateFlow()



    private var settingsReturn = Screen.Chat

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _workspaceRoot = MutableStateFlow("")
    val workspaceRoot: StateFlow<String> = _workspaceRoot.asStateFlow()

    private val _browsePath = MutableStateFlow("")
    val browsePath: StateFlow<String> = _browsePath.asStateFlow()

    private val _folders = MutableStateFlow<List<FileEntry>>(emptyList())
    val folders: StateFlow<List<FileEntry>> = _folders.asStateFlow()

    private val _foldersLoading = MutableStateFlow(false)
    val foldersLoading: StateFlow<Boolean> = _foldersLoading.asStateFlow()

    private val _drawerProjects = MutableStateFlow<List<FileEntry>>(emptyList())
    val drawerProjects: StateFlow<List<FileEntry>> = _drawerProjects.asStateFlow()

    private val _drawerProjectsLoading = MutableStateFlow(false)
    val drawerProjectsLoading: StateFlow<Boolean> = _drawerProjectsLoading.asStateFlow()

    private val _creatingProject = MutableStateFlow(false)
    val creatingProject: StateFlow<Boolean> = _creatingProject.asStateFlow()

    private val _createProjectError = MutableStateFlow<String?>(null)
    val createProjectError: StateFlow<String?> = _createProjectError.asStateFlow()

    private val _project = MutableStateFlow<ProjectRef?>(null)
    val project: StateFlow<ProjectRef?> = _project.asStateFlow()

    /** Path of the project row currently being opened, so the list can show progress. */
    private val _openingProject = MutableStateFlow<String?>(null)
    val openingProject: StateFlow<String?> = _openingProject.asStateFlow()

    /** Project last opened on this server, highlighted in the project list. */
    private val _lastProjectPath = MutableStateFlow<String?>(null)
    val lastProjectPath: StateFlow<String?> = _lastProjectPath.asStateFlow()

    private val _sessions = MutableStateFlow<List<Session>>(emptyList())
    val sessions: StateFlow<List<Session>> = _sessions.asStateFlow()

    private val _sessionsLoading = MutableStateFlow(false)
    val sessionsLoading: StateFlow<Boolean> = _sessionsLoading.asStateFlow()

    private val _sessionStatuses = MutableStateFlow<Map<String, String>>(emptyMap())
    val sessionStatuses: StateFlow<Map<String, String>> = _sessionStatuses.asStateFlow()

    private val _activeSession = MutableStateFlow<Session?>(null)
    val activeSession: StateFlow<Session?> = _activeSession.asStateFlow()

    private val _chat = MutableStateFlow(ChatState())
    val chat: StateFlow<ChatState> = _chat.asStateFlow()

    private val _messagesLoading = MutableStateFlow(false)
    val messagesLoading: StateFlow<Boolean> = _messagesLoading.asStateFlow()

    private val _earlierCursor = MutableStateFlow<String?>(null)
    val earlierCursor: StateFlow<String?> = _earlierCursor.asStateFlow()

    private val _agents = MutableStateFlow<List<AgentInfo>>(emptyList())
    val agents: StateFlow<List<AgentInfo>> = _agents.asStateFlow()

    private val _models = MutableStateFlow<List<ModelInfo>>(emptyList())
    val models: StateFlow<List<ModelInfo>> = _models.asStateFlow()

    private val _permissions = MutableStateFlow<List<PermissionRequest>>(emptyList())
    val permissions: StateFlow<List<PermissionRequest>> = _permissions.asStateFlow()

    private var client: AgentBackend? = null
    private var eventJob: Job? = null
    private var openProjectJob: Job? = null
    private var selections = Selections()

    init {
        viewModelScope.launch {
            repo.servers.collect { _servers.value = it }
        }
        viewModelScope.launch {
            repo.theme.collect { _theme.value = it }
        }
        viewModelScope.launch {
            repo.language.collect { _language.value = it }
        }
        viewModelScope.launch {
            selections = repo.selections.first()
            val servers = repo.servers.first()
            val activeId = repo.activeServerId.first()
            val profile = servers.firstOrNull { it.id == activeId }
            if (profile != null) connect(profile, persistNew = false)
        }
    }

    // ---------------------------------------------------------------------
    // Connection
    // ---------------------------------------------------------------------

    fun connect(
        profile: ServerProfile,
        persistNew: Boolean,
        onComplete: ((ok: Boolean, error: String?) -> Unit)? = null,
        afterConnect: Screen? = null,
    ) {
        if (_connection.value == ConnectionState.Connecting) {
            onComplete?.invoke(false, app.getString(R.string.connecting))
            return
        }
        eventJob?.cancel()
        eventJob = null
        openProjectJob?.cancel()
        openProjectJob = null
        client = null
        _activeServer.value = profile
        _connection.value = ConnectionState.Connecting
        _message.value = null
        _project.value = null
        _activeSession.value = null
        _sessions.value = emptyList()
        _sessionStatuses.value = emptyMap()
        _chat.value = ChatState()
        _permissions.value = emptyList()
        viewModelScope.launch {
            var error: String? = null
            val ok = try {
                val created = AgentBackends.create(
                    profile.backendInfo,
                    profile.url,
                    profile.username,
                    profile.password,
                )
                val info = withContext(Dispatchers.IO) { created.health() }
                client = created
                _serverInfo.value = info
                _connection.value = ConnectionState.Connected
                if (persistNew) repo.upsertServer(profile)
                repo.setActiveServer(profile.id)
                selections = repo.selections.first()
                // Picking a workspace is an explicit step; don't jump into the old chat.
                enterWorkspace(profile, restoreLast = afterConnect == null)
                startEvents()
                if (afterConnect != null) _screen.value = afterConnect
                true
            } catch (e: Throwable) {
                error = describe(e)
                _connection.value = ConnectionState.Disconnected
                if (onComplete == null) _message.value = error
                false
            }
            onComplete?.invoke(ok, error)
        }
    }

    fun connectSaved(profile: ServerProfile) = connect(profile, persistNew = false)

    fun saveServer(profile: ServerProfile) {
        viewModelScope.launch { repo.upsertServer(profile) }
    }

    /**
     * Second connection level: the folder on the server that holds several projects.
     *
     * A remembered folder skips the picker; otherwise browsing starts at the server's
     * default directory and the user confirms the folder to use.
     */
    private suspend fun enterWorkspace(profile: ServerProfile, restoreLast: Boolean) {
        _agents.value = emptyList()
        _models.value = emptyList()
        // Chat is the landing screen. The remembered workspace only preloads the
        // project list for the drawer; switching ws is always an explicit action.
        val remembered = selections.workspaceRoots[profile.id].orEmpty().trim()
        val root = remembered.ifBlank {
            withContext(Dispatchers.IO) {
                runCatching { client?.location()?.directory }.getOrNull()
            }.orEmpty().trim().ifBlank { "/" }
        }
        _workspaceRoot.value = remembered
        _browsePath.value = root
        _lastProjectPath.value = selections.lastProjects[profile.id]
        loadFolders(root)
        refreshDrawerProjects()
        val last = selections.lastProjects[profile.id]
        if (restoreLast && remembered.isNotBlank() && !last.isNullOrBlank()) {
            restoreChat(profile, last)
        }
    }

    /** Bring the saved project and its last session back into the landing chat. */
    private fun restoreChat(profile: ServerProfile, path: String) {
        val c = client ?: return
        _project.value = ProjectRef(path, path.trimEnd('/').substringAfterLast('/').ifBlank { path })
        loadAgentsAndModels()
        viewModelScope.launch {
            try {
                val sessions = withContext(Dispatchers.IO) { c.sessions(path) }
                val statuses = withContext(Dispatchers.IO) {
                    runCatching { c.sessionStatuses(path) }.getOrDefault(emptyMap())
                }
                _sessions.value = sessions.sortedByDescending { it.updated }
                _sessionStatuses.value = statuses
                val lastId = selections.lastSessions[sessionKey(profile.id, path)]
                val target = sessions.firstOrNull { it.id == lastId } ?: sessions.firstOrNull()
                if (target != null) openSession(target)
            } catch (e: Throwable) {
                _message.value = describe(e)
            }
        }
    }

    fun disconnect() {
        eventJob?.cancel()
        eventJob = null
        openProjectJob?.cancel()
        openProjectJob = null
        client = null
        viewModelScope.launch { repo.setActiveServer(null) }
        _activeServer.value = null
        _connection.value = ConnectionState.Disconnected
        _serverInfo.value = null
        _project.value = null
        _activeSession.value = null
        _sessions.value = emptyList()
        _sessionStatuses.value = emptyMap()
        _chat.value = ChatState()
        _permissions.value = emptyList()
        _agents.value = emptyList()
        _models.value = emptyList()
        _workspaceRoot.value = ""
        _browsePath.value = ""
        _folders.value = emptyList()
        _drawerProjects.value = emptyList()
        _openingProject.value = null
        _lastProjectPath.value = null
        _screen.value = Screen.Servers
    }

    fun removeServer(profile: ServerProfile) {
        viewModelScope.launch {
            repo.removeServer(profile.id)
            if (_activeServer.value?.id == profile.id) disconnect()
        }
    }

    fun dismissMessage() {
        _message.value = null
    }

    fun openSettings() {
        settingsReturn = _screen.value
        _screen.value = Screen.Settings
    }

    fun closeSettings() {
        _screen.value = settingsReturn
    }

    fun setTheme(theme: String) {
        viewModelScope.launch { repo.setTheme(theme) }
    }

    fun setLanguage(language: String) {
        viewModelScope.launch { repo.setLanguage(language) }
    }

    // ---------------------------------------------------------------------
    // Workspace and projects
    // ---------------------------------------------------------------------

    /**
     * Top-left entry in chat: pick an existing connection or add a new one.
     * The connection then leads to its workspace folder picker.
     */
    fun openWorkspacePicker() {
        openProjectJob?.cancel()
        _openingProject.value = null
        _screen.value = Screen.Servers
    }

    fun closeWorkspacePicker() {
        _screen.value = Screen.Chat
    }

    /** Opens the folder browser for the current connection. */
    fun openWorkspaces() {
        openProjectJob?.cancel()
        _openingProject.value = null
        val start = _workspaceRoot.value.ifBlank { _browsePath.value }.ifBlank { "/" }
        _browsePath.value = start
        _screen.value = Screen.Workspaces
        loadFolders(start)
    }

    /** Back from the folder browser returns to the connection list. */
    fun closeWorkspaces() {
        _screen.value = Screen.Servers
    }

    /** Confirms the folder currently being browsed as the workspace root. */
    fun useWorkspaceFolder() {
        val path = _browsePath.value.trim().trimEnd('/').ifBlank { "/" }
        _workspaceRoot.value = path
        _browsePath.value = path
        _project.value = null
        _activeSession.value = null
        _chat.value = ChatState()
        _permissions.value = emptyList()
        _sessionStatuses.value = emptyMap()
        _lastProjectPath.value = null
        _openingProject.value = null
        val server = _activeServer.value
        if (server != null) viewModelScope.launch { repo.setWorkspaceRoot(server.id, path) }
        _screen.value = Screen.Chat
        loadFolders(path)
        refreshDrawerProjects()
    }

    fun browseTo(path: String) {
        _browsePath.value = path
        loadFolders(path)
    }

    fun browseUp() {
        val current = _browsePath.value
        val parent = when {
            current.isBlank() || current == "/" -> "/"
            else -> current.trimEnd('/').substringBeforeLast('/', "/").ifBlank { "/" }
        }
        browseTo(parent)
    }

    fun refreshFolders() {
        loadFolders(_browsePath.value)
    }

    fun refreshProjects() {
        loadFolders(_workspaceRoot.value)
        refreshDrawerProjects()
    }

    /** Projects shown in the chat drawer come from the workspace root, not the browser path. */
    fun refreshDrawerProjects() {
        val path = _workspaceRoot.value
        if (path.isBlank()) {
            _drawerProjects.value = emptyList()
            return
        }
        val c = client ?: return
        _drawerProjectsLoading.value = true
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) {
                    c.listDirectory(path).filter { it.isDirectory }.sortedBy { it.name.lowercase() }
                }
                _drawerProjects.value = entries
            } catch (e: Throwable) {
                _drawerProjects.value = emptyList()
                _message.value = app.getString(R.string.error_load_folders, describe(e))
            } finally {
                _drawerProjectsLoading.value = false
            }
        }
    }

    /**
     * Creates a project folder under the current workspace root, then opens it.
     *
     * The backend has no "create project" call, so this materialises the folder
     * with a placeholder file. A name that already exists is rejected instead of
     * silently reopening the old project.
     */
    fun createProject(name: String, onCreated: () -> Unit = {}) {
        if (_creatingProject.value) return
        val trimmed = name.trim()
        val workspace = _workspaceRoot.value.trim().trimEnd('/').ifBlank { "/" }
        val c = client ?: return
        val invalid = when {
            trimmed.isBlank() -> app.getString(R.string.new_project_name_required)
            trimmed == "." || trimmed == ".." -> app.getString(R.string.new_project_name_invalid)
            '/' in trimmed || '\\' in trimmed -> app.getString(R.string.new_project_name_invalid)
            else -> null
        }
        if (invalid != null) {
            _createProjectError.value = invalid
            return
        }
        _createProjectError.value = null
        _creatingProject.value = true
        viewModelScope.launch {
            try {
                val created = withContext(Dispatchers.IO) {
                    val exists = c.listDirectory(workspace)
                        .any { it.isDirectory && it.name == trimmed }
                    if (exists) null else c.createProject(workspace, trimmed)
                }
                if (created == null) {
                    _createProjectError.value = app.getString(R.string.new_project_exists, trimmed)
                    return@launch
                }
                _drawerProjects.value = (_drawerProjects.value + created)
                    .distinctBy { it.absolutePath }
                    .sortedBy { it.name.lowercase() }
                onCreated()
                openProject(created.absolutePath)
            } catch (e: Throwable) {
                _createProjectError.value = app.getString(R.string.new_project_failed, describe(e))
            } finally {
                _creatingProject.value = false
            }
        }
    }

    fun clearCreateProjectError() {
        _createProjectError.value = null
    }

    private fun loadFolders(path: String) {
        if (path.isBlank()) return
        val c = client ?: return
        _foldersLoading.value = true
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) {
                    c.listDirectory(path).filter { it.isDirectory }.sortedBy { it.name.lowercase() }
                }
                if (_browsePath.value == path) _folders.value = entries
            } catch (e: Throwable) {
                if (_browsePath.value == path) _folders.value = emptyList()
                _message.value = app.getString(R.string.error_load_folders, describe(e))
            } finally {
                _foldersLoading.value = false
            }
        }
    }

    /**
     * Selecting a project goes straight into its chat: resume the project's newest
     * session, or create one when the project has none yet.
     */
    fun openProject(path: String) {
        if (path.isBlank() || _openingProject.value != null) return
        val c = client ?: return
        val name = path.trimEnd('/').substringAfterLast('/').ifBlank { path }
        _project.value = ProjectRef(path, name)
        _activeSession.value = null
        _chat.value = ChatState()
        _permissions.value = emptyList()
        _sessionStatuses.value = emptyMap()
        _openingProject.value = path
        _lastProjectPath.value = path
        val server = _activeServer.value
        if (server != null) viewModelScope.launch { repo.setLastProject(server.id, path) }
        loadAgentsAndModels()
        openProjectJob?.cancel()
        openProjectJob = viewModelScope.launch {
            try {
                val sessions = withContext(Dispatchers.IO) { c.sessions(path) }
                val statuses = withContext(Dispatchers.IO) {
                    runCatching { c.sessionStatuses(path) }.getOrDefault(emptyMap())
                }
                _sessions.value = sessions.sortedByDescending { it.updated }
                _sessionStatuses.value = statuses
                val lastId = server?.let { selections.lastSessions[sessionKey(it.id, path)] }
                val target = sessions.firstOrNull { it.id == lastId } ?: sessions.firstOrNull()
                val session = target ?: withContext(Dispatchers.IO) {
                    c.createSession(directory = path)
                }.also { _sessions.value = listOf(it) + _sessions.value }
                openSession(session)
            } catch (e: Throwable) {
                _message.value = describe(e)
            } finally {
                _openingProject.value = null
            }
        }
    }

    /** Chat is the landing screen; the drawer holds the project list. */
    fun backToChat() {
        _screen.value = Screen.Chat
        refreshDrawerProjects()
    }

    /** The session list is a secondary entry inside a project's chat. */
    fun openSessions() {
        _screen.value = Screen.Sessions
        refreshSessions()
    }

    fun closeSessions() {
        _screen.value = Screen.Chat
    }

    // ---------------------------------------------------------------------
    // Sessions
    // ---------------------------------------------------------------------

    fun refreshSessions() {
        val project = _project.value ?: return
        val c = client ?: return
        _sessionsLoading.value = true
        viewModelScope.launch {
            try {
                val sessions = withContext(Dispatchers.IO) { c.sessions(project.path) }
                val statuses = withContext(Dispatchers.IO) {
                    runCatching { c.sessionStatuses(project.path) }.getOrDefault(emptyMap())
                }
                _sessions.value = sessions.sortedByDescending { it.updated }
                _sessionStatuses.value = statuses
                _activeSession.value?.let { active ->
                    sessions.firstOrNull { it.id == active.id }?.let { _activeSession.value = it }
                }
            } catch (e: Throwable) {
                _message.value = app.getString(R.string.error_load_sessions, describe(e))
            } finally {
                _sessionsLoading.value = false
            }
        }
    }

    fun openSession(session: Session) {
        _activeSession.value = session
        _chat.value = ChatState(busy = _sessionStatuses.value[session.id] == "running")
        _earlierCursor.value = null
        _permissions.value = emptyList()
        _screen.value = Screen.Chat
        val server = _activeServer.value
        val project = _project.value
        if (server != null && project != null) {
            viewModelScope.launch {
                repo.setLastSession(server.id, project.path, session.id)
            }
        }
        loadMessages(session.id)
        loadPermissions()
    }

    fun newSession(title: String? = null) {
        val project = _project.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            try {
                val session = withContext(Dispatchers.IO) {
                    c.createSession(
                        directory = project.path,
                        title = title?.takeIf { it.isNotBlank() },
                    )
                }
                _sessions.value = listOf(session) + _sessions.value.filterNot { it.id == session.id }
                openSession(session)
            } catch (e: Throwable) {
                _message.value = describe(e)
            }
        }
    }

    fun renameSession(session: Session, title: String) {
        if (title.isBlank()) return
        val c = client ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { c.renameSession(session.id, title.trim()) }
                _sessions.value = _sessions.value.map {
                    if (it.id == session.id) it.copy(title = title.trim()) else it
                }
                if (_activeSession.value?.id == session.id) {
                    _activeSession.value = _activeSession.value?.copy(title = title.trim())
                }
            } catch (e: Throwable) {
                _message.value = describe(e)
            }
        }
    }

    fun deleteSession(session: Session) {
        val c = client ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { c.deleteSession(session.id) }
                _sessions.value = _sessions.value.filterNot { it.id == session.id }
                if (_activeSession.value?.id == session.id) {
                    _activeSession.value = null
                    _chat.value = ChatState()
                    _permissions.value = emptyList()
                    _screen.value = Screen.Sessions
                }
            } catch (e: Throwable) {
                _message.value = describe(e)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Chat
    // ---------------------------------------------------------------------

    private fun loadMessages(sessionId: String) {
        val c = client ?: return
        _messagesLoading.value = true
        viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) { c.messages(sessionId, 200) }
                val busy = _sessionStatuses.value[sessionId] == "running"
                _chat.value = ChatState(messages = page.items, busy = busy)
                _earlierCursor.value = page.next
            } catch (e: Throwable) {
                _message.value = app.getString(R.string.error_load_messages, describe(e))
            } finally {
                _messagesLoading.value = false
            }
        }
    }

    fun loadEarlierMessages() {
        val session = _activeSession.value ?: return
        val cursor = _earlierCursor.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) { c.messages(session.id, 200, cursor) }
                val known = _chat.value.messages.mapTo(HashSet()) { it.id }
                val older = page.items.filterNot { it.id in known }
                _chat.value = _chat.value.copy(messages = older + _chat.value.messages)
                _earlierCursor.value = page.next
            } catch (e: Throwable) {
                _message.value = app.getString(R.string.error_load_messages, describe(e))
            }
        }
    }

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val session = _activeSession.value ?: return
        val c = client ?: return
        val tempId = "user-${System.currentTimeMillis()}"
        _chat.value = _chat.value.copy(
            messages = _chat.value.messages + ChatMessage(
                id = tempId,
                role = "user",
                text = trimmed,
                time = com.geno1024.aigp.inspire.core.MessageTime(System.currentTimeMillis()),
            ),
            busy = true,
        )
        viewModelScope.launch {
            try {
                val sent = withContext(Dispatchers.IO) { c.sendPrompt(session.id, trimmed) }
                _chat.value = replaceOptimistic(_chat.value, tempId, sent.id)
            } catch (e: Throwable) {
                _chat.value = _chat.value.copy(
                    messages = _chat.value.messages.filterNot { it.id == tempId },
                    busy = false,
                )
                _message.value = app.getString(R.string.message_send_failed, describe(e))
            }
        }
    }

    private fun replaceOptimistic(state: ChatState, tempId: String, realId: String): ChatState {
        if (realId == tempId) return state
        val index = state.messages.indexOfFirst { it.id == tempId }
        if (index < 0) return state
        if (state.messages.any { it.id == realId }) {
            return state.copy(messages = state.messages.filterNot { it.id == tempId })
        }
        val next = state.messages.toMutableList()
        next[index] = next[index].copy(id = realId)
        return state.copy(messages = next)
    }

    fun abort() {
        val session = _activeSession.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { c.abort(session.id) } }
            _chat.value = _chat.value.copy(busy = false)
        }
    }

    // ---------------------------------------------------------------------
    // Agents, models, permissions
    // ---------------------------------------------------------------------

    private fun loadAgentsAndModels() {
        val project = _project.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            _agents.value = runCatching {
                withContext(Dispatchers.IO) { c.agents(project.path) }
            }.getOrDefault(emptyList()).filterNot { it.hidden }
            _models.value = runCatching {
                withContext(Dispatchers.IO) { c.models() }
            }.getOrDefault(emptyList())
        }
    }

    fun selectAgent(agentId: String) {
        val session = _activeSession.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { c.switchAgent(session.id, agentId) }
                updateActiveAgent(agentId)
                _sessions.value = _sessions.value.map {
                    if (it.id == session.id) it.copy(agent = agentId) else it
                }
            } catch (e: Throwable) {
                _message.value = describe(e)
            }
        }
    }

    fun selectModel(model: ModelInfo) {
        val session = _activeSession.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { c.switchModel(session.id, model.providerId, model.id) }
                _activeSession.value = _activeSession.value?.copy(
                    providerId = model.providerId,
                    modelId = model.id,
                )
                _sessions.value = _sessions.value.map {
                    if (it.id == session.id) {
                        it.copy(providerId = model.providerId, modelId = model.id)
                    } else {
                        it
                    }
                }
            } catch (e: Throwable) {
                _message.value = describe(e)
            }
        }
    }

    private fun updateActiveAgent(agentId: String) {
        _activeSession.value = _activeSession.value?.copy(agent = agentId)
    }

    private fun loadPermissions() {
        val project = _project.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            val list = runCatching {
                withContext(Dispatchers.IO) { c.pendingPermissions(project.path) }
            }.getOrDefault(emptyList())
            _permissions.value = list
        }
    }

    fun answerPermission(request: PermissionRequest, reply: String) {
        val decision = when (reply) {
            "always" -> "always"
            "reject" -> "reject"
            else -> "once"
        }
        val c = client ?: return
        _permissions.value = _permissions.value.filterNot { it.id == request.id }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    c.replyPermission(request.sessionId, request.id, decision)
                }
            } catch (e: Throwable) {
                _message.value = describe(e)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Event stream
    // ---------------------------------------------------------------------

    private fun startEvents() {
        val c = client ?: return
        eventJob?.cancel()
        eventJob = viewModelScope.launch {
            c.events().collect { event -> handleEvent(event) }
        }
    }

    private fun handleEvent(event: AgentEvent) {
        val sid = event.string("sessionID")
        val active = _activeSession.value?.id

        when (event.type) {
            "session.execution.started" -> if (sid != null) {
                _sessionStatuses.value = _sessionStatuses.value + (sid to "running")
            }

            "session.execution.succeeded", "session.execution.failed",
            "session.execution.interrupted" -> if (sid != null) {
                _sessionStatuses.value = _sessionStatuses.value - sid
                if (event.type == "session.execution.failed") {
                    v2ErrorText(event.data["error"])?.let { _message.value = it }
                }
                if (sid == active) refreshSessionsQuietly()
            }

            "session.renamed" -> {
                val title = event.string("title") ?: return
                _sessions.value = _sessions.value.map {
                    if (it.id == sid) it.copy(title = title) else it
                }
                if (sid == active) {
                    _activeSession.value = _activeSession.value?.copy(title = title)
                }
            }

            "permission.asked" -> {
                if (!belongsToCurrentProject(event)) return
                val request = runCatching {
                    json.decodeFromString(PermissionRequest.serializer(), event.data.toString())
                }.getOrNull()
                if (request != null) {
                    _permissions.value = _permissions.value.filterNot { it.id == request.id } + request
                }
                loadPermissions()
            }

            "permission.replied" -> {
                val requestId = event.string("requestID") ?: return
                _permissions.value = _permissions.value.filterNot { it.id == requestId }
            }

            "session.error" -> {
                v2ErrorText(event.data["error"])?.let { _message.value = it }
            }
        }

        if (sid != null && sid == active) {
            _chat.value = _chat.value.applyEvent(event, sid)
        }
    }

    private fun belongsToCurrentProject(event: AgentEvent): Boolean {
        val directory = event.directory ?: return true
        val project = _project.value?.path ?: return true
        return directory.trimEnd('/') == project.trimEnd('/')
    }

    private fun refreshSessionsQuietly() {        val project = _project.value ?: return
        val c = client ?: return
        viewModelScope.launch {
            val sessions = runCatching {
                withContext(Dispatchers.IO) { c.sessions(project.path) }
            }.getOrNull() ?: return@launch
            _sessions.value = sessions.sortedByDescending { it.updated }
            sessions.firstOrNull { it.id == _activeSession.value?.id }?.let {
                _activeSession.value = it
            }
        }
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private fun describe(error: Throwable): String {
        val text = (error.message ?: error.javaClass.simpleName).trim()
        val unauthorized = text.contains("HTTP 401") || text.contains("HTTP 403")
        val network = error is IOException && !unauthorized &&
            !text.contains("HTTP ")
        return when {
            unauthorized -> app.getString(R.string.error_unauthorized)
            network -> app.getString(R.string.error_network)
            else -> app.getString(R.string.error_generic, text)
        }
    }

    override fun onCleared() {
        eventJob?.cancel()
        super.onCleared()
    }
}
