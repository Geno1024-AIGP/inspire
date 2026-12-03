package com.geno1024.aigp.inspire.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCodeClientTest {

    @Test
    fun `session from the same directory is kept`() {
        assertTrue(sessionBelongsTo("/home/me/ws/app", "/home/me/ws/app"))
        assertTrue(sessionBelongsTo("/home/me/ws/app/", "/home/me/ws/app"))
        assertTrue(sessionBelongsTo("/home/me/ws/app", "/home/me/ws/app/"))
    }

    @Test
    fun `root directory ignores trailing slashes`() {
        assertTrue(sessionBelongsTo("/", "/"))
    }

    @Test
    fun `session without a directory is kept for older servers`() {
        assertTrue(sessionBelongsTo("/home/me/ws/app", ""))
    }

    @Test
    fun `session from another project is dropped`() {
        assertFalse(sessionBelongsTo("/home/me/ws/app", "/home/me/ws/other"))
        assertFalse(sessionBelongsTo("/home/me/ws/app", "/home/me/ws/app-2"))
        assertFalse(sessionBelongsTo("/home/me/ws/app", "/home/me/ws/app/sub"))
    }
}
