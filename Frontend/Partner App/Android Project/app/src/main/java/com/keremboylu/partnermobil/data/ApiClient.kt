package com.keremboylu.partnermobil.data

import com.keremboylu.partnermobil.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Error from the partner API. [code] is the `error` field of the body, when there is one. */
class ApiException(val kind: Kind, val status: Int = 0, val code: String? = null) : Exception(code ?: kind.name) {
    enum class Kind { Configuration, Network, Decoding, Unauthorized, Server }

    /** Someone else changed the order; reload before trying again. */
    val isConflict: Boolean
        get() = status == 409 && code in setOf("assignment_changed", "status_changed", "invalid_transition", "quote_changed")
}

val PartnerJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
}

/**
 * Talks to the partner API: gateway header (debug only), Bearer token, JSON and error codes.
 * A 401 without an error body on an authorized call means the session is over.
 */
class ApiClient(
    private val baseUrl: String = BuildConfig.API_BASE_URL,
    private val devKey: String = BuildConfig.DEV_ACCESS_KEY,
) {
    @Volatile var token: String? = null
    var onUnauthorized: (() -> Unit)? = null

    suspend fun get(path: String, query: Map<String, String> = emptyMap()): String =
        send("GET", path, query = query)

    suspend fun post(path: String, body: JsonElement? = null, authorized: Boolean = true): String =
        send("POST", path, body = body, authorized = authorized)

    suspend fun delete(path: String): String = send("DELETE", path)

    private suspend fun send(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        authorized: Boolean = true,
    ): String {
        val url = buildUrl(path, query)
        val bearer = token
        val result = withContext(Dispatchers.IO) {
            val connection = try {
                url.openConnection() as HttpURLConnection
            } catch (error: IOException) {
                throw ApiException(ApiException.Kind.Network)
            }
            try {
                connection.requestMethod = method
                connection.connectTimeout = 15_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("Accept", "application/json")
                if (devKey.isNotBlank()) connection.setRequestProperty("X-Grad-Dev-Key", devKey)
                if (authorized && bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                status to text
            } catch (error: IOException) {
                throw ApiException(ApiException.Kind.Network)
            } finally {
                connection.disconnect()
            }
        }
        val (status, text) = result
        if (status in 200..299) return text

        val code = runCatching {
            (PartnerJson.parseToJsonElement(text) as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        if (status == 401) {
            if (authorized && bearer != null && code == null) onUnauthorized?.invoke()
            throw ApiException(ApiException.Kind.Unauthorized, 401, code)
        }
        throw ApiException(ApiException.Kind.Server, status, code)
    }

    private fun buildUrl(path: String, query: Map<String, String>): URL {
        val base = runCatching { URI(baseUrl.trim()) }.getOrNull()
        if (base == null || base.scheme?.lowercase() != "https" || base.host == null || base.userInfo != null) {
            throw ApiException(ApiException.Kind.Configuration)
        }
        val root = baseUrl.trim().trimEnd('/')
        val queryText = if (query.isEmpty()) "" else query.entries.joinToString("&", prefix = "?") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        return URL("$root/${path.trimStart('/')}$queryText")
    }
}

inline fun <reified T> String.decode(): T = try {
    PartnerJson.decodeFromString<T>(this)
} catch (error: Exception) {
    throw ApiException(ApiException.Kind.Decoding)
}
