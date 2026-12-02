package com.geno1024.aigp.inspire.core.update

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
    fun `source falls back to github and accepts a typed host`() {
        assertEquals("github", Updater.source(null).id)
        assertEquals(Updater.CUSTOM_ID, Updater.source("made-up-host").id)
        assertEquals("https://made-up-host", Updater.source("made-up-host").prefix)
        val url = Updater.source("gh-proxy")
            .downloadUrl(Updater.OWNER, Updater.REPO, release("0.1.16.9.5acdbecf"))
        assertEquals(
            "https://gh-proxy.com/https://github.com/Geno1024-AIGP/inspire/" +
                "releases/download/0.1.16.9.5acdbecf/inspire.apk",
            url,
        )
    }

    @Test
    fun `resolve accepts presets, legacy ids and typed prefixes`() {
        assertEquals("", Updater.resolve(null).prefix)
        assertEquals("", Updater.resolve("github").prefix)
        assertEquals("https://ghproxy.net", Updater.resolve("mirror-ghproxy").prefix)
        assertEquals("https://ghfast.top", Updater.resolve("https://ghfast.top/").prefix)
        assertEquals("ghfast", Updater.resolve("ghfast.top").id)

        val custom = Updater.resolve("example.com/proxy/")
        assertEquals(Updater.CUSTOM_ID, custom.id)
        assertEquals("https://example.com/proxy", custom.prefix)
        assertEquals(custom, Updater.resolve(custom.prefix))
    }

    @Test
    fun `candidates put the chosen source first and never repeat`() {
        val custom = Updater.resolve("https://example.com")
        val all = Updater.candidates(custom)
        assertEquals(custom, all.first())
        assertEquals(all.size, all.distinctBy { it.prefix }.size)
        assertEquals(Updater.SOURCES.size + 1, all.size)

        val preset = Updater.source("ghfast")
        assertEquals(preset, Updater.candidates(preset).first())
        assertEquals(Updater.SOURCES.size, Updater.candidates(preset).size)
    }

    @Test
    fun `asset names are allow-listed`() {
        assertEquals(
            "inspire-0.1.18.31.c48851e4.apk",
            Updater.safeApkName("inspire-0.1.18.31.c48851e4.apk"),
        )
        assertEquals("inspire-update.apk", Updater.safeApkName("../../evil.apk"))
        assertEquals("inspire-update.apk", Updater.safeApkName("bad name.apk"))
        assertEquals("inspire-update.apk", Updater.safeApkName("payload.exe"))
        assertEquals("inspire-update.apk", Updater.safeApkName("x".repeat(130) + ".apk"))
        assertEquals("inspire-update.apk", Updater.safeApkName(null))
    }

    @Test
    fun `version falls back from title to tag to asset name`() {
        assertEquals(
            "0.1.20.5.deadbeef",
            Updater.versionOf(
                "Inspire nightly",
                "canary",
                "inspire-0.1.20.5.deadbeef.apk",
            ).toString(),
        )
        assertEquals(
            "0.2.21.6.cafebabe",
            Updater.versionOf(null, "v0.2.21.6.cafebabe", "app.apk").toString(),
        )
        assertNull(Updater.versionOf("junk", "canary", "app.apk"))
    }

    @Test
    fun `atomic write promotes only a complete zip`() {
        val dir = Files.createTempDirectory("inspire-updater").toFile()
        try {
            val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3)
            val target = File(dir, "good.apk")
            Updater.writeAtomically(
                ByteArrayInputStream(payload),
                target,
                payload.size.toLong(),
                payload.size.toLong(),
            ) { _, _ -> }
            assertTrue(target.exists())
            assertFalse(File(dir, "good.apk.part").exists())

            val shortTarget = File(dir, "short.apk")
            try {
                Updater.writeAtomically(
                    ByteArrayInputStream(payload),
                    shortTarget,
                    payload.size + 1L,
                    0L,
                ) { _, _ -> }
                fail("a short payload must not be promoted")
            } catch (_: IOException) {
                // expected
            }
            assertFalse(shortTarget.exists())
            assertFalse(File(dir, "short.apk.part").exists())

            val notZipTarget = File(dir, "text.apk")
            try {
                Updater.writeAtomically(
                    ByteArrayInputStream("not a zip".toByteArray()),
                    notZipTarget,
                    -1L,
                    0L,
                ) { _, _ -> }
                fail("a non-zip payload must not be promoted")
            } catch (_: IOException) {
                // expected
            }
            assertFalse(notZipTarget.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
