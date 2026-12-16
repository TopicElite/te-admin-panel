package de.topicelite.admin_panel.services.update

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** The latest stable release of the repository, reduced to what the notice shows. */
data class LatestRelease(
    val version: SemanticVersion,
    /** Tag as on GitHub, e.g. `v1.2.3`. */
    val tag: String,
    /** Release page with the notes; always below `https://github.com/`. */
    val url: String,
)

/** Answer of one lookup. A [Failed] reason is short plain text for the settings page and the log. */
sealed interface ReleaseLookup {
    data class Found(val release: LatestRelease) : ReleaseLookup
    data class Failed(val reason: String) : ReleaseLookup
}

/** Where the latest release comes from. An interface so tests hand in answers without a network. */
fun interface ReleaseSource {
    /** [repository] is `owner/name`, already validated by the setting. */
    fun latest(repository: String): ReleaseLookup
}

/**
 * `GET https://api.github.com/repos/{owner}/{repo}/releases/latest` without a token — the only request the
 * update check makes. GitHub answers it with the newest release that is neither a draft nor a pre-release.
 * The release notes are never read; the panel only links to the release page.
 */
@Component
class GitHubReleaseSource(@Value("\${spring.application.version:unknown}") version: String) : ReleaseSource {

    private val userAgent = "te-admin-panel/" + version.filter { it.isLetterOrDigit() || it in ".-+" }.ifEmpty { "unknown" }

    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(TIMEOUT)
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    override fun latest(repository: String): ReleaseLookup {
        val request = HttpRequest.newBuilder(URI.create("$API/repos/$repository/releases/latest"))
            .timeout(TIMEOUT)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", API_VERSION)
            .header("User-Agent", userAgent)
            .GET()
            .build()
        return try {
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            GitHubReleaseResponse.read(repository, response.statusCode(), response.body(), response.headers().firstValue(REMAINING).orElse(null))
        } catch (e: IOException) {
            ReleaseLookup.Failed("GitHub nicht erreichbar (${e.javaClass.simpleName})")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            ReleaseLookup.Failed("Abfrage abgebrochen")
        }
    }

    private companion object {
        const val API = "https://api.github.com"
        const val API_VERSION = "2022-11-28"
        const val REMAINING = "x-ratelimit-remaining"
        val TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}

/** Turns the answer of the releases API into a [ReleaseLookup]. Separate from the HTTP call so tests read canned answers. */
object GitHubReleaseResponse {
    private val mapper = jacksonObjectMapper()
    private const val RELEASE_PAGE_PREFIX = "https://github.com/"

    fun read(repository: String, status: Int, body: String?, rateLimitRemaining: String?): ReleaseLookup = when {
        status == 200 -> parse(repository, body)
        status == 404 -> ReleaseLookup.Failed("Kein Release in $repository gefunden")
        status == 429 || status == 403 && rateLimitRemaining == "0" -> ReleaseLookup.Failed("Rate-Limit von GitHub erreicht, nächster Versuch später")
        else -> ReleaseLookup.Failed("GitHub antwortet mit HTTP $status")
    }

    private fun parse(repository: String, body: String?): ReleaseLookup {
        val json = runCatching { mapper.readTree(body.orEmpty()) }.getOrNull()
            ?.takeIf { it.isObject } ?: return ReleaseLookup.Failed("Antwort von GitHub ist kein JSON")
        if (json.flag("draft") || json.flag("prerelease")) return ReleaseLookup.Failed("Kein stabiles Release gefunden")
        val tag = json.text("tag_name") ?: return ReleaseLookup.Failed("Antwort von GitHub ohne Tag")
        val version = SemanticVersion.parse(tag) ?: return ReleaseLookup.Failed("Tag ist keine Version")
        if (version.isPreRelease) return ReleaseLookup.Failed("Kein stabiles Release gefunden")
        val url = json.text("html_url")?.takeIf { it.startsWith(RELEASE_PAGE_PREFIX) && it.none(Char::isWhitespace) }
            ?: "$RELEASE_PAGE_PREFIX$repository/releases"
        return ReleaseLookup.Found(LatestRelease(version, tag.trim(), url))
    }

    private fun JsonNode.flag(field: String): Boolean = get(field)?.asBoolean(false) ?: false
    private fun JsonNode.text(field: String): String? = get(field)?.takeIf { it.isTextual }?.asText()?.takeIf { it.isNotBlank() }
}
