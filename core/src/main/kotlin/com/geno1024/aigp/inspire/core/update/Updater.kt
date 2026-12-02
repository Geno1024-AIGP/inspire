package com.geno1024.aigp.inspire.core.update

import java.io.File
import java.io.IOException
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

/** Where the APK is fetched from. Metadata always comes from api.github.com. */
class UpdateSource(val id: String, val downloadPrefix: String) {
    fun downloadUrl(owner: String, repo: String, release: UpdateRelease): String =
        "$downloadPrefix/$owner/$repo/releases/download/${release.tag}/${release.apkName}"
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

    val SOURCES: List<UpdateSource> = listOf(
        UpdateSource("github", "https://github.com"),
        UpdateSource("mirror-ghproxy", "https://mirror.ghproxy.com/https://github.com"),
        UpdateSource("gh-proxy", "https://gh-proxy.com/https://github.com"),
        UpdateSource("ghfast", "https://ghfast.top/https://github.com"),
    )

    fun source(id: String?): UpdateSource =
        SOURCES.firstOrNull { it.id == id } ?: SOURCES.first()

    private const val USER_AGENT = "inspire"
    private const val BUFFER_BYTES = 64 * 1024

    private val json = Json { ignoreUnknownKeys = true }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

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
                val apk = objectValue["assets"]?.jsonArray
                    ?.mapNotNull { it.jsonObject }
                    ?.firstOrNull { asset ->
                        asset["name"]?.jsonPrimitive?.contentOrNull
                            ?.endsWith(".apk", ignoreCase = true) == true
                    } ?: return@mapNotNull null
                val apkName = apk["name"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = objectValue["name"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: tag
                UpdateRelease(
                    tag = tag,
                    name = name,
                    prerelease = objectValue["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false,
                    version = parseVersion(name) ?: parseVersion(tag),
                    apkName = apkName,
                    apkSize = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L,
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
     * Streams [url] into [target], reporting bytes written against the total.
     *
     * The body is streamed rather than held in memory, and written to a sibling
     * `.part` that is renamed into place only when complete. An interrupted
     * download is therefore never mistaken for a finished APK.
     */
    fun download(url: String, target: File, onProgress: (Long, Long) -> Unit) {
        val partial = File(target.parentFile, target.name + ".part")
        val connection = (java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/vnd.android.package-archive")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code from ${java.net.URI(url).host}")
            val total = connection.contentLengthLong
            target.parentFile?.mkdirs()
            partial.delete()
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        onProgress(done, total)
                    }
                }
            }
            if (target.exists()) target.delete()
            check(partial.renameTo(target)) { "could not put the download in place" }
        } catch (e: Throwable) {
            partial.delete()
            throw e
        } finally {
            connection.disconnect()
        }
    }
}
