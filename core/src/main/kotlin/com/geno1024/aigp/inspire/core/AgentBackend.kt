package com.geno1024.aigp.inspire.core

import kotlinx.coroutines.flow.Flow

/**
 * The operations Inspire needs from a coding-agent backend.
 *
 * Adapters translate their own protocol into these models and [AgentEvent]s.
 * The app depends only on this interface, so adding a backend means adding an
 * adapter and one entry in [AgentBackends].
 */
interface AgentBackend {
    suspend fun health(): ServerInfo
    suspend fun location(): LocationInfo
    suspend fun listDirectory(directory: String): List<FileEntry>
    suspend fun createProject(workspaceRoot: String, name: String): FileEntry
    suspend fun sessions(directory: String, limit: Int = 200): List<Session>
    suspend fun sessionStatuses(directory: String): Map<String, String>
    suspend fun createSession(
        directory: String,
        title: String? = null,
        agent: String? = null,
        providerId: String? = null,
        modelId: String? = null,
    ): Session

    suspend fun renameSession(id: String, title: String)
    suspend fun deleteSession(id: String): Boolean
    suspend fun messages(
        sessionId: String,
        limit: Int = 200,
        before: String? = null,
    ): MessagesPage

    suspend fun sendPrompt(sessionId: String, text: String): ChatMessage
    suspend fun abort(sessionId: String): Boolean
    suspend fun agents(directory: String): List<AgentInfo>
    suspend fun models(): List<ModelInfo>
    suspend fun switchAgent(sessionId: String, agent: String)
    suspend fun switchModel(sessionId: String, providerId: String, modelId: String)
    suspend fun pendingPermissions(directory: String): List<PermissionRequest>
    suspend fun replyPermission(
        sessionId: String,
        requestId: String,
        decision: String,
        message: String? = null,
    )

    fun events(): Flow<AgentEvent>
}

/** Static metadata for one backend, used by the server picker. */
data class BackendInfo(
    val id: String,
    val displayName: String,
    val defaultPort: Int? = null,
    val usernameHint: String? = null,
)

/**
 * The backends this build knows how to talk to.
 *
 * Currently only OpenCode is implemented. Add an adapter and list it here to
 * make it selectable in the UI; no screen names a specific backend.
 */
object AgentBackends {
    const val OPENCODE_ID = "opencode"

    val available: List<BackendInfo> = listOf(
        BackendInfo(
            id = OPENCODE_ID,
            displayName = "OpenCode",
            defaultPort = 4096,
            usernameHint = "opencode",
        ),
    )

    /** Falls back to the first backend for profiles saved before the field existed. */
    fun info(id: String?): BackendInfo =
        available.firstOrNull { it.id == id } ?: available.first()

    fun create(info: BackendInfo, url: String, username: String?, password: String?): AgentBackend =
        when (info.id) {
            OPENCODE_ID -> OpenCodeClient(url, username, password)
            else -> error("Unsupported backend: ${info.id}")
        }
}
