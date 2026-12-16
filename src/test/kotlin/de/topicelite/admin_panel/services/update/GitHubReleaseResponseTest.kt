package de.topicelite.admin_panel.services.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Answers of `GET /repos/{owner}/{repo}/releases/latest`, shortened to the fields that matter. */
class GitHubReleaseResponseTest {

    private val repo = "TopicElite/te-admin-panel"

    private fun release(tag: String, url: String = "https://github.com/$repo/releases/tag/$tag", prerelease: Boolean = false, draft: Boolean = false) = """
        {
          "url": "https://api.github.com/repos/$repo/releases/1",
          "html_url": "$url",
          "tag_name": "$tag",
          "name": "<script>alert(1)</script>",
          "draft": $draft,
          "prerelease": $prerelease,
          "body": "## Notes\n<img src=x onerror=alert(1)>",
          "assets": []
        }
    """.trimIndent()

    private fun read(status: Int, body: String?, remaining: String? = null) = GitHubReleaseResponse.read(repo, status, body, remaining)

    @Test
    fun `reads version, tag and release page, nothing else`() {
        val found = assertIs<ReleaseLookup.Found>(read(200, release("v1.4.2")))
        assertEquals(LatestRelease(SemanticVersion(1, 4, 2), "v1.4.2", "https://github.com/$repo/releases/tag/v1.4.2"), found.release)
    }

    @Test
    fun `a release page outside github is replaced by the releases list`() {
        listOf("https://evil.example/x", "javascript:alert(1)", "https://github.com/a b", "").forEach { url ->
            val found = assertIs<ReleaseLookup.Found>(read(200, release("v1.0.0", url = url)), url)
            assertEquals("https://github.com/$repo/releases", found.release.url)
        }
    }

    @Test
    fun `drafts, pre-releases and tags that are no version count as no release`() {
        assertIs<ReleaseLookup.Failed>(read(200, release("v2.0.0", prerelease = true)))
        assertIs<ReleaseLookup.Failed>(read(200, release("v2.0.0", draft = true)))
        assertIs<ReleaseLookup.Failed>(read(200, release("v2.0.0-rc.1")))
        assertIs<ReleaseLookup.Failed>(read(200, release("nightly")))
    }

    @Test
    fun `broken bodies fail without an exception`() {
        listOf(null, "", "not json", "[]", "{}", """{"tag_name": 5}""").forEach { body ->
            assertIs<ReleaseLookup.Failed>(read(200, body), body)
        }
    }

    @Test
    fun `status codes become readable reasons`() {
        assertEquals("Kein Release in $repo gefunden", assertIs<ReleaseLookup.Failed>(read(404, "{}")).reason)
        assertEquals("Rate-Limit von GitHub erreicht, nächster Versuch später", assertIs<ReleaseLookup.Failed>(read(403, "{}", "0")).reason)
        assertEquals("Rate-Limit von GitHub erreicht, nächster Versuch später", assertIs<ReleaseLookup.Failed>(read(429, "{}")).reason)
        assertEquals("GitHub antwortet mit HTTP 403", assertIs<ReleaseLookup.Failed>(read(403, "{}", "12")).reason)
        assertEquals("GitHub antwortet mit HTTP 502", assertIs<ReleaseLookup.Failed>(read(502, null)).reason)
    }
}
