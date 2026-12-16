package de.topicelite.admin_panel.services.roadmap

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.configs.RoadmapConfig
import de.topicelite.admin_panel.configs.WebsiteConfig
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.entities.RoadmapPublication
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.repositories.ChangelogPostRepository
import de.topicelite.admin_panel.repositories.RoadmapPublicationRepository
import de.topicelite.admin_panel.repositories.SentEmbedRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.time.format.DateTimeFormatter

/** Gesendete Changelog-Posts haben sich geändert (neu, bearbeitet, neu gepostet, entfernt). */
class ChangelogPostsChangedEvent

/**
 * Schreibt `changelog.json` und `roadmap.json` für eine Website in den Ordner `website.data-dir`.
 *
 * Der Ordner ist frei einstellbar, deshalb schreibt dieser Code ausschließlich die zwei festen
 * Dateinamen in genau diesen Ordner, erst in eine temporäre Datei daneben, dann per Umbenennen.
 * So liest die Seite nie eine halbe Datei.
 */
@Service
class WebsiteExportService(
    private val websiteConfig: WebsiteConfig,
    private val roadmapConfig: RoadmapConfig,
    private val changelogPostRepository: ChangelogPostRepository,
    private val sentEmbedRepository: SentEmbedRepository,
    private val publicationRepository: RoadmapPublicationRepository,
) {
    private val logger = LoggerFactory.getLogger(WebsiteExportService::class.java)
    private val mapper = jacksonObjectMapper()
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    companion object {
        const val CHANGELOG_FILE = "changelog.json"
        const val ROADMAP_FILE = "roadmap.json"
        private val ALLOWED = setOf(CHANGELOG_FILE, ROADMAP_FILE)
    }

    data class SnapshotItem(
        val itemId: Long = 0,
        val title: String = "",
        val section: RoadmapSection = RoadmapSection.PLANNING,
        val area: String? = null,
        val text: String? = null,
    )

    data class WebPost(
        val id: Long,
        val date: String,
        val time: String?,
        val title: String,
        val groups: List<de.topicelite.admin_panel.utils.ChangelogPostParser.Group>,
        val notes: List<String>,
        val counts: Map<String, Int>,
    )

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    fun onChangelogChanged(@Suppress("UNUSED_PARAMETER") event: ChangelogPostsChangedEvent) {
        writeChangelog()
    }

    fun rewriteAll(): UiMessage {
        if (!websiteConfig.enabled()) return UiMessage("deploy.roadmap.website.off")
        val c = writeChangelog()
        val r = publicationRepository.findFirstByOrderByIdDesc()?.let { writeRoadmap(it) } ?: false
        return UiMessage(
            "deploy.roadmap.website.result",
            if (c) UiMessage("deploy.roadmap.website.written") else UiMessage("deploy.roadmap.website.failed"),
            if (r) UiMessage("deploy.roadmap.website.written") else UiMessage("deploy.roadmap.website.no-publication"),
        )
    }

    fun changelogPosts(): List<WebPost> =
        changelogPostRepository.findAll().sortedByDescending { it.sentAt }.mapNotNull { post ->
            val ids = post.sentEmbedIds.split(',').mapNotNull { it.trim().toLongOrNull() }
            val parts = sentEmbedRepository.findAllById(ids).associateBy { it.id }
            val markdown = ids.mapNotNull { parts[it] }
                .filter { !it.deletedInDiscord }
                .flatMap { runCatching { mapper.readValue<List<EmbedComponentDto>>(it.componentsJson) }.getOrDefault(emptyList()) }
                .filter { it.type == "text" || it.type == "section" }
                .mapNotNull { it.content }
                .joinToString("\n")
            if (markdown.isBlank()) return@mapNotNull null
            val parsed = de.topicelite.admin_panel.utils.ChangelogPostParser.parse(markdown)
            if (parsed.groups.isEmpty() && parsed.notes.isEmpty()) return@mapNotNull null
            val date = parsed.date ?: SystemTime.dateOf(post.sentAt)
            val counts = parsed.groups.flatMap { it.items }.groupingBy { it.type ?: "SONST" }.eachCount()
            WebPost(post.id ?: 0, date.toString(), parsed.time, "Changelog ${date.format(dateFormat)}", parsed.groups, parsed.notes, counts)
        }

    fun writeChangelog(): Boolean {
        if (!websiteConfig.enabled()) return false
        return try {
            val doc = mapOf(
                "generatedAt" to utcNow().toString(),
                "posts" to changelogPosts(),
            )
            write(CHANGELOG_FILE, mapper.writeValueAsString(doc))
        } catch (e: Exception) {
            logger.warn("changelog.json not written: {}", e.message, e)
            false
        }
    }

    fun writeRoadmap(publication: RoadmapPublication): Boolean {
        if (!websiteConfig.enabled()) return false
        return try {
            val items: List<SnapshotItem> = mapper.readValue(publication.snapshotJson)
            val sections = RoadmapSection.entries.filter { it.public }.map { s ->
                mapOf(
                    "key" to s.name,
                    "title" to s.displayName,
                    "items" to items.filter { it.section == s }.map { mapOf("title" to it.title, "area" to it.area, "text" to it.text) },
                )
            }
            val doc = mapOf(
                "snapshot" to publication.snapshotDate.format(dateFormat),
                "generatedAt" to utcNow().toString(),
                "areas" to roadmapConfig.areas,
                "sections" to sections,
            )
            write(ROADMAP_FILE, mapper.writeValueAsString(doc))
        } catch (e: Exception) {
            logger.warn("roadmap.json not written: {}", e.message, e)
            false
        }
    }

    private fun write(name: String, json: String): Boolean {
        require(name in ALLOWED) { "Unerlaubter Dateiname $name" }
        val dir = Path.of(websiteConfig.dataDir).toAbsolutePath().normalize()
        require(dir.nameCount >= 2 && dir.toString() == websiteConfig.dataDir.trimEnd('/')) { "data-dir muss ein absoluter, normalisierter Pfad sein" }
        if (!Files.isDirectory(dir)) {
            require(Files.isDirectory(dir.parent)) { "Elternordner von $dir fehlt" }
            Files.createDirectory(dir)
            runCatching { Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwxr-xr-x")) }
        }
        val target = dir.resolve(name)
        val tmp = dir.resolve(".$name.tmp")
        Files.writeString(tmp, json)
        runCatching { Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-r--r--")) }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        logger.info("Website data written: {}", target)
        return true
    }
}
