package com.geno1024.aigp.inspire.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WireTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `assistant message flattens text reasoning tools and tokens`() {
        val message = buildJsonObject {
            put("id", "msg_1")
            put("type", "assistant")
            put("time", buildJsonObject {
                put("created", 1_700_000_000_000.0)
                put("completed", 1_700_000_001_000.0)
            })
            put("model", buildJsonObject { put("id", "claude-sonnet") })
            put("tokens", buildJsonObject {
                put("input", 100.0)
                put("output", 20.0)
                put("reasoning", 5.0)
                put("cache", buildJsonObject { put("read", 7.0) })
            })
            put("content", buildJsonArray {
                add(buildJsonObject { put("type", "text"); put("text", "Hello") })
                add(buildJsonObject { put("type", "reasoning"); put("text", "Plan") })
                add(buildJsonObject {
                    put("type", "tool")
                    put("id", "call_1")
                    put("name", "bash")
                    put("state", buildJsonObject {
                        put("status", "completed")
                        put("input", buildJsonObject { put("command", "ls") })
                        put("content", buildJsonArray {
                            add(buildJsonObject { put("type", "text"); put("text", "a.txt") })
                        })
                    })
                })
            })
        }

        val flattened = v2MessageToChatMessage("ses_1", message)!!
        assertEquals("Hello", flattened.text)
        assertEquals("Plan", flattened.reasoning)
        assertEquals("claude-sonnet", flattened.modelId)
        assertEquals(132L, flattened.tokens!!.total)
        assertEquals(7L, flattened.tokens.cacheRead)
        val tool = flattened.parts.single().tool!!
        assertEquals("bash", tool.name)
        assertEquals("completed", tool.status)
        assertEquals("a.txt", tool.output)
    }

    @Test
    fun `non conversation union members are dropped`() {
        val idle = buildJsonObject {
            put("id", "msg_idle")
            put("type", "idle")
        }
        assertNull(v2MessageToChatMessage("ses_1", idle))
    }

    @Test
    fun `flat v2 event is unwrapped`() {
        val raw = """data: {"id":"evt_1","created":1700000000000,"type":"session.text.delta","location":{"directory":"/work"},"data":{"sessionID":"ses_1","delta":"hi"}}"""

        val event = parseEvent(raw, json)!!
        assertEquals("session.text.delta", event.type)
        assertEquals("/work", event.directory)
        assertEquals(1_700_000_000_000L, event.created)
        assertEquals("ses_1", event.string("sessionID"))
        assertEquals("hi", event.string("delta"))
    }

    @Test
    fun `heartbeats and malformed payloads are ignored`() {
        assertNull(parseEvent(": keep-alive", json))
        assertNull(parseEvent("data: not-json", json))
        assertNull(parseEvent("data: [DONE]", json))
    }

    @Test
    fun `tool content joins text and file names`() {
        val content = buildJsonArray {
            add(buildJsonObject { put("type", "text"); put("text", "a") })
            add(buildJsonObject { put("type", "file"); put("name", "b.log") })
            add(buildJsonObject { put("type", "text"); put("text", "c") })
        }

        assertEquals("ab.logc", v2ContentText(content))
    }

    @Test
    fun `session mapping exposes directory and model`() {
        val wire = V2Session(
            id = "ses_1",
            projectId = "prj_1",
            title = "Chat",
            time = V2SessionTime(created = 10.0, updated = 20.0),
            model = V2ModelRef(id = "claude", providerId = "anthropic"),
            agent = "build",
            location = V2Location(directory = "/work"),
            tokens = V2Tokens(input = 3.0, output = 4.0, reasoning = 5.0, cache = V2TokenCache(1.0, 2.0)),
        )

        val session = wire.toSession()
        assertEquals("/work", session.directory)
        assertEquals("anthropic", session.providerId)
        assertEquals("claude", session.modelId)
        assertEquals(15L, session.tokens!!.total)
        assertTrue(session.updated == 20L)
    }
}
