package app.kholo.reader.core.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TIMEOUT_MS = 10_000
private const val HTTP_OK_FIRST = 200
private const val HTTP_OK_LAST = 299
private const val HTTP_CLIENT_FIRST = 400
private const val HTTP_CLIENT_LAST = 499
private const val HTTP_TIMEOUT = 408
private const val HTTP_TOO_MANY = 429

/**
 * Docvue ke server ko ek chhota JSON. Android ka apna HttpURLConnection, koi library nahi.
 * Main thread par mat bulao: jawab aane tak rukta hai.
 */
fun postJson(endpoint: String, json: String): PostResult = try {
    val connection = URL(endpoint).openConnection() as HttpURLConnection
    try {
        val bytes = json.toByteArray(Charsets.UTF_8)
        connection.requestMethod = "POST"
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.doOutput = true
        connection.useCaches = false
        connection.instanceFollowRedirects = false
        // Android ka default user agent phone ka model aur build batata hai. Server ko woh nahi chahiye.
        connection.setRequestProperty("User-Agent", "docvue-app")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setFixedLengthStreamingMode(bytes.size)
        connection.outputStream.use { it.write(bytes) }
        resultOf(connection.responseCode)
    } finally {
        connection.disconnect()
    }
} catch (_: IOException) {
    PostResult.Retry
} catch (_: SecurityException) {
    PostResult.Retry
}

internal fun resultOf(code: Int): PostResult = when (code) {
    in HTTP_OK_FIRST..HTTP_OK_LAST -> PostResult.Done
    HTTP_TIMEOUT, HTTP_TOO_MANY -> PostResult.Retry
    in HTTP_CLIENT_FIRST..HTTP_CLIENT_LAST -> PostResult.Rejected
    else -> PostResult.Retry
}
