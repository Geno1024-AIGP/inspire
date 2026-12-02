package com.geno1024.aigp.inspire.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {

    private fun release(
        tag: String,
        prerelease: Boolean = false,
        apk: String? = "inspire.apk",
        name: String = tag,
    ) = UpdateRelease(
        tag = tag,
        name = name,
        prerelease = prerelease,
        version = Updater.parseVersion(name) ?: Updater.parseVersion(tag),
        apkName = apk.orEmpty(),
        apkSize = 1L,
    )

    @Test
    fun `parse accepts any base and normalizes the sha`() {
        val version = Updater.parseVersion("1.0.407.153.733E3679")
        assertEquals("1.0", version?.base)
        assertEquals(407, version?.env)
        assertEquals(153, version?.pack)
        assertEquals("733e3679", version?.sha)
    }

    @Test
    fun `parse rejects non stamps`() {
        assertNull(Updater.parseVersion("junk"))
        assertNull(Updater.parseVersion("0.1.400.100"))
        assertNull(Updater.parseVersion("0.1.400.100.zzzzzzzz"))
    }

    @Test
    fun `ordering uses env only`() {
        val a = Updater.parseVersion("0.1.5.100.aaaaaaaa")!!
        val b = Updater.parseVersion("0.1.5.50.bbbbbbbb")!!
        val newer = Updater.parseVersion("0.2.6.1.cccccccc")!!
        assertEquals(0, a.compareTo(b))
        assertTrue(newer > a)
        assertFalse(a > newer)
        assertFalse(a == b)
    }

    @Test
    fun `stable channel ignores prereleases and never falls back`() {
        val releases = listOf(
            release("0.1.400.100.aaaaaaaa", prerelease = true),
            release("0.1.401.101.bbbbbbbb", prerelease = true),
        )
        assertNull(Updater.newer(null, releases, UpdateChannel.Stable))
    }

    @Test
    fun `stable channel picks the stable release`() {
        val releases = listOf(
            release("0.1.401.101.bbbbbbbb", prerelease = true),
            release("1.0.400.100.cccccccc"),
        )
        assertEquals(
            "1.0.400.100.cccccccc",
            Updater.newer(null, releases, UpdateChannel.Stable)?.tag,
        )
    }

    @Test
    fun `canary channel picks the highest prerelease`() {
        val releases = listOf(
            release("0.1.401.101.aaaaaaaa", prerelease = true),
            release("0.1.400.100.bbbbbbbb", prerelease = true),
            release("1.0.400.100.cccccccc"),
        )
        assertEquals(
            "0.1.401.101.aaaaaaaa",
            Updater.newer(null, releases, UpdateChannel.Canary)?.tag,
        )
    }

    @Test
    fun `equal env is the same build and is not offered`() {
        val current = Updater.parseVersion("0.1.5.100.aaaaaaaa")!!
        val releases = listOf(
            release("0.1.5.200.bbbbbbbb", prerelease = true),
            release("0.1.5.100.cccccccc", prerelease = true),
        )
        assertNull(Updater.newer(current, releases, UpdateChannel.Canary))
    }

    @Test
    fun `channel filter only keeps the selected kind`() {
        val releases = listOf(
            release("0.1.1.1.aaaaaaaa", prerelease = true),
            release("0.1.2.2.bbbbbbbb"),
        )
        assertEquals(
            listOf("0.1.1.1.aaaaaaaa"),
            Updater.onChannel(releases, UpdateChannel.Canary).map { it.tag },
        )
        assertEquals(
            listOf("0.1.2.2.bbbbbbbb"),
            Updater.onChannel(releases, UpdateChannel.Stable).map { it.tag },
        )
    }

    @Test
    fun `newer compares against the installed stamp`() {
        val current = Updater.parseVersion("0.1.16.9.5acdbecf")!!
        val releases = listOf(
            release("0.1.16.9.aaaaaaaa", prerelease = true),
            release("0.1.17.1.bbbbbbbb", prerelease = true),
            release("0.1.18.1.cccccccc"),
        )
        assertEquals(
            "0.1.17.1.bbbbbbbb",
            Updater.newer(current, releases, UpdateChannel.Canary)?.tag,
        )
        assertEquals(
            "0.1.18.1.cccccccc",
            Updater.newer(current, releases, UpdateChannel.Stable)?.tag,
        )
    }

    @Test
    fun `source falls back to github`() {
        assertEquals("github", Updater.source(null).id)
        assertEquals("github", Updater.source("made-up").id)
        val url = Updater.source("gh-proxy")
            .downloadUrl(Updater.OWNER, Updater.REPO, release("0.1.16.9.5acdbecf"))
        assertEquals(
            "https://gh-proxy.com/https://github.com/Geno1024-AIGP/inspire/" +
                "releases/download/0.1.16.9.5acdbecf/inspire.apk",
            url,
        )
    }
}
