package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.UpdateCheckSettings
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/** A release file in the cache, checked: its SHA-256 matched the release and its attestation was accepted. */
data class VerifiedArtifact(val path: Path, val sha256: String, val repo: OfficialRepo, val tag: String)

/** Checked release files, the seam the update flow is tested through. */
interface ReleaseArtifacts {
    /** Downloads and checks the file, or takes it from the cache; [UpdateException] when it cannot be trusted. */
    fun fetch(repo: OfficialRepo, tag: String, file: String): VerifiedArtifact

    /** A cached file by its digest, `null` when it is gone. */
    fun cached(repo: OfficialRepo, tag: String, file: String, sha256: String): VerifiedArtifact?

    /** Upper bound for a download and for an archive unpacked. */
    fun maxBytes(): Long
}

/**
 * Loads release files: to `<data>/updates/downloads/<random>.part` with a size limit, then SHA-256 against the
 * `.sha256` of the release (guards against broken transfers only, it comes from the same place) and the build
 * attestation ([ArtifactVerifier], the actual proof). Only then the file moves into
 * `<data>/updates/cache/<repo>/<tag>/<file>`; installs read from the cache only. A broken download starts over.
 */
@Component
class ArtifactDownloader(
    private val http: ReleaseHttp,
    private val verifier: ArtifactVerifier,
    private val settings: SettingsService,
    dataDir: PanelDataDir,
) : ReleaseArtifacts {
    private val logger = LoggerFactory.getLogger(ArtifactDownloader::class.java)
    private val downloads: Path = dataDir.root.resolve("updates").resolve("downloads")
    private val cache: Path = dataDir.root.resolve("updates").resolve("cache")

    /** Leftovers of a download the panel did not finish (stopped mid-way) are never used, so they go at the start. */
    @EventListener(ApplicationReadyEvent::class)
    fun removeLeftovers() {
        if (!Files.isDirectory(downloads)) return
        Files.list(downloads).use { files -> files.filter { it.fileName.toString().endsWith(".part") }.forEach { runCatching { Files.delete(it) } } }
    }

    /** The checked file, from the cache when it is there already (its digest is checked again on every use). */
    override fun fetch(repo: OfficialRepo, tag: String, file: String): VerifiedArtifact {
        require(FILE.matches(file) && TAG.matches(tag)) { "Unexpected release file $tag/$file" }
        val expected = expectedSha256(repo, tag, file)
        val target = cache.resolve(repo.name.lowercase()).resolve(tag).resolve(file)
        if (Files.isRegularFile(target)) {
            if (sha256(target) == expected) return VerifiedArtifact(target, expected, repo, tag)
            Files.delete(target)
        }
        Files.createDirectories(downloads)
        val part = downloads.resolve("${UUID.randomUUID()}.part")
        try {
            val status = Files.newOutputStream(part).use { out -> http.download(repo.assetUrl(tag, file), maxBytes(), out) }
            if (status == NOT_FOUND) throw UpdateException("$file missing in ${repo.slug} $tag", UiMessage("updates.error.asset-missing", file, tag))
            if (status != OK) throw UpdateException("Download of $file: HTTP $status", UiMessage("updates.error.http", status))
            val actual = sha256(part)
            if (actual != expected) {
                throw UpdateException("SHA-256 of $file is $actual, the release says $expected", UiMessage("updates.error.checksum", file))
            }
            verifier.verify(actual, AttestationIdentity(repo, tag))
            Files.createDirectories(target.parent)
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            logger.info("Release file {} of {} {} verified ({})", file, repo.slug, tag, actual)
            return VerifiedArtifact(target, actual, repo, tag)
        } finally {
            Files.deleteIfExists(part)
        }
    }

    /** A file of the cache by its digest, for a live update that takes the archive its test update used. */
    override fun cached(repo: OfficialRepo, tag: String, file: String, sha256: String): VerifiedArtifact? {
        if (!FILE.matches(file) || !TAG.matches(tag)) return null
        val target = cache.resolve(repo.name.lowercase()).resolve(tag).resolve(file)
        return if (Files.isRegularFile(target) && sha256(target) == sha256) VerifiedArtifact(target, sha256, repo, tag) else null
    }

    private fun expectedSha256(repo: OfficialRepo, tag: String, file: String): String {
        val answer = http.get(repo.assetUrl(tag, "$file.sha256"), MAX_CHECKSUM_BYTES)
        if (answer.status == NOT_FOUND) throw UpdateException("$file.sha256 missing in $tag", UiMessage("updates.error.asset-missing", "$file.sha256", tag))
        if (answer.status != OK) throw UpdateException("Checksum of $file: HTTP ${answer.status}", UiMessage("updates.error.http", answer.status))
        return ChecksumFile.parse(answer.body.toString(Charsets.UTF_8), file)
            ?: throw UpdateException("Unreadable checksum file for $file", UiMessage("updates.error.checksum", file))
    }

    override fun maxBytes(): Long = settings.get(UpdateCheckSettings.DOWNLOAD_MAX_MB).toLong() * MB

    companion object {
        private const val OK = 200
        private const val NOT_FOUND = 404
        private const val MAX_CHECKSUM_BYTES = 4096L
        private const val MB = 1024L * 1024
        private val FILE = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,150}$")
        private val TAG = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$")

        fun sha256(path: Path): String = Files.newInputStream(path).use(::sha256)

        fun sha256(input: InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** `<hex>  <name>` as `sha256sum` writes it; the name has to be the file it is for. */
object ChecksumFile {
    private val LINE = Regex("^([0-9a-fA-F]{64})\\s+\\*?(\\S+)\\s*$")

    fun parse(text: String, file: String): String? = text.lineSequence()
        .mapNotNull { LINE.matchEntire(it.trim()) }
        .firstOrNull { it.groupValues[2].substringAfterLast('/') == file }
        ?.groupValues?.get(1)?.lowercase()
}
