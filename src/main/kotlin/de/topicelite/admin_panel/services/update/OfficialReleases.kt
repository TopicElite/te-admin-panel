package de.topicelite.admin_panel.services.update

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * The two repositories one-click updates load from. Fixed in the code on purpose: `update-check.repository` may point
 * the notice to a fork, downloads never follow it.
 */
enum class OfficialRepo(val slug: String) {
    PANEL("TopicElite/te-admin-panel"),
    SCRIPTS("TopicElite/te-scripts");

    /** Tag of the release that ships [resource] at [version]: the panel tags `vX.Y.Z`, te-scripts `<res>-vX.Y.Z`. */
    fun releaseTag(resource: String, version: SemanticVersion): String = if (this == PANEL) "v$version" else "$resource-v$version"

    /** Workflow that has to have built a file of [tag], as the attestation certificate names it. */
    fun workflowIdentity(tag: String): String = "https://github.com/$slug/.github/workflows/release.yml@refs/tags/$tag"

    fun assetUrl(tag: String, file: String): String = "https://github.com/$slug/releases/download/$tag/$file"

    companion object {
        fun ofSlug(slug: String?): OfficialRepo? = entries.firstOrNull { it.slug.equals(slug, ignoreCase = true) }
    }
}

/** A resource as the newest `versions.json` of its repository names it. */
data class ReleasedResource(
    val repo: OfficialRepo,
    val name: String,
    val version: SemanticVersion,
    /** First release with this version; its assets hold the archive. */
    val tag: String,
    val bridgeMin: SemanticVersion?,
) {
    val archive: String get() = "$name-$version.zip"
}

/** `versions.json` of one repository, or why it could not be read ([reason] for the page). */
sealed interface ReleaseIndex {
    data class Found(val resources: Map<String, ReleasedResource>) : ReleaseIndex
    data class Failed(val reason: UiMessage) : ReleaseIndex
}

/**
 * Reads `releases/latest/download/versions.json` of both [OfficialRepo]s: plain release downloads, no API quota.
 * Kept 10 minutes per repository; a failed read is kept as well, so a page full of servers asks once.
 */
@Component
class OfficialReleases(private val http: ReleaseHttp) {
    internal var clock: Clock = Clock.systemUTC()

    private class Cached(val index: ReleaseIndex, val at: Instant)

    private val cache = ConcurrentHashMap<OfficialRepo, Cached>()

    fun index(repo: OfficialRepo): ReleaseIndex {
        cache[repo]?.takeIf { Duration.between(it.at, clock.instant()) < TTL }?.let { return it.index }
        val index = load(repo)
        cache[repo] = Cached(index, clock.instant())
        return index
    }

    /** Both repositories, the panel's first: a name in both counts from the panel (te_bridge cannot come from elsewhere). */
    fun all(): Map<String, ReleasedResource> {
        val out = LinkedHashMap<String, ReleasedResource>()
        OfficialRepo.entries.forEach { repo -> (index(repo) as? ReleaseIndex.Found)?.resources?.forEach { (k, v) -> out.putIfAbsent(k, v) } }
        return out
    }

    fun forget() = cache.clear()

    private fun load(repo: OfficialRepo): ReleaseIndex {
        val answer = try {
            http.get("https://github.com/${repo.slug}/releases/latest/download/versions.json", MAX_INDEX_BYTES)
        } catch (e: UpdateException) {
            return ReleaseIndex.Failed(e.ui)
        }
        return when (answer.status) {
            OK -> VersionsJson.read(repo, answer.body.toString(Charsets.UTF_8))
            NOT_FOUND -> ReleaseIndex.Failed(UiMessage("updates.error.no-release", repo.slug))
            else -> ReleaseIndex.Failed(UiMessage("updates.error.http", answer.status))
        }
    }

    private companion object {
        const val OK = 200
        const val NOT_FOUND = 404
        const val MAX_INDEX_BYTES = 256L * 1024
        val TTL: Duration = Duration.ofMinutes(10)
    }
}

/** `{schema:1, repo, resources:{<res>:{version, tag, bridgeMin}}}` from `release.yml`; separate so tests read canned text. */
object VersionsJson {
    private val mapper = jacksonObjectMapper()
    private val NAME = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val TAG = Regex("^[A-Za-z0-9._-]{1,100}$")

    fun read(repo: OfficialRepo, text: String): ReleaseIndex {
        val json = runCatching { mapper.readTree(text) }.getOrNull()?.takeIf { it.isObject }
            ?: return ReleaseIndex.Failed(UiMessage("updates.error.index-unreadable", repo.slug))
        if (json.path("schema").asInt(0) != 1) return ReleaseIndex.Failed(UiMessage("updates.error.index-unreadable", repo.slug))
        // A versions.json that names another repository is not ours (a misplaced or forged file): nothing from it counts.
        if (!json.path("repo").asText("").equals(repo.slug, ignoreCase = true)) {
            return ReleaseIndex.Failed(UiMessage("updates.error.index-foreign", repo.slug, json.path("repo").asText("")))
        }
        val resources = json.path("resources").properties().mapNotNull { (name, entry) -> resource(repo, name, entry) }
        return ReleaseIndex.Found(resources.associateBy { it.name })
    }

    private fun resource(repo: OfficialRepo, name: String, entry: JsonNode): ReleasedResource? {
        if (!NAME.matches(name)) return null
        val version = SemanticVersion.parse(entry.path("version").asText(null)) ?: return null
        if (version.isPreRelease) return null
        val tag = entry.path("tag").asText("").takeIf(TAG::matches) ?: repo.releaseTag(name, version)
        return ReleasedResource(repo, name, version, tag, SemanticVersion.parse(entry.path("bridgeMin").asText(null)))
    }
}
