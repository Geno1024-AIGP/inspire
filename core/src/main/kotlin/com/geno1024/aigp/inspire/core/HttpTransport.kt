package com.geno1024.aigp.inspire.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * HTTP transport shared by every protocol version.
 *
 * Authentication is HTTP Basic when a username or password is configured;
 * `x-opencode-directory` scopes a request to one project directory.
 */
class HttpTransport(
    serverUrl: String,
    private val username: String? = null,
    private val password: String? = null,
) {
    val base: String = serverUrl.trim().trimEnd('/')

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val connectionPool = ConnectionPool(5, 30, TimeUnit.SECONDS)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .connectionPool(connectionPool)
        .addInterceptor { chain ->
            val request = chain.request()
            val safeMethod = request.method == "GET" || request.method == "HEAD"
            val maxAttempts = if (safeMethod) 3 else 1
            var last: IOException? = null
            for (attempt in 0 until maxAttempts) {
                try {
                    return@addInterceptor chain.proceed(request)
                } catch (e: IOException) {
                    val msg = e.message.orEmpty()
                    val transient = e is java.io.EOFException ||
                        msg.contains("unexpected end of stream") ||
                        msg.contains("Connection reset") ||
                        msg.contains("broken pipe")
                    if (!transient || attempt == maxAttempts - 1) throw e
                    last = e
                    connectionPool.evictAll()
                }
            }
            throw last ?: IOException("request failed")
        }
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val authHeader: String? =
        if (username.isNullOrEmpty() && password.isNullOrEmpty()) null
        else Credentials.basic(username.orEmpty(), password.orEmpty(), Charsets.UTF_8)

    fun headersFor(directory: String?, extra: Map<String, String> = emptyMap()): Map<String, String> {
        val headers = HashMap<String, String>(extra)
        if (!directory.isNullOrBlank()) headers["x-opencode-directory"] = directory
        return headers
    }

    suspend fun <T> execute(
        method: String,
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        readTimeoutSeconds: Long = 30L,
        deserialize: (String) -> T,
    ): T = deserialize(executeRaw(method, path, body, headers, readTimeoutSeconds).first)

    suspend fun executeBytes(
        method: String,
        path: String,
        body: ByteArray = ByteArray(0),
        contentType: String = "application/octet-stream",
        headers: Map<String, String> = emptyMap(),
        readTimeoutSeconds: Long = 30L,
    ): String = executeRawBytes(method, path, body, contentType, headers, readTimeoutSeconds).first

    suspend fun executeRaw(
        method: String,
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        readTimeoutSeconds: Long = 30L,
    ): Pair<String, Map<String, String>> = executeRawWithBody(
        method,
        path,
        headers,
        readTimeoutSeconds,
    ) { (body ?: "").toRequestBody(jsonMedia) }

    suspend fun executeRawBytes(
        method: String,
        path: String,
        body: ByteArray = ByteArray(0),
        contentType: String = "application/octet-stream",
        headers: Map<String, String> = emptyMap(),
        readTimeoutSeconds: Long = 30L,
    ): Pair<String, Map<String, String>> = executeRawWithBody(
        method,
        path,
        headers,
        readTimeoutSeconds,
    ) { body.toRequestBody(contentType.toMediaType()) }

    private suspend fun executeRawWithBody(
        method: String,
        path: String,
        headers: Map<String, String>,
        readTimeoutSeconds: Long,
        body: () -> okhttp3.RequestBody,
    ): Pair<String, Map<String, String>> {
        // Errors must not be resumed into a cancelled continuation from an OkHttp
        // callback: that dispatches them on OkHttp's thread and can crash.
        // Carry them as a value and throw inside the coroutine instead.
        val result = suspendCancellableCoroutine<Result<Pair<String, Map<String, String>>>> { cont ->
            val reqBuilder = Request.Builder().url("$base$path")
            authHeader?.let { reqBuilder.header("Authorization", it) }
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            when (method) {
                "GET" -> reqBuilder.get()
                "POST", "PUT", "PATCH", "DELETE" -> reqBuilder.method(method, body())
                else -> throw IllegalArgumentException("Unsupported method: $method")
            }
            val request = reqBuilder.build()
            val call = newCall(request, readTimeoutSeconds)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    try {
                        cont.resumeIfActive(Result.failure(e))
                    } catch (_: Throwable) {
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val value = runCatching {
                            response.use {
                                val text = it.body.string().orEmpty()
                                if (!it.isSuccessful) throw IOException("HTTP ${it.code}: $text")
                                val respHeaders = HashMap<String, String>()
                                for (name in it.headers.names()) {
                                    it.header(name)?.let { v -> respHeaders[name] = v }
                                }
                                text to respHeaders
                            }
                        }
                        cont.resumeIfActive(value)
                    } catch (t: Throwable) {
                        try {
                            cont.resumeIfActive(Result.failure(t as? IOException ?: IOException(t.message, t)))
                        } catch (_: Throwable) {
                        }
                    }
                }
            })
        }
        return result.getOrThrow()
    }

    /** Server-sent events. Each emitted string is one SSE block, without the `data:` prefix stripped. */
    fun stream(path: String, headers: Map<String, String> = emptyMap()): Flow<String> = flow {
        val req = Request.Builder().url("$base$path")
        authHeader?.let { req.header("Authorization", it) }
        headers.forEach { (k, v) -> req.header(k, v) }
        // An idle event stream is normal; only the connect timeout should apply.
        val streamingClient = client.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).build()
        val call = streamingClient.newCall(req.build())
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Event stream HTTP ${response.code}")
                }
                val source = response.body.source()
                val buf = StringBuilder()
                while (!call.isCanceled()) {
                    val line = source.readUtf8Line() ?: break
                    if (line.isEmpty()) {
                        if (buf.isNotEmpty()) {
                            emit(buf.toString())
                            buf.clear()
                        }
                    } else {
                        if (buf.isEmpty()) buf.append(line) else buf.append('\n').append(line)
                    }
                }
            }
        } finally {
            call.cancel()
        }
    }.flowOn(Dispatchers.IO)

    /** Cheap reachability probe with a short timeout; `null` when the request failed. */
    suspend fun probe(path: String): Probe? {
        val result = suspendCancellableCoroutine<Result<Probe?>> { cont ->
            val reqBuilder = Request.Builder().url("$base$path")
            authHeader?.let { reqBuilder.header("Authorization", it) }
            val call = newCall(reqBuilder.get().build(), 8L)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    try {
                        cont.resumeIfActive(Result.success(null))
                    } catch (_: Throwable) {
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val value = runCatching {
                            val probe = Probe(response.code, response.header("Content-Type"))
                            response.close()
                            probe
                        }
                        cont.resumeIfActive(value)
                    } catch (t: Throwable) {
                        try {
                            cont.resumeIfActive(Result.failure(t as? IOException ?: IOException(t.message, t)))
                        } catch (_: Throwable) {
                        }
                    }
                }
            })
        }
        return result.getOrThrow()
    }

    fun probeOk(probe: Probe?): Boolean {
        val r = probe ?: return false
        val contentType = r.contentType?.substringBefore(';')?.trim()?.lowercase()
        if (contentType == "text/html") return false
        return r.code in 200..399 || r.code == 400
    }

    suspend fun getJsonObject(path: String, headers: Map<String, String> = emptyMap()): JsonObject? =
        runCatching {
            execute("GET", path, headers = headers, readTimeoutSeconds = 8L) { text ->
                if (text.isBlank()) null else json.parseToJsonElement(text).jsonObject
            }
        }.getOrNull()

    fun query(params: Map<String, String?>): String {
        val sb = StringBuilder("?")
        var first = true
        for ((k, v) in params) {
            if (v.isNullOrBlank()) continue
            if (!first) sb.append('&')
            first = false
            sb.append(k).append('=').append(java.net.URLEncoder.encode(v, "UTF-8"))
        }
        return if (first) "" else sb.toString()
    }

    private fun newCall(request: Request, readTimeoutSeconds: Long): Call =
        if (readTimeoutSeconds == 30L) client.newCall(request)
        else client.newBuilder().readTimeout(readTimeoutSeconds, TimeUnit.SECONDS).build().newCall(request)
}

data class Probe(val code: Int, val contentType: String?)

/**
 * Resuming a cancelled continuation is a no-op, but resuming it *with an
 * exception* hands that exception to the coroutine's handler on whichever
 * thread calls resume — here OkHttp's pool, where it is uncaught and fatal.
 * Callbacks therefore always carry a [Result] and use this helper instead.
 */
internal fun <T> CancellableContinuation<T>.resumeIfActive(value: T) {
    if (isActive) resume(value)
}
