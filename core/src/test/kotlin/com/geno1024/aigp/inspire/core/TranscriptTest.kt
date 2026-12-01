package com.geno1024.aigp.inspire.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTest {
    private val session = "ses_1"

    private fun jsonEvent(type: String, vararg values: Pair<String, JsonElement>) = OpenCodeEvent(
        type = type,
        directory = "/work",
        created = 1_000L,
        data = JsonObject(values.toMap()),
    )

    private fun textEvent(type: String, vararg values: Pair<String, String>) = jsonEvent(
        type,
        *values.map { it.first to JsonPrimitive(it.second) }.toTypedArray(),
    )

    private fun userItem(text: String): JsonObject = buildJsonObject {
        put("type", "user")
        put("payload", buildJsonObject { put("text", text) })
    }

    @Test
    fun `text deltas append to the same assistant message`() {
        val state = ChatState()
            .applyEvent(
                jsonEvent(
                    "session.step.started",
                    "assistantMessageID" to JsonPrimitive("msg_1"),
                    "model" to buildJsonObject { put("id", "claude") },
                ),
                session,
            )
            .applyEvent(textEvent("session.text.delta", "assistantMessageID" to "msg_1", "delta" to "Hel"), session)
            .applyEvent(textEvent("session.text.delta", "assistantMessageID" to "msg_1", "delta" to "lo"), session)

        assertEquals(1, state.messages.size)
        assertEquals("Hello", state.messages.single().text)
        assertTrue(state.messages.single().isAssistant)
        assertEquals("claude", state.messages.single().modelId)
    }

    @Test
    fun `text ended replaces streamed text`() {
        val state = ChatState()
            .applyEvent(textEvent("session.text.delta", "assistantMessageID" to "msg_1", "delta" to "partial"), session)
            .applyEvent(
                textEvent(
                    "session.text.ended",
                    "assistantMessageID" to "msg_1",
                    "ordinal" to "0",
                    "text" to "final answer",
                ),
                session,
            )

        assertEquals("final answer", state.messages.single().text)
    }

    @Test
    fun `reasoning is kept apart from the answer`() {
        val state = ChatState()
            .applyEvent(
                textEvent("session.reasoning.delta", "assistantMessageID" to "msg_1", "delta" to "think"),
                session,
            )
            .applyEvent(
                textEvent(
                    "session.reasoning.ended",
                    "assistantMessageID" to "msg_1",
                    "ordinal" to "0",
                    "text" to "thinking",
                ),
                session,
            )
            .applyEvent(
                textEvent("session.text.delta", "assistantMessageID" to "msg_1", "delta" to "answer"),
                session,
            )

        val message = state.messages.single()
        assertEquals("thinking", message.reasoning)
        assertEquals("answer", message.text)
    }

    @Test
    fun `tool lifecycle updates one part`() {
        val state = ChatState()
            .applyEvent(
                textEvent(
                    "session.tool.input.started",
                    "assistantMessageID" to "msg_1",
                    "id" to "call_1",
                    "name" to "bash",
                ),
                session,
            )
            .applyEvent(
                jsonEvent(
                    "session.tool.called",
                    "assistantMessageID" to JsonPrimitive("msg_1"),
                    "id" to JsonPrimitive("call_1"),
                    "input" to buildJsonObject { put("command", "ls") },
                ),
                session,
            )
            .applyEvent(
                jsonEvent(
                    "session.tool.success",
                    "assistantMessageID" to JsonPrimitive("msg_1"),
                    "id" to JsonPrimitive("call_1"),
                    "content" to buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", "a.txt")
                        })
                    },
                ),
                session,
            )

        val tools = state.messages.single().parts.mapNotNull { it.tool }
        assertEquals(1, tools.size)
        assertEquals("bash", tools.single().name)
        assertEquals("completed", tools.single().status)
        assertEquals("a.txt", tools.single().output)
    }

    @Test
    fun `inbox event renames the optimistic user message`() {
        val optimistic = ChatMessage(id = "user-123", role = "user", text = "build it")
        val state = ChatState(messages = listOf(optimistic))
            .applyEvent(
                jsonEvent(
                    "session.inbox.enqueued",
                    "inboxID" to JsonPrimitive("inbox_9"),
                    "item" to userItem("build it"),
                ),
                session,
            )

        assertEquals(listOf("inbox_9"), state.messages.map { it.id })
    }

    @Test
    fun `inbox event for another prompt appends the message`() {
        val optimistic = ChatMessage(id = "user-123", role = "user", text = "different")
        val state = ChatState(messages = listOf(optimistic))
            .applyEvent(
                jsonEvent(
                    "session.inbox.enqueued",
                    "inboxID" to JsonPrimitive("inbox_9"),
                    "item" to userItem("build it"),
                ),
                session,
            )

        assertEquals(2, state.messages.size)
        assertEquals("inbox_9", state.messages.last().id)
        assertEquals("build it", state.messages.last().text)
    }

    @Test
    fun `execution failure adds an error message and stops the spinner`() {
        val state = ChatState(busy = true)
            .applyEvent(
                jsonEvent(
                    "session.execution.failed",
                    "error" to buildJsonObject { put("message", "provider exploded") },
                ),
                session,
            )

        assertFalse(state.busy)
        assertTrue(state.messages.single().isError)
        assertEquals("provider exploded", state.messages.single().text)
    }

    @Test
    fun `events for other sessions are ignored`() {
        val state = ChatState(busy = true)
            .applyEvent(
                textEvent("session.execution.succeeded", "sessionID" to "ses_other"),
                session,
            )

        assertTrue(state.busy)
    }

    @Test
    fun `execution start and finish toggle busy`() {
        val started = ChatState().applyEvent(
            textEvent("session.execution.started", "sessionID" to session),
            session,
        )
        assertTrue(started.busy)

        val finished = started.applyEvent(
            textEvent("session.execution.succeeded", "sessionID" to session),
            session,
        )
        assertFalse(finished.busy)
        assertNull(finished.messages.firstOrNull())
    }
}
