package de.topicelite.admin_panel.services.update

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.UpdateCheckSettings
import dev.sigstore.KeylessVerifier
import dev.sigstore.TrustedRootProvider
import dev.sigstore.VerificationOptions
import dev.sigstore.bundle.Bundle
import dev.sigstore.strings.StringMatcher
import dev.sigstore.tuf.SigstoreTufClient
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.HexFormat

/** Who has to have built a file: the release workflow of [repo] at [tag] ([OfficialRepo.workflowIdentity]). */
data class AttestationIdentity(val repo: OfficialRepo, val tag: String) {
    val subject: String get() = repo.workflowIdentity(tag)

    companion object {
        const val ISSUER = "https://token.actions.githubusercontent.com"
    }
}

/** Proves where a downloaded file comes from; throws [UpdateException] when it cannot. Never "maybe". */
fun interface ArtifactVerifier {
    fun verify(sha256: String, identity: AttestationIdentity)
}

/**
 * GitHub build attestations, checked with Sigstore: the bundle comes from the attestations API of the repository, the
 * check runs here (certificate chain to Fulcio, transparency log entry, signature over the in-toto statement, the file's
 * digest among its subjects, issuer and workflow identity). Fail closed: no bundle, no API, no trust root — no update.
 * Bundles are kept per digest below `<data>/updates/attestations`, so each file costs one API request at most.
 */
@Component
class SigstoreArtifactVerifier(
    private val http: ReleaseHttp,
    private val settings: SettingsService,
    dataDir: PanelDataDir,
) : ArtifactVerifier {
    private val logger = LoggerFactory.getLogger(SigstoreArtifactVerifier::class.java)
    private val bundles: Path = dataDir.root.resolve("updates").resolve("attestations")
    private val tufCache: Path = dataDir.root.resolve("updates").resolve("sigstore")

    /** Replaced in tests; the public Sigstore instance with its trust root kept below the data folder otherwise. */
    internal var trustedRoot: TrustedRootProvider = TrustedRootProvider.from(SigstoreTufClient.builder().usePublicGoodInstance().tufCacheLocation(tufCache))

    override fun verify(sha256: String, identity: AttestationIdentity) {
        val digest = sha256.lowercase().takeIf(SHA256::matches)
            ?: throw UpdateException("Not a SHA-256: $sha256", UiMessage("updates.error.attestation", identity.subject))
        AttestationCheck.verify(digest, bundlesOf(digest, identity.repo), identity, trustedRoot)
    }

    private fun bundlesOf(digest: String, repo: OfficialRepo): List<String> {
        val cached = bundles.resolve("${repo.name.lowercase()}-$digest.json")
        val text = if (Files.isRegularFile(cached)) Files.readString(cached) else fetch(digest, repo, cached)
        return AttestationCheck.bundles(text)
    }

    private fun fetch(digest: String, repo: OfficialRepo, cached: Path): String {
        val headers = buildMap {
            put("Accept", "application/vnd.github+json")
            put("X-GitHub-Api-Version", "2022-11-28")
            settings.find(UpdateCheckSettings.GITHUB_TOKEN)?.takeIf { it.isNotBlank() }?.let { put("Authorization", "Bearer $it") }
        }
        val answer = http.get("https://api.github.com/repos/${repo.slug}/attestations/sha256:$digest", MAX_BUNDLE_BYTES, headers)
        when {
            answer.status == OK -> Unit
            answer.status == NOT_FOUND -> throw UpdateException("No attestation for $digest in ${repo.slug}", UiMessage("updates.error.no-attestation"))
            answer.status == TOO_MANY || answer.status == FORBIDDEN && answer.header("x-ratelimit-remaining") == "0" ->
                throw UpdateException("GitHub rate limit for attestations", UiMessage("updates.error.rate-limit"))
            else -> throw UpdateException("Attestation lookup HTTP ${answer.status}", UiMessage("updates.error.http", answer.status))
        }
        val text = answer.body.toString(Charsets.UTF_8)
        // Only an answer that holds a bundle is kept; a temporary file first, so a half-written one never counts.
        if (AttestationCheck.bundles(text).isNotEmpty()) {
            runCatching {
                Files.createDirectories(bundles)
                val part = Files.createTempFile(bundles, "bundle", ".part")
                Files.writeString(part, text)
                Files.move(part, cached, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.onFailure { logger.info("Attestation of {} not cached: {}", digest, it.message) }
        }
        return text
    }

    private companion object {
        val SHA256 = Regex("^[0-9a-f]{64}$")
        const val OK = 200
        const val FORBIDDEN = 403
        const val NOT_FOUND = 404
        const val TOO_MANY = 429
        const val MAX_BUNDLE_BYTES = 4L * 1024 * 1024
    }
}

/** The check itself, without HTTP or files, so tests run it on stored bundles. */
object AttestationCheck {
    private val logger = LoggerFactory.getLogger(AttestationCheck::class.java)
    private val mapper = jacksonObjectMapper()

    /** The bundles of an answer of `GET /repos/{repo}/attestations/sha256:{digest}`, each as JSON text. */
    fun bundles(apiAnswer: String): List<String> {
        val json = runCatching { mapper.readTree(apiAnswer) }.getOrNull() ?: return emptyList()
        return json.path("attestations").mapNotNull { it.get("bundle")?.takeIf { b -> b.isObject }?.toString() }
    }

    /** Passes when one of [bundles] proves [digest] was built by [identity]; otherwise [UpdateException]. */
    fun verify(digest: String, bundles: List<String>, identity: AttestationIdentity, trustedRoot: TrustedRootProvider) {
        if (bundles.isEmpty()) throw UpdateException("No attestation bundle for $digest", UiMessage("updates.error.no-attestation"))
        val verifier = try {
            KeylessVerifier.builder().trustedRootProvider(trustedRoot).build()
        } catch (e: Exception) {
            throw UpdateException("Sigstore trust root unavailable: ${e.message}", UiMessage("updates.error.trust-root"))
        }
        val options = VerificationOptions.builder()
            .addCertificateMatchers(
                VerificationOptions.CertificateMatcher.fulcio()
                    .issuer(StringMatcher.string(AttestationIdentity.ISSUER))
                    .subjectAlternativeName(StringMatcher.string(identity.subject))
                    .build(),
            )
            .build()
        val bytes = HexFormat.of().parseHex(digest)
        val reasons = bundles.map { text ->
            try {
                verifier.verify(bytes, Bundle.from(StringReader(text)), options)
                return
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
        }
        logger.warn("Attestation of {} not accepted for {}: {}", digest, identity.subject, reasons.joinToString("; "))
        throw UpdateException("Attestation does not prove ${identity.subject}", UiMessage("updates.error.attestation", identity.subject))
    }
}
