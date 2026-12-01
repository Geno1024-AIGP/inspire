package com.geno1024.aigp.inspire.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// ---------------------------------------------------------------------------
// OpenCode v2 wire models. The UI only sees the internal models in Models.kt;
// the tagged-union messages are flattened here so the screens never need to
// know which protocol version produced them.
// ---------------------------------------------------------------------------

@Serializable
data class V2Info(
    val version: String? = null,
    val hostname: String? = null,
    val urls: List<String> = emptyList(),
)

@Serializable
data class V2Location(val directory: String = "")

@Serializable
data class V2ProjectTime(
    val created: Double = 0.0,
    val updated: Double = 0.0,
    val active: Double = 0.0,
)

@Serializable
data class V2Project(
    val id: String = "",
    val canonical: String = "",
    val name: String? = null,
    val vcs: String? = null,
    val time: V2ProjectTime? = null,
)

@Serializable
data class V2LocationInfo(
    val directory: String = "",
    val project: V2Project? = null,
)

@Serializable
data class V2SessionTime(val created: Double = 0.0, val updated: Double = 0.0)

@Serializable
data class V2TokenCache(val read: Double = 0.0, val write: Double = 0.0)

@Serializable
data class V2Tokens(
    val input: Double = 0.0,
    val output: Double = 0.0,
    val reasoning: Double = 0.0,
    val cache: V2TokenCache? = null,
)

@Serializable
data class V2ModelRef(
    val id: String? = null,
    @SerialName("providerID") val providerId: String? = null,
    val variant: String? = null,
)

@Serializable
data class V2Session(
    val id: String = "",
    @SerialName("projectID") val projectId: String = "",
    @SerialName("parentID") val parentId: String? = null,
    val title: String = "",
    val time: V2SessionTime? = null,
    val tokens: V2Tokens? = null,
    val cost: Double = 0.0,
    val model: V2ModelRef? = null,
    val agent: String? = null,
    val location: V2Location? = null,
)

@Serializable
data class V2SessionEnvelope(val data: V2Session = V2Session())

@Serializable
data class V2Cursor(
    val next: String? = null,
    val previous: String? = null,
)

@Serializable
data class V2SessionsEnvelope(
    val data: List<V2Session> = emptyList(),
    val cursor: V2Cursor = V2Cursor(),
)

@Serializable
data class V2SessionMessagesEnvelope(
    val data: List<JsonElement> = emptyList(),
    val cursor: V2Cursor = V2Cursor(),
)

@Serializable
data class V2Entry(val path: String = "", val type: String = "file")

@Serializable
data class V2EntriesEnvelope(
    val location: V2Location? = null,
    val data: List<V2Entry> = emptyList(),
)

@Serializable
data class V2Agent(
    val id: String = "",
    val name: String? = null,
    val description: String? = null,
    val mode: String? = null,
    val hidden: Boolean = false,
)

@Serializable
data class V2AgentsEnvelope(
    val location: V2Location? = null,
    val data: List<V2Agent> = emptyList(),
)

@Serializable
data class V2Model(
    val id: String = "",
    @SerialName("providerID") val providerId: String = "",
    val name: String? = null,
    val limit: V2ModelLimit? = null,
)

@Serializable
data class V2ModelLimit(val context: Double = 0.0)

@Serializable
data class V2ModelsEnvelope(
    val location: V2Location? = null,
    val data: List<V2Model> = emptyList(),
)

@Serializable
data class V2Provider(
    val id: String = "",
    val name: String? = null,
)

@Serializable
data class V2ProvidersEnvelope(
    val location: V2Location? = null,
    val data: List<V2Provider> = emptyList(),
)

@Serializable
data class V2PermissionRequest(
    val id: String = "",
    @SerialName("sessionID") val sessionId: String = "",
    val action: String = "",
    val resources: List<String> = emptyList(),
    val save: List<String> = emptyList(),
    val metadata: JsonObject? = null,
    val message: String? = null,
)

@Serializable
data class V2PermissionEnvelope(
    val location: V2Location? = null,
    val data: List<V2PermissionRequest> = emptyList(),
)

@Serializable
data class V2Interrupt(val interrupted: Boolean = false)

@Serializable
data class V2InboxData(
    val id: String = "",
    val time: V2SessionTime? = null,
)

@Serializable
data class V2InboxEnvelope(val data: V2InboxData = V2InboxData())

fun V2Tokens?.toInternalTokens(): SessionTokens? {
    if (this == null) return null
    return SessionTokens(
        input = input.toLong(),
        output = output.toLong(),
        reasoning = reasoning.toLong(),
        cacheRead = cache?.read?.toLong() ?: 0L,
        cacheWrite = cache?.write?.toLong() ?: 0L,
    )
}

fun V2Session.toSession(): Session = Session(
    id = id,
    projectId = projectId,
    directory = location?.directory.orEmpty(),
    parentId = parentId,
    title = title,
    created = time?.created?.toLong() ?: 0L,
    updated = time?.updated?.toLong() ?: 0L,
    agent = agent,
    modelId = model?.id,
    providerId = model?.providerId,
    tokens = tokens.toInternalTokens(),
    cost = cost,
)

fun V2Project.toProject(): Project = Project(
    id = id,
    canonical = canonical,
    name = name,
    vcs = vcs,
)

fun V2Agent.toAgentInfo(): AgentInfo = AgentInfo(
    id = id,
    name = name,
    description = description,
    mode = mode,
    hidden = hidden,
)

fun V2Model.toModelInfo(): ModelInfo = ModelInfo(
    id = id,
    providerId = providerId,
    name = name,
    contextLimit = limit?.context?.toLong() ?: 0L,
)

fun V2PermissionRequest.toPermissionRequest(): PermissionRequest = PermissionRequest(
    id = id,
    sessionId = sessionId,
    action = action,
    resources = resources,
    save = save,
    metadata = metadata,
    message = message,
)

/** Flattens one entry of `GET /api/session/{id}/message` into a chat message. */
@Suppress("UNUSED_PARAMETER")
fun v2MessageToChatMessage(sessionId: String, obj: JsonObject): ChatMessage? {
    val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return null
    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
    val timeObj = obj["time"]?.jsonObject
    val created = timeObj?.get("created")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0L
    val completed = timeObj?.get("completed")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong()

    return when (type) {
        "user" -> ChatMessage(
            id = id,
            role = "user",
            text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            time = MessageTime(created = created, completed = completed),
        )

        "assistant" -> {
            val modelRef = obj["model"]?.jsonObject
            val content = obj["content"]?.jsonArray ?: JsonArray(emptyList())
            val text = StringBuilder()
            val reasoning = StringBuilder()
            val tools = mutableListOf<MessagePart>()
            for (element in content) {
                val part = element as? JsonObject ?: continue
                when (part["type"]?.jsonPrimitive?.contentOrNull) {
                    "text" -> part["text"]?.jsonPrimitive?.contentOrNull?.let {
                        if (text.isNotEmpty()) text.append("\n\n")
                        text.append(it)
                    }

                    "reasoning" -> part["text"]?.jsonPrimitive?.contentOrNull?.let {
                        if (reasoning.isNotEmpty()) reasoning.append("\n\n")
                        reasoning.append(it)
                    }

                    "tool" -> tools += v2ToolPart(part)
                }
            }
            ChatMessage(
                id = id,
                role = "assistant",
                text = text.toString(),
                reasoning = reasoning.toString().ifBlank { null },
                parts = tools,
                modelId = modelRef?.get("id")?.jsonPrimitive?.contentOrNull,
                time = MessageTime(created = created, completed = completed),
                tokens = v2Tokens(obj["tokens"]),
                error = v2ErrorText(obj["error"]),
            )
        }

        "system", "synthetic" -> ChatMessage(
            id = id,
            role = "system",
            text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            time = MessageTime(created = created, completed = completed),
        )

        "shell" -> ChatMessage(
            id = id,
            role = "shell",
            parts = listOf(
                MessagePart(
                    type = "tool",
                    tool = ToolPart(
                        name = "shell",
                        status = obj["status"]?.jsonPrimitive?.contentOrNull,
                        input = obj["command"]?.jsonPrimitive?.contentOrNull,
                        output = obj["output"]?.jsonObject?.get("output")?.jsonPrimitive?.contentOrNull,
                    ),
                ),
            ),
            time = MessageTime(created = created, completed = completed),
        )

        "compaction" -> ChatMessage(
            id = id,
            role = "system",
            text = obj["summary"]?.jsonPrimitive?.contentOrNull ?: v2ErrorText(obj["error"]).orEmpty(),
            time = MessageTime(created = created, completed = completed),
        )

        // Other union members (idle, agent-switched, …) are not conversation content.
        else -> null
    }
}

private fun v2ToolPart(obj: JsonObject): MessagePart {
    val state = obj["state"]?.jsonObject
    return MessagePart(
        type = "tool",
        tool = ToolPart(
            callId = obj["id"]?.jsonPrimitive?.contentOrNull,
            name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            status = state?.get("status")?.jsonPrimitive?.contentOrNull,
            input = state?.get("input")?.let(::jsonText),
            output = v2ToolContentText(state) ?: v2ErrorText(state?.get("error")),
        ),
    )
}

private fun v2ToolContentText(state: JsonObject?): String? =
    v2ContentText(state?.get("content"))

/** Joins a tool `content` array (text/file items) into displayable text. */
fun v2ContentText(element: JsonElement?): String? {
    val content = element?.let { it as? JsonArray } ?: return null
    val text = content.mapNotNull { item ->
        val obj = item as? JsonObject ?: return@mapNotNull null
        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "text" -> obj["text"]?.jsonPrimitive?.contentOrNull
            "file" -> obj["name"]?.jsonPrimitive?.contentOrNull
                ?: obj["uri"]?.jsonPrimitive?.contentOrNull

            else -> null
        }
    }.joinToString("")
    return text.ifBlank { null }
}

fun v2ErrorText(element: JsonElement?): String? {
    if (element == null) return null
    val obj = element as? JsonObject ?: return (element as? JsonPrimitive)?.contentOrNull
    obj["message"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotBlank()) return it }
    obj["data"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        ?.let { if (it.isNotBlank()) return it }
    return obj.toString()
}

private fun v2Tokens(element: JsonElement?): SessionTokens? {
    if (element == null) return null
    return runCatching {
        val obj = element.jsonObject
        SessionTokens(
            input = obj["input"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0L,
            output = obj["output"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0L,
            reasoning = obj["reasoning"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0L,
            cacheRead = obj["cache"]?.jsonObject?.get("read")?.jsonPrimitive?.contentOrNull
                ?.toDoubleOrNull()?.toLong() ?: 0L,
            cacheWrite = obj["cache"]?.jsonObject?.get("write")?.jsonPrimitive?.contentOrNull
                ?.toDoubleOrNull()?.toLong() ?: 0L,
        )
    }.getOrNull()
}

fun jsonText(element: JsonElement?): String? = when (element) {
    null -> null
    is JsonPrimitive -> element.contentOrNull
    else -> element.toString()
}

/** Parses one SSE block from `GET /api/event`. Heartbeats and comments yield null. */
fun parseEvent(raw: String, json: Json): OpenCodeEvent? {
    val data = raw.lineSequence()
        .filter { it.startsWith("data:") }
        .map { it.removePrefix("data:").trimStart() }
        .toList()
    if (data.isEmpty()) return null
    val text = data.joinToString("\n")
    if (text.isBlank() || text == "[DONE]") return null
    val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null

    // The v2 event is flat: {id, created, type, location, data, durable}.
    val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return null
    val created = obj["created"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0L
    val directory = obj["location"]?.jsonObject?.get("directory")?.jsonPrimitive?.contentOrNull
    return OpenCodeEvent(
        type = type,
        directory = directory,
        created = created,
        data = obj["data"]?.jsonObject ?: JsonObject(emptyMap()),
    )
}
