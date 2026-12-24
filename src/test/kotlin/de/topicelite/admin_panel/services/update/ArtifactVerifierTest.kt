package de.topicelite.admin_panel.services.update

import dev.sigstore.TrustedRootProvider
import dev.sigstore.tuf.SigstoreTufClient
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The attestation of te_world-1.1.0.zip from the real release v1.1.0 of te-admin-panel (stored answer of the attestations
 * API). Needs the Sigstore trust root from the network (tuf-repo-cdn.sigstore.dev); skipped without it.
 */
class ArtifactVerifierTest {
    @TempDir lateinit var temp: Path
    private lateinit var root: TrustedRootProvider
    private val bundles = AttestationCheck.bundles(javaClass.getResource("/updates/attestation-te-admin-panel-v1.1.0.json")!!.readText())
    private val teWorld = "4abfc0f7adc9fefea57e3aceb5021ea4cc3af324ebff8e95218161862bd97d2e"

    @BeforeEach
    fun setUp() {
        assumeTrue(runCatching { Socket().use { it.connect(InetSocketAddress("tuf-repo-cdn.sigstore.dev", 443), 5000) } }.isSuccess, "no network")
        root = TrustedRootProvider.from(SigstoreTufClient.builder().usePublicGoodInstance().tufCacheLocation(temp.resolve("tuf")))
    }

    @Test
    fun `the real attestation proves the file was built by the release workflow at its tag`() {
        assertEquals(1, bundles.size)
        AttestationCheck.verify(teWorld, bundles, AttestationIdentity(OfficialRepo.PANEL, "v1.1.0"), root)
    }

    @Test
    fun `another tag, another repository or another digest is refused`() {
        assertFailsWith<UpdateException> { AttestationCheck.verify(teWorld, bundles, AttestationIdentity(OfficialRepo.PANEL, "v1.0.0"), root) }
        assertFailsWith<UpdateException> { AttestationCheck.verify(teWorld, bundles, AttestationIdentity(OfficialRepo.SCRIPTS, "v1.1.0"), root) }
        assertFailsWith<UpdateException> { AttestationCheck.verify("0".repeat(64), bundles, AttestationIdentity(OfficialRepo.PANEL, "v1.1.0"), root) }
        assertFailsWith<UpdateException> { AttestationCheck.verify(teWorld, emptyList(), AttestationIdentity(OfficialRepo.PANEL, "v1.1.0"), root) }
    }
}
