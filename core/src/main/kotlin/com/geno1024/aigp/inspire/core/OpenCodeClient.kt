package com.geno1024.aigp.inspire.core

import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * OpenCode 2.x adapter for [AgentBackend].
 *
 * Everything here is plain Kotlin so a desktop client can reuse the same data
 * layer. Android-specific concerns (DataStore, notifications) live in `:app`.
 */
class OpenCodeClient(
    serverUrl: String,
    username: String? = null,
    password: String? = null,
) : AgentBackend {
    val transport = HttpTransport(serverUrl, username, password)
    private val json = transport.json

    override suspend fun health(): ServerInfo {
        val info = transport.execute("GET", "/api/info") { text ->
            json.decodeFromString(V2Info.serializer(), text)
        }
        return ServerInfo(version = info.version, hostname = info.hostname, urls = info.urls)
    }

    override suspend fun location(): LocationInfo =
        transport.execute("GET", "/api/location") { text ->
            if (text.isBlank()) LocationInfo()
            else json.decodeFromString(V2LocationInfo.serializer(), text).let { info ->
                LocationInfo(directory = info.directory, project = info.project?.toProject())
            }
        }

    suspend fun projects(): List<Project> =
        transport.execute("GET", "/api/project") { text ->
            if (text.isBlank()) emptyList()
            else json.decodeFromString(ListSerializer(V2Project.serializer()), text).map { it.toProject() }
        }

    /**
     * Lists the direct children of [directory] on the server. Entries come back
     * relative to it; [FileEntry.absolutePath] is the path the app stores.
     */
    override suspend fun listDirectory(directory: String): List<FileEntry> {
        val root = directory.trimEnd('/').ifEmpty { "/" }
        return transport.execute(
            "GET",
            "/api/fs/list",
            headers = transport.headersFor(root),
        ) { text ->
            if (text.isBlank()) emptyList()
            else json.decodeFromString(V2EntriesEnvelope.serializer(), text).data.mapNotNull { entry ->
                val relative = entry.path.trimEnd('/')
                val name = relative.substringAfterLast('/')
                if (name.isBlank()) return@mapNotNull null
                val absolute = if (root == "/") "/$relative" else "$root/$relative"
                FileEntry(
                    name = name,
                    path = entry.path,
                    absolutePath = absolute,
                    isDirectory = entry.type == "directory",
                )
            }
        }
    }

    override suspend fun createProject(workspaceRoot: String, name: String): FileEntry {
        val absolute = projectDirectory(workspaceRoot, name)
        val placeholder = "$absolute/.gitkeep"
        transport.executeBytes(
            "POST",
            "/api/experimental/fs/write${transport.query(mapOf("path" to placeholder))}",
            body = ByteArray(0),
            contentType = "application/octet-stream",
            headers = transport.headersFor(workspaceRoot.trimEnd('/').ifEmpty { "/" }),
        )
        return FileEntry(
            name = name.trim(),
            path = name.trim(),
            absolutePath = absolute,
            isDirectory = true,
        )
    }

    override suspend fun sessions(directory: String, limit: Int): List<Session> =
        transport.execute(
            "GET",
            "/api/session${transport.query(mapOf(
                "limit" to limit.toString(),
                "order" to "desc",
                // The header picks the location, but the list route needs the
                // explicit filter or it returns sessions from every directory.
                "directory" to directory,
            ))}",
            headers = transport.headersFor(directory),
        ) { text ->
            if (text.isBlank()) emptyList()
            else json.decodeFromString(V2SessionsEnvelope.serializer(), text).data
                .map { it.toSession() }
                .filter { sessionBelongsTo(directory, it.directory) }
        }

    suspend fun session(id: String): Session =
        transport.execute("GET", "/api/session/$id") { text ->
            json.decodeFromString(V2SessionEnvelope.serializer(), text).data.toSession()
        }

    override suspend fun sessionStatuses(directory: String): Map<String, String> =
        transport.execute(
            "GET",
            "/api/session/active",
            headers = transport.headersFor(directory),
        ) { text ->
            if (text.isBlank()) emptyMap()
            else {
                val obj = json.parseToJsonElement(text).jsonObject["data"]?.jsonObject
                obj?.entries?.mapNotNull { (id, value) ->
                    val type = runCatching { value.jsonObject["type"]?.jsonPrimitive?.contentOrNull }
                        .getOrNull()
                    if (type == null) null else id to type
                }?.toMap() ?: emptyMap()
            }
        }

    override suspend fun createSession(
        directory: String,
        title: String?,
        agent: String?,
        providerId: String?,
        modelId: String?,
    ): Session {
        val body = buildJsonObject {
            if (!title.isNullOrBlank()) put("title", title)
            if (!agent.isNullOrBlank()) put("agent", agent)
            if (!providerId.isNullOrBlank() && !modelId.isNullOrBlank()) {
                put("model", buildJsonObject {
                    put("providerID", providerId)
                    put("id", modelId)
                })
            }
            put("location", buildJsonObject { put("directory", directory) })
        }
        return transport.execute(
            "POST",
            "/api/session",
            body = body.toString(),
            readTimeoutSeconds = 120L,
        ) { text ->
            json.decodeFromString(V2SessionEnvelope.serializer(), text).data.toSession()
        }
    }

    override suspend fun renameSession(id: String, title: String) {
        transport.execute(
            "PATCH",
            "/api/session/$id",
            body = buildJsonObject { put("title", title) }.toString(),
        ) {}
    }

    override suspend fun deleteSession(id: String): Boolean =
        runCatching {
            transport.execute("DELETE", "/api/session/$id") {}
            true
        }.getOrDefault(false)

    /** Latest page of messages, oldest first. [before] fetches the page before it. */
    override suspend fun messages(
        sessionId: String,
        limit: Int,
        before: String?,
    ): MessagesPage {
        val path = "/api/session/$sessionId/message" +
            transport.query(
                mapOf(
                    "limit" to limit.coerceIn(1, 200).toString(),
                    "order" to "desc",
                    "cursor" to before,
                ),
            )
        return transport.execute("GET", path) { text ->
            if (text.isBlank()) return@execute MessagesPage(emptyList(), null)
            val envelope = runCatching {
                json.decodeFromString(V2SessionMessagesEnvelope.serializer(), text)
            }.getOrNull() ?: return@execute MessagesPage(emptyList(), null)
            // The server returns newest first; the transcript renders oldest first.
            val page = envelope.data.mapNotNull { element ->
                (element as? JsonObject)?.let { v2MessageToChatMessage(sessionId, it) }
            }.reversed()
            MessagesPage(page, envelope.cursor.next)
        }
    }

    /** Loads every message, oldest first. Only used for short sessions / export. */
    suspend fun allMessages(sessionId: String): List<ChatMessage> {
        val all = ArrayDeque<ChatMessage>()
        var cursor: String? = null
        while (true) {
            val page = messages(sessionId, 200, cursor)
            for (message in page.items.asReversed()) all.addFirst(message)
            cursor = page.next
            if (cursor == null) break
        }
        return all.toList()
    }

    /** Returns the optimistic user message id together with the inbox id, if any. */
    override suspend fun sendPrompt(sessionId: String, text: String): ChatMessage =
        transport.execute(
            "POST",
            "/api/session/$sessionId/prompt",
            body = buildJsonObject { put("text", text) }.toString(),
        ) { body ->
            val inbox = runCatching {
                json.decodeFromString(V2InboxEnvelope.serializer(), body).data
            }.getOrNull()
            val id = inbox?.id?.takeIf { it.isNotBlank() } ?: "user-${System.currentTimeMillis()}"
            ChatMessage(
                id = id,
                role = "user",
                text = text,
                time = MessageTime(created = inbox?.time?.created?.toLong() ?: System.currentTimeMillis()),
            )
        }

    override suspend fun abort(sessionId: String): Boolean =
        runCatching {
            transport.execute("POST", "/api/session/$sessionId/interrupt") { body ->
                if (body.isBlank()) true
                else json.decodeFromString(V2Interrupt.serializer(), body).interrupted
            }
        }.getOrDefault(false)

    override suspend fun agents(directory: String): List<AgentInfo> =
        transport.execute(
            "GET",
            "/api/agent",
            headers = transport.headersFor(directory),
        ) { text ->
            if (text.isBlank()) emptyList()
            else json.decodeFromString(V2AgentsEnvelope.serializer(), text).data.map { it.toAgentInfo() }
        }

    override suspend fun models(): List<ModelInfo> =
        transport.execute("GET", "/api/model") { text ->
            if (text.isBlank()) emptyList()
            else json.decodeFromString(V2ModelsEnvelope.serializer(), text).data.map { it.toModelInfo() }
        }

    suspend fun providers(directory: String): List<ProviderInfo> =
        transport.execute(
            "GET",
            "/api/provider",
            headers = transport.headersFor(directory),
        ) { text ->
            if (text.isBlank()) emptyList()
            else json.decodeFromString(V2ProvidersEnvelope.serializer(), text).data.map {
                ProviderInfo(id = it.id, name = it.name)
            }
        }

    override suspend fun switchAgent(sessionId: String, agent: String) {
        transport.execute(
            "POST",
            "/api/session/$sessionId/agent",
            body = buildJsonObject { put("agent", agent) }.toString(),
        ) {}
    }

    override suspend fun switchModel(sessionId: String, providerId: String, modelId: String) {
        transport.execute(
            "POST",
            "/api/session/$sessionId/model",
            body = buildJsonObject {
                put("model", buildJsonObject {
                    put("providerID", providerId)
                    put("id", modelId)
                })
            }.toString(),
        ) {}
    }

    override suspend fun pendingPermissions(directory: String): List<PermissionRequest> =
        transport.execute(
            "GET",
            "/api/permission/request",
            headers = transport.headersFor(directory),
        ) { text ->
            if (text.isBlank()) emptyList()
            else json.decodeFromString(V2PermissionEnvelope.serializer(), text).data.map {
                it.toPermissionRequest()
            }
        }

    override suspend fun replyPermission(
        sessionId: String,
        requestId: String,
        decision: String,
        message: String?,
    ) {
        transport.execute(
            "POST",
            "/api/session/$sessionId/permission/$requestId/reply",
            body = buildJsonObject {
                put("decision", decision)
                if (!message.isNullOrBlank()) put("message", message)
            }.toString(),
        ) {}
    }

    fun eventStream(): Flow<String> = transport.stream("/api/event")

    /** Retries the event stream with a bounded backoff; cancelling stops it. */
    override fun events(): Flow<AgentEvent> = kotlinx.coroutines.flow.flow {
        var backoff = 1_000L
        while (true) {
            try {
                eventStream().collect { raw ->
                    backoff = 1_000L
                    parseEvent(raw, json)?.let { emit(it) }
                }
            } catch (e: IOException) {
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(15_000L)
            }
        }
    }
}

/**
 * A backend that ignores the session list's `directory` filter must not leak
 * another project's sessions into this one. Sessions without a directory are
 * kept: older servers may omit the field, and dropping them would hide every
 * session they do have.
 */
internal fun sessionBelongsTo(directory: String, sessionDirectory: String): Boolean {
    if (sessionDirectory.isBlank()) return true
    return sessionDirectory.normalizedDirectory() == directory.normalizedDirectory()
}

/** A single path segment: no separators, not blank, not the dot entries. */
internal fun isValidProjectName(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.isNotEmpty() && trimmed != "." && trimmed != ".." &&
        '/' !in trimmed && '\\' !in trimmed
}

/** Absolute directory for a new project under [workspaceRoot]. */
internal fun projectDirectory(workspaceRoot: String, name: String): String {
    require(isValidProjectName(name)) { "Invalid project name" }
    val root = workspaceRoot.trimEnd('/').ifEmpty { "/" }
    val safeName = name.trim()
    return if (root == "/") "/$safeName" else "$root/$safeName"
}

private fun String.normalizedDirectory(): String =
    trim().trimEnd('/').ifEmpty { "/" }
