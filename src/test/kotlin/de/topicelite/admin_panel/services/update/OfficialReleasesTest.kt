package de.topicelite.admin_panel.services.update

import org.junit.jupiter.api.Test
import java.io.OutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class OfficialReleasesTest {
    private val panelIndex = """
        {"schema":1,"repo":"TopicElite/te-admin-panel","resources":{
          "te_bridge":{"version":"1.1.0","tag":"v1.1.0"},
          "te_staff":{"version":"1.1.0","tag":"v1.1.0","bridgeMin":"1.1.0"},
          "te_pre":{"version":"1.2.0-rc.1","tag":"v1.2.0-rc.1"},
          "../evil":{"version":"1.0.0"}
        }}
    """.trimIndent()

    @Test
    fun `reads versions json with tag and bridge minimum, skipping pre-releases and bad names`() {
        val index = assertIs<ReleaseIndex.Found>(VersionsJson.read(OfficialRepo.PANEL, panelIndex))
        assertEquals(setOf("te_bridge", "te_staff"), index.resources.keys)
        val staff = index.resources.getValue("te_staff")
        assertEquals("v1.1.0", staff.tag)
        assertEquals(SemanticVersion.parse("1.1.0"), staff.bridgeMin)
        assertNull(index.resources.getValue("te_bridge").bridgeMin)
        assertEquals("te_staff-1.1.0.zip", staff.archive)
    }

    @Test
    fun `a versions json of another repository counts for nothing`() {
        assertIs<ReleaseIndex.Failed>(VersionsJson.read(OfficialRepo.SCRIPTS, panelIndex))
        assertIs<ReleaseIndex.Failed>(VersionsJson.read(OfficialRepo.PANEL, "{\"schema\":2}"))
    }

    @Test
    fun `tags, identities and asset addresses per repository`() {
        val v = SemanticVersion.parse("1.3.0")!!
        assertEquals("v1.3.0", OfficialRepo.PANEL.releaseTag("te_bridge", v))
        assertEquals("te_garage-v1.3.0", OfficialRepo.SCRIPTS.releaseTag("te_garage", v))
        assertEquals("https://github.com/TopicElite/te-scripts/.github/workflows/release.yml@refs/tags/te_garage-v1.3.0",
            OfficialRepo.SCRIPTS.workflowIdentity("te_garage-v1.3.0"))
    }

    @Test
    fun `only https to github hosts, without user info or other ports`() {
        GitHubReleaseHttp.checked("https://release-assets.githubusercontent.com/x")
        listOf("http://github.com/x", "https://evil.example/x", "https://user@github.com/x", "https://github.com:8443/x", "https://github.com.evil.example/x")
            .forEach { assertFailsWith<UpdateException>(it) { GitHubReleaseHttp.checked(it) } }
    }

    @Test
    fun `index is cached and a 404 says there is no release yet`() {
        var calls = 0
        val http = object : ReleaseHttp {
            override fun get(url: String, maxBytes: Long, headers: Map<String, String>): HttpAnswer {
                calls++
                return if (url.contains("te-scripts")) HttpAnswer(404, ByteArray(0), emptyMap()) else HttpAnswer(200, panelIndex.toByteArray(), emptyMap())
            }
            override fun download(url: String, maxBytes: Long, out: OutputStream): Int = 404
        }
        val releases = OfficialReleases(http)
        assertEquals(setOf("te_bridge", "te_staff"), releases.all().keys)
        assertIs<ReleaseIndex.Failed>(releases.index(OfficialRepo.SCRIPTS))
        releases.all()
        assertEquals(2, calls)
    }

    @Test
    fun `checksum files name their file`() {
        val hex = "4abfc0f7adc9fefea57e3aceb5021ea4cc3af324ebff8e95218161862bd97d2e"
        assertEquals(hex, ChecksumFile.parse("$hex  te_world-1.1.0.zip\n", "te_world-1.1.0.zip"))
        assertNull(ChecksumFile.parse("$hex  te_staff-1.1.0.zip\n", "te_world-1.1.0.zip"))
        assertNull(ChecksumFile.parse("nonsense", "te_world-1.1.0.zip"))
    }
}
