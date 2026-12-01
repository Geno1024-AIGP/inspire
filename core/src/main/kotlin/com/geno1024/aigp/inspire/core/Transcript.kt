package com.geno1024.aigp.inspire.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Chat state that both the Android and (later) desktop clients can share. */
data class ChatState(
    val messages: List<ChatMessage> = emptyList(),
    val busy: Boolean = false,
)

/**
 * Applies one OpenCode v2 event to a transcript.
 *
 * Events for other sessions are ignored, so a single global `/api/event` stream
 * can feed every screen. The reducer is pure, which keeps streaming logic
 * testable without a server.
 */
fun ChatState.applyEvent(event: OpenCodeEvent, sessionId: String): ChatState {
    val sid = event.string("sessionID")
    if (sid != null && sid != sessionId) return this

    return when (event.type) {
        "session.execution.started" -> copy(busy = true)

        "session.execution.succeeded", "session.execution.interrupted" -> copy(busy = false)

        "session.execution.failed" -> {
            val error = v2ErrorText(event.data["error"])
            copy(
                busy = false,
                messages = if (error.isNullOrBlank()) messages
                else messages + errorMessage(error),
            )
        }

        "session.inbox.enqueued", "session.inbox.delivered" -> {
            val inboxId = event.string("inboxID") ?: return this
            val item = event.objectValue("item")
            if (item != null && item.stringValue("type") != "user") return this
            val text = item?.get("payload")?.let { it as? JsonObject }
                ?.get("text")?.jsonPrimitive?.contentOrNull
            if (text.isNullOrEmpty()) return this
            val optimistic = messages.indexOfLast {
                it.isUser && it.text == text && (it.id.startsWith("user-") || it.id == inboxId)
            }
            if (optimistic < 0) {
                if (messages.any { it.id == inboxId }) return this
                return copy(messages = messages + ChatMessage(id = inboxId, role = "user", text = text))
            }
            if (messages[optimistic].id == inboxId) return this
            copy(
                messages = messages.toMutableList().also {
                    it[optimistic] = it[optimistic].copy(id = inboxId)
                },
            )
        }

        "session.step.started" -> {
            val assistantId = event.string("assistantMessageID") ?: return this
            if (messages.any { it.id == assistantId }) return this
            val model = event.objectValue("model")?.stringValue("id")
            val started = event.data["started"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong()
                ?: event.created
            copy(
                messages = messages + ChatMessage(
                    id = assistantId,
                    role = "assistant",
                    modelId = model,
                    time = MessageTime(created = started),
                ),
            )
        }

        "session.text.delta" -> {
            val assistantId = event.string("assistantMessageID") ?: return this
            val delta = event.string("delta") ?: return this
            applyDelta(assistantId, delta, reasoning = false)
        }

        "session.text.ended" -> {
            val assistantId = event.string("assistantMessageID") ?: return this
            if (event.data["ordinal"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() != 0) return this
            val text = event.string("text") ?: return this
            setFull(assistantId, text, reasoning = false)
        }

        "session.reasoning.delta" -> {
            val assistantId = event.string("assistantMessageID") ?: return this
            val delta = event.string("delta") ?: return this
            applyDelta(assistantId, delta, reasoning = true)
        }

        "session.reasoning.ended" -> {
            val assistantId = event.string("assistantMessageID") ?: return this
            if (event.data["ordinal"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() != 0) return this
            val text = event.string("text") ?: return this
            setFull(assistantId, text, reasoning = true)
        }

        "session.tool.input.started" -> upsertTool(event, status = "pending", name = event.string("name"))

        "session.tool.input.ended" -> upsertTool(event, status = "pending", input = event.string("text"))

        "session.tool.called" -> upsertTool(event, status = "running", input = jsonText(event.data["input"]))

        "session.tool.progress" -> upsertTool(event, status = "running")

        "session.tool.success" -> upsertTool(
            event,
            status = "completed",
            output = v2ContentText(event.data["content"]),
        )

        "session.tool.failed" -> upsertTool(
            event,
            status = "error",
            output = v2ContentText(event.data["content"]) ?: v2ErrorText(event.data["error"]),
        )

        "session.error" -> {
            val error = v2ErrorText(event.data["error"]) ?: return this
            copy(busy = false, messages = messages + errorMessage(error))
        }

        "session.compaction.ended" -> copy(
            messages = messages + ChatMessage(
                id = "system-compact-${System.currentTimeMillis()}",
                role = "system",
                text = "Context compacted",
            ),
        )

        else -> this
    }
}

fun ChatState.applyDelta(assistantId: String, delta: String, reasoning: Boolean): ChatState {
    val index = messages.indexOfFirst { it.id == assistantId }
    if (index < 0) {
        return copy(
            messages = messages + ChatMessage(
                id = assistantId,
                role = "assistant",
                text = if (reasoning) "" else delta,
                reasoning = if (reasoning) delta else null,
            ),
        )
    }
    val next = messages.toMutableList()
    val current = next[index]
    next[index] = if (reasoning) {
        current.copy(reasoning = (current.reasoning.orEmpty()) + delta)
    } else {
        current.copy(text = current.text + delta)
    }
    return copy(messages = next)
}

fun ChatState.setFull(assistantId: String, text: String, reasoning: Boolean): ChatState {
    val index = messages.indexOfFirst { it.id == assistantId }
    if (index < 0) {
        return copy(
            messages = messages + ChatMessage(
                id = assistantId,
                role = "assistant",
                text = if (reasoning) "" else text,
                reasoning = if (reasoning) text else null,
            ),
        )
    }
    val next = messages.toMutableList()
    next[index] = if (reasoning) next[index].copy(reasoning = text)
    else next[index].copy(text = text)
    return copy(messages = next)
}

private fun ChatState.upsertTool(
    event: OpenCodeEvent,
    status: String?,
    name: String? = null,
    input: String? = null,
    output: String? = null,
): ChatState {
    val assistantId = event.string("assistantMessageID") ?: return this
    val callId = event.string("id")
    val index = messages.indexOfFirst { it.id == assistantId }
    val base = if (index < 0) {
        ChatMessage(id = assistantId, role = "assistant", time = MessageTime(created = event.created))
    } else {
        messages[index]
    }
    val existing = base.parts.firstOrNull { it.tool?.callId != null && it.tool.callId == callId }
    val tool = existing?.tool ?: ToolPart(callId = callId, name = name.orEmpty())
    val updated = tool.copy(
        name = name?.takeIf { it.isNotBlank() } ?: tool.name,
        status = status ?: tool.status,
        input = input ?: tool.input,
        output = output ?: tool.output,
    )
    val parts = if (existing != null) {
        base.parts.map { if (it.tool?.callId != null && it.tool.callId == callId) it.copy(tool = updated) else it }
    } else {
        base.parts + MessagePart(type = "tool", tool = updated)
    }
    val next = messages.toMutableList()
    if (index < 0) next += base.copy(parts = parts) else next[index] = base.copy(parts = parts)
    return copy(messages = next)
}

private fun errorMessage(text: String) = ChatMessage(
    id = "error-${System.currentTimeMillis()}",
    role = "error",
    text = text,
)

private fun JsonObject.stringValue(key: String): String? =
    (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
