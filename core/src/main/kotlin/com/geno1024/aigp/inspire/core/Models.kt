package com.geno1024.aigp.inspire.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Result of `GET /api/info`. */
data class ServerInfo(
    val version: String? = null,
    val hostname: String? = null,
    val urls: List<String> = emptyList(),
)

/** Result of `GET /api/location`; the server's default working directory. */
data class LocationInfo(
    val directory: String = "",
    val project: Project? = null,
)

data class Project(
    val id: String = "",
    val canonical: String = "",
    val name: String? = null,
    val vcs: String? = null,
)

/**
 * One entry of `GET /api/fs/list`.
 *
 * [path] is relative to the directory that was listed; [absolutePath] is the
 * reconstructed path the app stores and sends back as a location.
 */
data class FileEntry(
    val name: String,
    val path: String,
    val absolutePath: String,
    val isDirectory: Boolean,
)

data class SessionTokens(
    val input: Long = 0L,
    val output: Long = 0L,
    val reasoning: Long = 0L,
    val cacheRead: Long = 0L,
    val cacheWrite: Long = 0L,
) {
    val total: Long get() = input + output + reasoning + cacheRead + cacheWrite
}

data class Session(
    val id: String,
    val projectId: String = "",
    val directory: String = "",
    val parentId: String? = null,
    val title: String = "",
    val created: Long = 0L,
    val updated: Long = 0L,
    val agent: String? = null,
    val modelId: String? = null,
    val providerId: String? = null,
    val tokens: SessionTokens? = null,
    val cost: Double = 0.0,
)

data class MessageTime(
    val created: Long = 0L,
    val completed: Long? = null,
)

/** A tool call attached to an assistant message. */
data class ToolPart(
    val callId: String? = null,
    val name: String = "",
    val status: String? = null,
    val input: String? = null,
    val output: String? = null,
)

/** One rendered piece of a message: text, reasoning, or a tool call. */
data class MessagePart(
    val type: String,
    val text: String? = null,
    val tool: ToolPart? = null,
)

data class ChatMessage(
    val id: String,
    val role: String,
    val text: String = "",
    val reasoning: String? = null,
    val parts: List<MessagePart> = emptyList(),
    val modelId: String? = null,
    val time: MessageTime = MessageTime(),
    val tokens: SessionTokens? = null,
    val error: String? = null,
) {
    val isUser: Boolean get() = role == "user"
    val isAssistant: Boolean get() = role == "assistant"
    val isError: Boolean get() = role == "error"
    val isSystem: Boolean get() = role == "system"
}

data class AgentInfo(
    val id: String = "",
    val name: String? = null,
    val description: String? = null,
    val mode: String? = null,
    val hidden: Boolean = false,
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: id
}

data class ModelInfo(
    val id: String = "",
    val providerId: String = "",
    val name: String? = null,
    val contextLimit: Long = 0L,
)

data class ProviderInfo(
    val id: String = "",
    val name: String? = null,
)

@Serializable
data class PermissionRequest(
    val id: String = "",
    @SerialName("sessionID") val sessionId: String = "",
    val action: String = "",
    val resources: List<String> = emptyList(),
    val save: List<String> = emptyList(),
    val metadata: JsonObject? = null,
    val message: String? = null,
)

/** A backend-agnostic event, already unwrapped by an adapter. */
data class AgentEvent(
    val type: String,
    val directory: String? = null,
    val created: Long = 0L,
    val data: JsonObject = JsonObject(emptyMap()),
) {
    fun string(key: String): String? =
        (data[key] as? JsonPrimitive)?.contentOrNull

    fun objectValue(key: String): JsonObject? = data[key] as? JsonObject
}

/** One page of transcript messages, oldest first; [next] fetches the page before it. */
data class MessagesPage(
    val items: List<ChatMessage>,
    val next: String?,
)
