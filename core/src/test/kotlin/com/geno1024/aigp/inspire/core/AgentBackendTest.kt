package com.geno1024.aigp.inspire.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentBackendTest {
    @Test
    fun `opencode is registered`() {
        assertTrue(AgentBackends.available.any { it.id == AgentBackends.OPENCODE_ID })
    }

    @Test
    fun `unknown or missing ids fall back to the first backend`() {
        assertEquals(AgentBackends.available.first(), AgentBackends.info(null))
        assertEquals(AgentBackends.available.first(), AgentBackends.info("made-up"))
    }

    @Test
    fun `factory creates the opencode adapter`() {
        val backend = AgentBackends.create(
            AgentBackends.info(AgentBackends.OPENCODE_ID),
            "http://localhost:4096",
            null,
            null,
        )
        assertTrue(backend is OpenCodeClient)
    }
}
