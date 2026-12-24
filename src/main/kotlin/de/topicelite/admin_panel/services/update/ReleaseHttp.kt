package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** A step of a one-click update that cannot go on; [message] English for the log, [ui] for the page. */
class UpdateException(message: String, val ui: UiMessage) : RuntimeException(message)

/** Answer of [ReleaseHttp.get]: status and body, the body only up to the limit asked for. */
class HttpAnswer(val status: Int, val body: ByteArray, val headers: Map<String, List<String>>) {
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

/** The HTTP the downloads go through; an interface so tests answer without a network. */
interface ReleaseHttp {
    /** GET with the body read into memory, at most [maxBytes]; more is an [UpdateException]. */
    fun get(url: String, maxBytes: Long, headers: Map<String, String> = emptyMap()): HttpAnswer

    /** GET streamed into [out], at most [maxBytes]; returns the status (anything but 200 writes nothing). */
    fun download(url: String, maxBytes: Long, out: OutputStream): Int
}

/**
 * HTTPS only, and a redirect only to a host of [ALLOWED_HOSTS]: GitHub sends release assets on to its storage hosts,
 * anything else is refused. Redirects are followed by hand for that reason (the JDK client would follow any).
 */
@Component
class GitHubReleaseHttp(@Value("\${spring.application.version:unknown}") version: String) : ReleaseHttp {
    private val userAgent = "te-admin-panel/" + version.filter { it.isLetterOrDigit() || it in ".-+" }.ifEmpty { "unknown" }

    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT)
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()

    override fun get(url: String, maxBytes: Long, headers: Map<String, String>): HttpAnswer {
        val response = send(url, headers)
        response.body().use { body ->
            val bytes = if (response.statusCode() == OK) readLimited(body, maxBytes, url) else body.readNBytes(ERROR_BODY_BYTES)
            return HttpAnswer(response.statusCode(), bytes, response.headers().map())
        }
    }

    override fun download(url: String, maxBytes: Long, out: OutputStream): Int {
        val response = send(url, emptyMap())
        response.body().use { body ->
            if (response.statusCode() != OK) return response.statusCode()
            copyLimited(body, out, maxBytes, url)
            return OK
        }
    }

    private fun send(url: String, headers: Map<String, String>): HttpResponse<InputStream> {
        var current = checked(url)
        repeat(MAX_REDIRECTS + 1) {
            val request = HttpRequest.newBuilder(current).timeout(REQUEST_TIMEOUT).header("User-Agent", userAgent)
            // Headers (a token) only go to the host they were meant for, never along a redirect.
            if (current.toString() == url) headers.forEach { (k, v) -> request.header(k, v) }
            val response = try {
                client.send(request.GET().build(), HttpResponse.BodyHandlers.ofInputStream())
            } catch (e: IOException) {
                throw UpdateException("GitHub unreachable: ${e.javaClass.simpleName}", UiMessage("updates.error.unreachable"))
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw UpdateException("Interrupted", UiMessage("updates.error.unreachable"))
            }
            if (response.statusCode() !in REDIRECTS) return response
            response.body().close()
            val location = response.headers().firstValue("location").orElse(null)
                ?: throw UpdateException("Redirect without a target from $current", UiMessage("updates.error.redirect", current.host))
            current = checked(current.resolve(location).toString())
        }
        throw UpdateException("Too many redirects for $url", UiMessage("updates.error.redirect", current.host))
    }

    private fun readLimited(body: InputStream, maxBytes: Long, url: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        copyLimited(body, out, maxBytes, url)
        return out.toByteArray()
    }

    private fun copyLimited(body: InputStream, out: OutputStream, maxBytes: Long, url: String) {
        val buffer = ByteArray(BUFFER)
        var total = 0L
        while (true) {
            val read = body.read(buffer)
            if (read < 0) return
            total += read
            if (total > maxBytes) throw UpdateException("$url is larger than $maxBytes bytes", UiMessage("updates.error.too-large", maxBytes / MB))
            out.write(buffer, 0, read)
        }
    }

    companion object {
        /** Release downloads redirect from github.com to these storage hosts (checked against real answers). */
        val ALLOWED_HOSTS = setOf("github.com", "api.github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
        private const val OK = 200
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)
        private const val MAX_REDIRECTS = 5
        private const val ERROR_BODY_BYTES = 4096
        private const val BUFFER = 64 * 1024
        private const val MB = 1024L * 1024
        private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(10)
        private val REQUEST_TIMEOUT: Duration = Duration.ofMinutes(5)

        /** Only https to an allowed host, without user info or another port. */
        fun checked(url: String): URI {
            val uri = runCatching { URI.create(url) }.getOrNull()
            if (uri == null || uri.scheme != "https" || uri.host?.lowercase() !in ALLOWED_HOSTS || uri.userInfo != null || uri.port !in setOf(-1, 443)) {
                throw UpdateException("Refused address $url", UiMessage("updates.error.redirect", uri?.host ?: url))
            }
            return uri
        }
    }
}
