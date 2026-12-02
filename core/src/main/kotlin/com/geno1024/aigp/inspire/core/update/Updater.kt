package com.geno1024.aigp.inspire.core.update

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Which releases an install is allowed to follow. */
enum class UpdateChannel(val id: String) {
    /** Published builds; GitHub calls these plain releases. */
    Stable("release"),

    /** Every push to master; GitHub calls these prereleases. */
    Canary("canary");

    companion object {
        fun from(id: String?): UpdateChannel =
            entries.firstOrNull { it.id == id } ?: Canary
    }
}

/**
 * A GitHub "prefix proxy": the target URL is appended after the prefix, e.g.
 *
 *     https://ghfast.top/https://github.com/owner/repo/releases/download/...
 *
 * These mirrors are third-party, community-run infrastructure with no SLA.
 * Domains come and go, so the choice is persisted, accepted as an arbitrary
 * typed prefix, and backed by a fallback list. Only the APK transfer may use a
 * mirror; release metadata is always read from api.github.com.
 */
data class UpdateSource(val id: String, val label: String, val prefix: String) {
    fun wrap(url: String): String =
        if (prefix.isEmpty()) url else prefix.trimEnd('/') + "/" + url

    fun downloadUrl(owner: String, repo: String, release: UpdateRelease): String =
        wrap("https://github.com/$owner/$repo/releases/download/${release.tag}/${release.apkName}")
}

/**
 * A build stamp: `<major>.<minor>.<env>.<pack>.<sha8>`, e.g. `0.1.16.9.5acdbecf`.
 *
 * [base] is carried as text so an old stamp still parses after a base bump.
 * [env] is the commit count, the only number that only grows. [pack] counts
 * packaging runs of the same commit and must not vote, or a local rebuild would
 * always look newer than the CI build it came from. [sha] is a name, not a number.
 */
data class UpdateVersion(
    val base: String,
    val env: Int,
    val pack: Int,
    val sha: String,
) : Comparable<UpdateVersion> {

    override fun compareTo(other: UpdateVersion): Int = env.compareTo(other.env)

    override fun toString(): String = "$base.$env.$pack.$sha"
}

/** A GitHub release that carries an installable APK. */
data class UpdateRelease(
    val tag: String,
    val name: String,
    val prerelease: Boolean,
    val version: UpdateVersion?,
    val apkName: String,
    val apkSize: Long,
)

/**
 * Finds newer builds of this app and fetches them.
 *
 * The release feed is read from `api.github.com`, whatever host the user
 * downloads from. A mirror is a transport convenience; one that could edit the
 * metadata could also lie about which build is current, so only the APK file is
 * mirrored.
 */
object Updater {

    const val OWNER = "Geno1024-AIGP"
    const val REPO = "inspire"

    const val RELEASES_URL =
        "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=30"

    const val CUSTOM_ID = "custom"

    /** Direct GitHub first, then only domains observed serving a release asset. */
    val SOURCES: List<UpdateSource> = listOf(
        UpdateSource("github", "GitHub", ""),
        UpdateSource("ghfast", "ghfast.top", "https://ghfast.top"),
        UpdateSource("gh-proxy", "gh-proxy.com", "https://gh-proxy.com"),
        UpdateSource("ghproxy", "ghproxy.net", "https://ghproxy.net"),
    )

    /** Saved presets used an id; the value now is the prefix itself. */
    private val LEGACY_IDS = mapOf(
        "github" to "",
        "mirror-ghproxy" to "https://ghproxy.net",
    )

    private const val FALLBACK_APK_NAME = "inspire-update.apk"

    /** A GitHub asset name becomes a file name, so only a strict allow-list is safe. */
    private val SAFE_APK_NAME = Regex("""[A-Za-z0-9._-]{1,124}\.apk""", RegexOption.IGNORE_CASE)

    private const val USER_AGENT = "inspire"
    private const val BUFFER_BYTES = 64 * 1024

    private val json = Json { ignoreUnknownKeys = true }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Accepts a preset id, a stored prefix or a user-typed prefix. */
    fun resolve(saved: String?): UpdateSource {
        val raw = saved?.trim().orEmpty()
        if (raw.isEmpty()) return SOURCES.first()
        SOURCES.firstOrNull { it.id == raw }?.let { return it }
        val value = LEGACY_IDS[raw] ?: raw
        if (value.isEmpty()) return SOURCES.first()
        val prefix = if (value.startsWith("http://") || value.startsWith("https://")) {
            value.trimEnd('/')
        } else {
            "https://${value.trimEnd('/')}"
        }
        SOURCES.firstOrNull { it.prefix == prefix }?.let { return it }
        return UpdateSource(CUSTOM_ID, prefix, prefix)
    }

    fun source(id: String?): UpdateSource = resolve(id)

    /** What gets persisted: the prefix, with an empty string meaning GitHub. */
    fun selection(source: UpdateSource): String = source.prefix

    /** The chosen source first, then the presets, with no duplicate URLs. */
    fun candidates(selected: UpdateSource): List<UpdateSource> =
        (listOf(selected) + SOURCES).distinctBy { it.prefix }

    /**
     * Any `<major>.<minor>` base is accepted. The stamp's shape is what the
     * parser keys on; changing that shape is what needs a compatibility shim.
     */
    fun parseVersion(text: String): UpdateVersion? {
        val match = Regex("""(\d+\.\d+)\.(\d+)\.(\d+)\.([0-9a-fA-F]{8})""").find(text)
            ?: return null
        return UpdateVersion(
            base = match.groupValues[1],
            env = match.groupValues[2].toInt(),
            pack = match.groupValues[3].toInt(),
            sha = match.groupValues[4].lowercase(),
        )
    }

    /** Title, then tag, then the asset name: an older release may only stamp one of them. */
    fun versionOf(name: String?, tag: String?, apkName: String?): UpdateVersion? =
        parseVersion(name.orEmpty())
            ?: parseVersion(tag.orEmpty())
            ?: parseVersion(apkName.orEmpty())

    /** Rejects path separators, spaces and overlong names with a fixed file name. */
    fun safeApkName(raw: String?): String =
        raw?.takeIf { SAFE_APK_NAME.matches(it) } ?: FALLBACK_APK_NAME

    /**
     * Reads the release feed newest first, keeping only releases that carry an
     * APK. A release without one cannot be installed, so offering it would only
     * produce a download that cannot finish.
     */
    suspend fun fetchReleases(): List<UpdateRelease> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(RELEASES_URL)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body.string()
            val array = runCatching { json.parseToJsonElement(body).jsonArray }
                .getOrElse { throw IOException("Invalid release feed", it) }
            array.mapNotNull { element ->
                val objectValue = runCatching { element.jsonObject }.getOrNull()
                    ?: return@mapNotNull null
                val tag = objectValue["tag_name"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val asset = objectValue["assets"]?.jsonArray
                    ?.mapNotNull { it.jsonObject }
                    ?.firstOrNull { asset ->
                        asset["name"]?.jsonPrimitive?.contentOrNull
                            ?.endsWith(".apk", ignoreCase = true) == true
                    } ?: return@mapNotNull null
                val assetName = asset["name"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = objectValue["name"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                UpdateRelease(
                    tag = tag,
                    name = name ?: tag,
                    prerelease = objectValue["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false,
                    version = versionOf(name, tag, assetName),
                    apkName = safeApkName(assetName),
                    apkSize = asset["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            }
        }
    }

    /** Releases the given channel is allowed to install. */
    fun onChannel(releases: List<UpdateRelease>, channel: UpdateChannel): List<UpdateRelease> =
        releases.filter { if (channel == UpdateChannel.Canary) it.prerelease else !it.prerelease }

    /**
     * The newest build on [channel] worth installing, or null when what is
     * installed is current.
     *
     * Ordering uses [UpdateVersion.env] alone; equal stamps mean the same build
     * (a rebuild of one commit) and are not offered as an update.
     */
    fun newer(
        current: UpdateVersion?,
        releases: List<UpdateRelease>,
        channel: UpdateChannel,
    ): UpdateRelease? {
        val candidates = onChannel(releases, channel)
            .mapNotNull { release -> release.version?.let { it to release } }
        if (candidates.isEmpty()) return null
        if (current == null) return candidates.maxByOrNull { it.first }?.second
        return candidates
            .filter { (version, _) -> version > current }
            .maxByOrNull { (version, _) -> version }
            ?.second
    }

    /**
     * Downloads [release] from the selected source first, then from the presets.
     *
     * One dead mirror must not block an update, and the metadata the release
     * came from is unaffected by which host serves the bytes.
     */
    fun download(
        release: UpdateRelease,
        target: File,
        selected: UpdateSource,
        onProgress: (Long, Long) -> Unit,
    ): File {
        target.delete()
        var failure: Throwable? = null
        for (source in candidates(selected)) {
            try {
                return fetch(
                    source.downloadUrl(OWNER, REPO, release),
                    target,
                    release.apkSize,
                    onProgress,
                )
            } catch (e: Throwable) {
                failure = e
            }
        }
        throw failure ?: IOException("No download source")
    }

    /** One source only; every failure is recoverable by trying the next mirror. */
    private fun fetch(
        url: String,
        target: File,
        expectedBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ): File {
        val connection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/vnd.android.package-archive")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code from ${URI(url).host}")
            // The feed's asset size is the authority; a mirror's Content-Length
            // is only a fallback for progress while the API omitted it.
            val total = expectedBytes.takeIf { it > 0 }
                ?: connection.contentLengthLong.takeIf { it > 0 }
                ?: 0L
            target.parentFile?.mkdirs()
            connection.inputStream.use { input ->
                return writeAtomically(input, target, expectedBytes, total, onProgress)
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Writes through a sibling `.part` and promotes it only once the size and
     * the ZIP header pass, so an interrupted or substituted payload is never
     * mistaken for a finished APK. Kept separate from HTTP so the on-disk
     * contract can be tested against a plain stream.
     */
    internal fun writeAtomically(
        input: InputStream,
        target: File,
        expectedBytes: Long,
        progressTotal: Long,
        onProgress: (Long, Long) -> Unit,
    ): File {
        val partial = File(target.parentFile, target.name + ".part")
        try {
            partial.outputStream().buffered().use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                var done = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    onProgress(done, progressTotal)
                }
            }
            if (expectedBytes > 0 && partial.length() != expectedBytes) {
                throw IOException("size mismatch: expected $expectedBytes bytes, got ${partial.length()}")
            }
            if (!isZip(partial)) throw IOException("downloaded file is not an APK")
            if (target.exists() && !target.delete()) {
                throw IOException("could not replace ${target.name}")
            }
            if (!partial.renameTo(target)) {
                throw IOException("could not put the download in place")
            }
            return target
        } catch (e: Throwable) {
            partial.delete()
            throw e
        }
    }

    /** An APK is a ZIP: it must start with `PK`. */
    private fun isZip(file: File): Boolean = runCatching {
        file.inputStream().use { stream ->
            val header = ByteArray(2)
            stream.read(header) == 2 &&
                header[0] == 'P'.code.toByte() &&
                header[1] == 'K'.code.toByte()
        }
    }.getOrDefault(false)
}
